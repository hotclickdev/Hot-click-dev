package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.TelegramService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Aviso al admin cuando el filtro de imágenes rechaza un caso grave (posible menor en contexto sexual, desnudez
 * explícita, gore, drogas). Usa el canal interno de alertas de Telegram ({@link TelegramService}).
 *
 * <p>Decisión del dueño: el aviso NUNCA lleva la foto, la URL de la foto, una miniatura ni ningún enlace al
 * archivo. Solo tipo de caso, fecha, id del registro de moderación, id de empresa y usuario y un enlace a la
 * pestaña "Imágenes" del panel. Nada se envía automáticamente a terceros (ni a la policía/OIJ): la denuncia la
 * decide el admin a mano.
 *
 * <p>Limitación: como mucho {@code max-por-ventana} avisos sueltos por ventana; el resto se agrupa en un resumen
 * (conteo por tipo e ids) que sale al cerrar la ventana.
 */
@Component
public class AvisoModeracionAdmin {

    private static final Logger log = LoggerFactory.getLogger(AvisoModeracionAdmin.class);

    static final String RUTA_PANEL = "/plataforma/moderacion/imagenes";
    static final String MARCA_PRUEBA = "(modo prueba)";
    private static final int MAX_IDS_EN_RESUMEN = 20;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ZoneId ZONA = ZoneId.of("America/Costa_Rica");

    /** Motivos de rechazo que avisan, con el tipo de caso que se muestra. */
    private static final Map<String, String> TIPOS = Map.of(
        PoliticaModeracionImagen.MOTIVO_MENOR, "Posible menor en contexto sexual",
        PoliticaModeracionImagen.MOTIVO_SEXUAL, "Desnudez o contenido sexual explícito",
        PoliticaModeracionImagen.MOTIVO_GORE, "Violencia o gore",
        PoliticaModeracionImagen.MOTIVO_DROGAS, "Drogas ilegales");

    private static final Set<String> URGENTES = Set.of(PoliticaModeracionImagen.MOTIVO_MENOR);

    private final TelegramService telegram;
    private final Clock clock;
    private final String urlPanel;
    private final int maxPorVentana;
    private final Duration ventana;

    private Instant inicioVentana;
    private int enviadosEnVentana;
    private final Map<String, Integer> agrupados = new LinkedHashMap<>();
    private final List<Long> idsAgrupados = new ArrayList<>();
    private boolean agrupadosPrueba;

    @org.springframework.beans.factory.annotation.Autowired
    public AvisoModeracionAdmin(TelegramService telegram,
                                @Value("${app.url:https://hotclick.lat}") String appUrl,
                                @Value("${hotclick.moderacion.imagenes.aviso.max-por-ventana:3}") int maxPorVentana,
                                @Value("${hotclick.moderacion.imagenes.aviso.ventana-minutos:15}") long ventanaMinutos) {
        this(telegram, appUrl, maxPorVentana, Duration.ofMinutes(Math.max(1, ventanaMinutos)), Clock.systemUTC());
    }

    AvisoModeracionAdmin(TelegramService telegram, String appUrl, int maxPorVentana, Duration ventana, Clock clock) {
        this.telegram = telegram;
        this.urlPanel = quitarBarraFinal(appUrl) + RUTA_PANEL;
        this.maxPorVentana = Math.max(1, maxPorVentana);
        this.ventana = ventana;
        this.clock = clock;
    }

    /** ¿Este motivo de rechazo amerita aviso? */
    public static boolean esGrave(String motivo) {
        return motivo != null && TIPOS.containsKey(motivo);
    }

    /** Avisa (o agrupa) un rechazo grave. Nunca lanza: un fallo del aviso no puede romper la subida. */
    public void avisar(ImagenModerada fila) {
        if (fila == null || !ImagenModerada.RECHAZADA.equals(fila.getEstado()) || !esGrave(fila.getMotivo())) return;
        try {
            String mensaje;
            String resumen;
            synchronized (this) {
                Instant ahora = clock.instant();
                resumen = cerrarVentanaSiVencio(ahora);
                if (inicioVentana == null) inicioVentana = ahora;
                if (enviadosEnVentana >= maxPorVentana) {
                    agrupar(fila);
                    mensaje = null;
                } else {
                    enviadosEnVentana++;
                    mensaje = mensaje(fila);
                }
            }
            // Fuera del candado: un envío lento no bloquea otras subidas. No se garantiza un orden estricto
            // entre este resumen y avisos que otro hilo envíe en paralelo; no es crítico (casos segundos aparte).
            if (resumen != null) enviarSeguro(resumen, fila.getId());
            if (mensaje != null) enviarSeguro(mensaje, fila.getId());
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudo avisar al admin (id={}): {}", fila.getId(), e.getClass().getSimpleName());
        }
    }

