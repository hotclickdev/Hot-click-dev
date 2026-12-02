package com.hotclick.service.fondo;

import com.hotclick.security.TenantAwareTaskDecorator;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.SupabaseStorageService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Botón "Fondo blanco": quita el fondo de una foto de producto ya subida y la pone sobre blanco.
 *
 * <ul>
 *   <li>Apagado por defecto ({@code FONDO_BLANCO_ENABLED=false}): el botón no aparece.</li>
 *   <li>La foto se lee del bucket propio por su clave (nunca se baja una URL que mande el usuario).</li>
 *   <li>Un solo trabajador: una foto a la vez; cola global y por negocio con tope.</li>
 *   <li>El resultado queda en memoria unos minutos para la vista previa. Aquí NO se guarda nada: si el vendedor
 *       elige "Usar", el navegador lo sube como imagen nueva por {@code POST /api/productos/imagen}
 *       (compresión del navegador y filtro de imágenes de siempre). La foto original no se toca.</li>
 *   <li>Cupo mensual por plan ({@link CupoFondoBlancoService}); si el trabajo falla, se devuelve.</li>
 * </ul>
 */
@Service
public class FondoBlancoService {

    private static final Logger log = LoggerFactory.getLogger(FondoBlancoService.class);

    public static final String EN_COLA = "EN_COLA";
    public static final String PROCESANDO = "PROCESANDO";
    public static final String LISTO = "LISTO";
    public static final String ERROR = "ERROR";

    /** Códigos que el frontend traduce (es/en/pt). */
    public enum Codigo { APAGADO, NO_DISPONIBLE, URL_INVALIDA, EN_REVISION, SIN_CUPO, COLA_LLENA, LENTO, IMAGEN_INVALIDA }

    /** Carpeta del bucket con las fotos de producto (ver ProductoModerationFacade). */
    static final String CARPETA_PRODUCTOS = "productos/";
    /** Tope de trabajos terminados que se guardan en memoria a la vez. */
    static final int MAX_EN_MEMORIA = 200;

    /** Rechazo del pedido antes de encolarlo. */
    public static class RechazoException extends RuntimeException {
        private final Codigo codigo;

        public RechazoException(Codigo codigo) {
            super(codigo.name());
            this.codigo = codigo;
        }

        public Codigo codigo() {
            return codigo;
        }
    }

    /** Vista de un trabajo para el controlador. {@code imagenJpg} solo en LISTO. */
    public record Estado(String id, String estado, Codigo codigo, byte[] imagenJpg) {
        @Override
        public boolean equals(Object o) {
            return o instanceof Estado e && Objects.equals(id, e.id) && Objects.equals(estado, e.estado)
                && codigo == e.codigo && Arrays.equals(imagenJpg, e.imagenJpg);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(id, estado, codigo) + Arrays.hashCode(imagenJpg);
        }

        @Override
        public String toString() {
            return "Estado[id=" + id + ", estado=" + estado + ", codigo=" + codigo
                + ", imagenJpg=" + (imagenJpg == null ? "null" : imagenJpg.length + " bytes") + "]";
        }
    }

    static final class Trabajo {
        final String id = UUID.randomUUID().toString();
        final Long empresaId;
        final Long usuarioId;
        final String clave;
        final Instant creado;
        final LocalDate mesReserva;
        volatile String estado = EN_COLA;
        volatile Codigo codigo;
        final AtomicReference<byte[]> resultado = new AtomicReference<>();
        volatile Instant terminado;

        Trabajo(Long empresaId, Long usuarioId, String clave, Instant creado, LocalDate mesReserva) {
            this.empresaId = empresaId;
            this.usuarioId = usuarioId;
            this.clave = clave;
            this.creado = creado;
            this.mesReserva = mesReserva;
        }

        boolean activo() {
            return EN_COLA.equals(estado) || PROCESANDO.equals(estado);
        }

        /** Del mismo negocio; para un ADMIN sin negocio, del mismo usuario. */
        boolean esDe(Long empresa, Long usuario) {
            if (empresaId != null) return empresaId.equals(empresa);
            return empresa == null && usuarioId != null && Objects.equals(usuarioId, usuario);
        }
    }

    private final SupabaseStorageService storage;
    private final CupoFondoBlancoService cupos;
    private final Clock clock;
    private final Map<String, Trabajo> trabajos = new ConcurrentHashMap<>();

    @Value("${hotclick.fondo-blanco.enabled:false}")
    boolean enabled;

    @Value("${hotclick.fondo-blanco.url:http://hotclick-fondo:7000}")
    String url = "http://hotclick-fondo:7000";

