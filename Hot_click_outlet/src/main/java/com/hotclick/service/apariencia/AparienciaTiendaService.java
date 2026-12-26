package com.hotclick.service.apariencia;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModerada;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.contenido.ContenidoLimites.FrecuenciaExcedidaException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Apariencia de la tienda pública: tema, imagen de fondo y cómo se acomoda. {@code empresaId} llega siempre de la
 * sesión. Cada guardado bloquea la fila del negocio y solo cambia estas tres columnas.
 * Interruptor {@code hotclick.tienda.apariencia.enabled}, apagado por defecto.
 */
@Service
public class AparienciaTiendaService {

    /** Origen en el filtro de imágenes: solo un archivo con este origen y de este negocio puede ser su fondo. */
    public static final String ORIGEN_FONDO = "FONDO_TIENDA";
    static final String CARPETA_FONDO = "fondos-tienda";
    static final int SUBIDAS_MAX = 10;
    static final int SUBIDAS_VENTANA_SEGUNDOS = 24 * 60 * 60;
    static final String MSG_CUOTA = "Ya subiste varias imágenes de fondo hoy. Probá de nuevo mañana.";
    static final String MSG_FONDO_AJENO = "El fondo tiene que ser una imagen que subiste para tu tienda.";

    private static final String TEMA_ID = "temaId";
    private static final String FONDO_URL = "fondoUrl";
    private static final String FONDO_MODO = "fondoModo";
    private static final String EN_REVISION = "fondoEnRevision";
    private static final String RECHAZADO = "fondoRechazado";

    private final EmpresaRepository empresaRepository;
    private final ImageModerationService moderacion;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate transaccion;
    private final boolean habilitada;

    public AparienciaTiendaService(EmpresaRepository empresaRepository, ImageModerationService moderacion,
                                   RateLimiter rateLimiter, PlatformTransactionManager txManager,
                                   @Value("${hotclick.tienda.apariencia.enabled:false}") boolean habilitada) {
        this.empresaRepository = empresaRepository;
        this.moderacion = moderacion;
        this.rateLimiter = rateLimiter;
        this.transaccion = new TransactionTemplate(txManager);
        this.habilitada = habilitada;
    }

    public boolean habilitada() {
        return habilitada;
    }

    /** Vista del dueño. {@code fondoEnRevision}: la imagen espera a un administrador y el público aún no la ve. */
    public Map<String, Object> obtener(Long empresaId) {
        return vistaDueno(empresaRepository.findById(empresaId) // tenant-global-ok: id de la sesión, nunca del cliente
            .orElseThrow(AparienciaTiendaService::noEncontrada));
    }

    /** Cambia solo los campos presentes en el cuerpo; un campo vacío vuelve a su valor inicial. */
    public Map<String, Object> actualizar(Long empresaId, Map<String, String> cambios) {
        return guardar(empresaId, e -> {
            if (cambios.containsKey(TEMA_ID)) e.setTemaTienda(TemaTienda.normalizar(cambios.get(TEMA_ID)));
            if (cambios.containsKey(FONDO_MODO)) e.setFondoTiendaModo(TemaTienda.normalizarModo(cambios.get(FONDO_MODO)));
            if (cambios.containsKey(FONDO_URL)) e.setFondoTiendaUrl(fondoValido(cambios.get(FONDO_URL), e));
        });
    }

    /**
     * Valida, modera y sube la imagen; devuelve su URL. NO cambia la tienda: se aplica al guardar con {@link #actualizar}.
     */
    public Map<String, Object> subirFondo(Long empresaId, MultipartFile file) throws IOException {
        FondoTiendaValidador.validar(file);
        if (!rateLimiter.tryAcquireEstricto("apariencia:fondo:" + empresaId, SUBIDAS_MAX, SUBIDAS_VENTANA_SEGUNDOS)) {
            throw new FrecuenciaExcedidaException(MSG_CUOTA, SUBIDAS_VENTANA_SEGUNDOS);
        }
        String url = moderacion.subirPublica(FondoTiendaReductor.reducir(file), carpetaDe(empresaId), ORIGEN_FONDO);
        return Map.of(FONDO_URL, url, EN_REVISION, ImageModerationService.esUrlEnRevision(url));
    }

    private static String carpetaDe(Long empresaId) {
        return CARPETA_FONDO + "/" + empresaId;
    }

    /**
     * Quita el fondo de la tienda. El archivo queda guardado: el negocio pudo usar la misma imagen en su logo o
     * portada, y el filtro de imágenes la conserva como evidencia.
     */
    public Map<String, Object> quitarFondo(Long empresaId) {
        return guardar(empresaId, e -> e.setFondoTiendaUrl(null));
    }

    /** Lo que ve el público: solo tres campos. Apagado, ninguno. Un fondo en revisión no se muestra. */
    public Map<String, Object> publica(Empresa e) {
        return habilitada ? campos(e, moderacion.urlMostrableSinRechazadas(e.getFondoTiendaUrl())) : Map.of();
    }

    private Map<String, Object> vistaDueno(Empresa e) {
        String url = e.getFondoTiendaUrl();
        String mostrable = moderacion.urlMostrableSinRechazadas(url);
        Map<String, Object> m = campos(e, mostrable == null ? url : mostrable);
        String estado = moderacion.estadoDeUrl(url).orElse("");
        m.put(EN_REVISION, mostrable == null && (ImagenModerada.PENDIENTE_REVISION.equals(estado)
            || ImagenModerada.PENDIENTE_ANALISIS.equals(estado)));
        m.put(RECHAZADO, ImagenModerada.RECHAZADA.equals(estado));
        return m;
    }

    private static Map<String, Object> campos(Empresa e, String fondoUrl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(TEMA_ID, e.getTemaTienda());
        m.put(FONDO_URL, fondoUrl);
        m.put(FONDO_MODO, e.getFondoTiendaModo());
        return m;
    }

    private String fondoValido(String valor, Empresa e) {
        if (valor == null || valor.isBlank()) return null;
        String url = valor.trim();
        if (Objects.equals(url, e.getFondoTiendaUrl())) return url;
        if (!moderacion.esImagenPropia(url, e.getId(), ORIGEN_FONDO, carpetaDe(e.getId()))) {
            throw new IllegalArgumentException(MSG_FONDO_AJENO);
        }
        return url;
    }

    private Map<String, Object> guardar(Long empresaId, Consumer<Empresa> cambio) {
        return transaccion.execute(estado -> {
            Empresa e = empresaRepository.findByIdForUpdate(empresaId).orElseThrow(AparienciaTiendaService::noEncontrada);
            cambio.accept(e);
            empresaRepository.save(e);
            return vistaDueno(e);
        });
    }

    private static RecursoNoEncontradoException noEncontrada() {
        return new RecursoNoEncontradoException("Empresa no encontrada");
    }
}