    /** Saca el resumen de lo agrupado cuando vence la ventana, aunque no lleguen más casos. */
    @Scheduled(fixedDelayString = "${hotclick.moderacion.imagenes.aviso.revisar-ms:60000}")
    public void vaciarAgrupados() {
        try {
            String resumen;
            synchronized (this) {
                resumen = cerrarVentanaSiVencio(clock.instant());
            }
            if (resumen != null) telegram.enviar(resumen);
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudo enviar el resumen de avisos: {}", e.getClass().getSimpleName());
        }
    }

    /** Envía sin lanzar: un fallo del resumen no puede impedir el aviso nuevo (ni al revés). */
    private void enviarSeguro(String texto, Long id) {
        try {
            telegram.enviar(texto);
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudo avisar al admin (id={}): {}", id, e.getClass().getSimpleName());
        }
    }

    /** Texto del aviso individual. Solo datos internos: sin imagen, sin URL de imagen, sin miniatura. */
    String mensaje(ImagenModerada fila) {
        String tipo = TIPOS.get(fila.getMotivo());
        StringBuilder sb = new StringBuilder();
        sb.append(URGENTES.contains(fila.getMotivo()) ? "🚨 " : "⚠️ ")
            .append("*Filtro de imágenes: rechazo grave*");
        if (esPrueba(fila)) sb.append(' ').append(MARCA_PRUEBA);
        sb.append('\n')
            .append("Tipo: ").append(tipo).append('\n')
            .append("Fecha: ").append(fecha(fila)).append('\n')
            .append("Registro de moderación: #").append(texto(fila.getId())).append('\n')
            .append("Empresa: ").append(texto(fila.getEmpresaId()))
            .append(" · Usuario: ").append(texto(fila.getUsuarioId())).append('\n')
            .append("Revisar en el panel (Imágenes): ").append(urlPanel);
        if (URGENTES.contains(fila.getMotivo())) {
            sb.append('\n').append("La evidencia quedó guardada en privado. No se envió a nadie: la denuncia la decide el admin.");
        }
        return sb.toString();
    }

    private void agrupar(ImagenModerada fila) {
        agrupados.merge(TIPOS.get(fila.getMotivo()), 1, Integer::sum);
        if (idsAgrupados.size() < MAX_IDS_EN_RESUMEN && fila.getId() != null) idsAgrupados.add(fila.getId());
        if (esPrueba(fila)) agrupadosPrueba = true;
    }

    /** Si la ventana venció, la reinicia y devuelve el resumen de lo agrupado (o null si no hubo nada). */
    private String cerrarVentanaSiVencio(Instant ahora) {
        if (inicioVentana == null || ahora.isBefore(inicioVentana.plus(ventana))) return null;
        String resumen = agrupados.isEmpty() ? null : resumen();
        inicioVentana = null;
        enviadosEnVentana = 0;
        agrupados.clear();
        idsAgrupados.clear();
        agrupadosPrueba = false;
        return resumen;
    }

    private String resumen() {
        int total = agrupados.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder sb = new StringBuilder("⚠️ *Filtro de imágenes: ").append(total)
            .append(" rechazos graves más (agrupados)*");
        if (agrupadosPrueba) sb.append(' ').append(MARCA_PRUEBA);
        sb.append('\n');
        agrupados.forEach((tipo, n) -> sb.append("• ").append(tipo).append(": ").append(n).append('\n'));
        sb.append("Registros: ");
        for (int i = 0; i < idsAgrupados.size(); i++) sb.append(i == 0 ? "#" : ", #").append(idsAgrupados.get(i));
        if (total > idsAgrupados.size()) sb.append(" y otros");
        sb.append('\n').append("Revisar en el panel (Imágenes): ").append(urlPanel);
        return sb.toString();
    }

    private static boolean esPrueba(ImagenModerada fila) {
        return !"activo".equals(fila.getModo());
    }

    private String fecha(ImagenModerada fila) {
        LocalDateTime f = fila.getAnalizadoEn() != null ? fila.getAnalizadoEn() : fila.getCreadoEn();
        if (f != null) return FECHA.format(f);
        return FECHA.format(LocalDateTime.ofInstant(clock.instant(), ZONA));
    }

    private static String texto(Long id) {
        return id == null ? "—" : String.valueOf(id);
    }

    private static String quitarBarraFinal(String url) {
        String u = url == null || url.isBlank() ? "https://hotclick.lat" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }
}