    @Value("${hotclick.fondo-blanco.modelo:u2net}")
    String modelo = ModelosFondoPermitidos.U2NET;

    /** Tiempo máximo de la llamada al servicio de fondo. */
    @Value("${hotclick.fondo-blanco.timeout-ms:45000}")
    long timeoutMs = 45_000;

    /** Tiempo máximo en la cola; pasado eso el trabajo se da por perdido y se devuelve el cupo. */
    @Value("${hotclick.fondo-blanco.max-espera-ms:90000}")
    long maxEsperaMs = 90_000;

    @Value("${hotclick.fondo-blanco.cola-max:20}")
    int colaMax = 20;

    @Value("${hotclick.fondo-blanco.por-negocio-max:3}")
    int porNegocioMax = 3;

    @Value("${hotclick.fondo-blanco.lado-max:1024}")
    int ladoMax = 1024;

    /** Cuánto tiempo se guarda el resultado en memoria para la vista previa. */
    @Value("${hotclick.fondo-blanco.retencion-ms:900000}")
    long retencionMs = 900_000;

    private ClienteQuitaFondo cliente;
    private ThreadPoolTaskExecutor trabajador;
    private volatile Instant saludHasta = Instant.EPOCH;
    private volatile boolean saludOk;

    @Autowired
    public FondoBlancoService(SupabaseStorageService storage, CupoFondoBlancoService cupos) {
        this(storage, cupos, Clock.systemUTC());
    }

    FondoBlancoService(SupabaseStorageService storage, CupoFondoBlancoService cupos, Clock clock) {
        this.storage = storage;
        this.cupos = cupos;
        this.clock = clock;
    }

    @PostConstruct
    void iniciar() {
        if (!enabled) {
            log.info("[fondo-blanco] apagado (FONDO_BLANCO_ENABLED=false)");
            return;
        }
        if (!ModelosFondoPermitidos.permitido(modelo)) {
            log.error("[fondo-blanco] modelo '{}' no permitido por licencia; el botón queda apagado", modelo);
            enabled = false;
            return;
        }
        try {
            iniciarCon(new ClienteQuitaFondo(url, modelo, Duration.ofMillis(timeoutMs)));
            log.info("[fondo-blanco] activo, modelo={}", cliente.modelo());
        } catch (IllegalArgumentException e) {
            log.error("[fondo-blanco] configuración inválida ({}); el botón queda apagado", e.getMessage());
            enabled = false;
        }
    }

    /** Arranca el trabajador único con el cliente dado. */
    void iniciarCon(ClienteQuitaFondo c) {
        this.cliente = c;
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        ex.setCorePoolSize(1);
        ex.setMaxPoolSize(1);
        ex.setQueueCapacity(Math.max(1, colaMax));
        ex.setThreadNamePrefix("fondo-blanco-");
        ex.setDaemon(true);
        ex.setTaskDecorator(new TenantAwareTaskDecorator());
        ex.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        ex.initialize();
        this.trabajador = ex;
        this.enabled = true;
    }

    @PreDestroy
    void detener() {
        if (trabajador != null) trabajador.shutdown();
    }

    public boolean activo() {
        return enabled && cliente != null;
    }

    /**
     * Encola una foto de producto ya subida. {@code empresaId} null = ADMIN de plataforma (sin cupo).
     *
     * @throws RechazoException con el motivo (apagado, URL ajena, sin cupo, cola llena, servicio caído).
     */
    public Estado encolar(String urlFoto, Long empresaId, Long usuarioId) {
        if (!activo()) throw new RechazoException(Codigo.APAGADO);
        String clave = claveDeFoto(urlFoto);
        limpiar();
        long activosDelDueno = trabajos.values().stream()
            .filter(t -> t.activo() && t.esDe(empresaId, usuarioId)).count();
        if (activosDelDueno >= porNegocioMax) throw new RechazoException(Codigo.COLA_LLENA);
        if (trabajador.getThreadPoolExecutor().getQueue().remainingCapacity() == 0) throw new RechazoException(Codigo.COLA_LLENA);
        if (!servicioSano()) throw new RechazoException(Codigo.NO_DISPONIBLE);

        LocalDate mes = null;
        if (empresaId != null) {
            mes = cupos.hoy();
            if (!cupos.reservar(empresaId)) throw new RechazoException(Codigo.SIN_CUPO);
        }
        Trabajo t = new Trabajo(empresaId, usuarioId, clave, clock.instant(), mes);
        trabajos.put(t.id, t);
        try {
            trabajador.execute(() -> procesar(t));
        } catch (RejectedExecutionException e) {
            trabajos.remove(t.id);
            devolverCupo(t);
            throw new RechazoException(Codigo.COLA_LLENA);
        }
        return vista(t);
    }

    /** Estado de un trabajo del mismo dueño; vacío si no existe o es de otro negocio. */
    public Optional<Estado> estado(String id, Long empresaId, Long usuarioId) {
        if (id == null) return Optional.empty();
        Trabajo t = trabajos.get(id);
        if (t == null || !t.esDe(empresaId, usuarioId)) return Optional.empty();
        return Optional.of(vista(t));
    }

    /** Clave del bucket de una foto de producto propia; rechaza cualquier otra URL. */
    String claveDeFoto(String urlFoto) {
        if (urlFoto == null || urlFoto.isBlank() || urlFoto.length() > 1000) {
            throw new RechazoException(Codigo.URL_INVALIDA);
        }
        String u = urlFoto.trim();
        if (u.startsWith(ImageModerationService.RUTA_PUBLICA)) throw new RechazoException(Codigo.EN_REVISION);
        String clave = storage.claveDeUrlPublica(u);
        if (clave == null || !clave.startsWith(CARPETA_PRODUCTOS) || clave.length() <= CARPETA_PRODUCTOS.length()) {
            throw new RechazoException(Codigo.URL_INVALIDA);
        }
        return clave;
    }

    void procesar(Trabajo t) {
        try {
            if (Duration.between(t.creado, clock.instant()).toMillis() > maxEsperaMs) {
                terminarConError(t, Codigo.LENTO);
                return;
            }
            t.estado = PROCESANDO;
            byte[] original = storage.leerPublico(t.clave);
            byte[] entrada = ComposicionFondoBlanco.prepararEntrada(original, ladoMax);
            byte[] recorte = cliente.quitarFondo(entrada);
            t.resultado.set(ComposicionFondoBlanco.componerSobreBlanco(recorte, ladoMax));
            t.terminado = clock.instant();
            t.estado = LISTO;
        } catch (ClienteQuitaFondo.ServicioNoDisponibleException e) {
            log.warn("[fondo-blanco] servicio no disponible: {}", e.getMessage());
            saludHasta = Instant.EPOCH;
            terminarConError(t, Codigo.NO_DISPONIBLE);
        } catch (IllegalArgumentException e) {
            terminarConError(t, Codigo.IMAGEN_INVALIDA);
        } catch (Exception | OutOfMemoryError e) {
            log.warn("[fondo-blanco] trabajo falló: {}", e.getClass().getSimpleName());
            terminarConError(t, Codigo.NO_DISPONIBLE);
        }
    }

    private void terminarConError(Trabajo t, Codigo codigo) {
        t.codigo = codigo;
        t.terminado = clock.instant();
        t.estado = ERROR;
        devolverCupo(t);
    }

    private void devolverCupo(Trabajo t) {
        if (t.empresaId == null || t.mesReserva == null) return;
        try {
            cupos.devolver(t.empresaId, t.mesReserva);
        } catch (Exception e) {
            log.warn("[fondo-blanco] no se pudo devolver el cupo: {}", e.getClass().getSimpleName());
        }
    }

    /** Salud del servicio, guardada 15 s para no preguntar en cada clic. */
    private boolean servicioSano() {
        Instant ahora = clock.instant();
        if (ahora.isBefore(saludHasta)) return saludOk;
        saludOk = cliente.disponible();
        saludHasta = ahora.plusSeconds(15);
        return saludOk;
    }

    /** Borra resultados viejos y trabajos colgados (memoria acotada). */
    void limpiar() {
        Instant ahora = clock.instant();
        trabajos.values().removeIf(t -> {
            if (t.terminado != null) return Duration.between(t.terminado, ahora).toMillis() > retencionMs;
            return Duration.between(t.creado, ahora).toMillis() > maxEsperaMs + retencionMs;
        });
        int sobrantes = trabajos.size() - MAX_EN_MEMORIA;
        if (sobrantes > 0) {
            trabajos.values().stream().filter(t -> !t.activo())
                .sorted(Comparator.comparing(t -> t.creado))
                .limit(sobrantes).map(t -> t.id).toList()
                .forEach(trabajos::remove);
        }
    }

    private static Estado vista(Trabajo t) {
        return new Estado(t.id, t.estado, t.codigo, LISTO.equals(t.estado) ? t.resultado.get() : null);
    }

    int trabajosEnMemoria() {
        return trabajos.size();
    }
}
