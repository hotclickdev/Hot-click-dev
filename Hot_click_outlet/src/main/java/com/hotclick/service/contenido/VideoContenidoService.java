package com.hotclick.service.contenido;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.ImagenModerada;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.moderacion.AnalizadorImagen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Video subido como archivo (mp4, mov o webm; hasta 60 s, 50 MB y 1080p, una sola pista de video con un códec
 * permitido, sin pistas de datos ni subtítulos). Flujo: cupo del plan → formato y peso → ffprobe → fotogramas con
 * ffmpeg (uno cada 4 s hasta 15, más 2 al azar) por el filtro de imágenes → se registra y se guarda. Lo grave se
 * rechaza; el texto en un fotograma manda a revisión; el primer video de una tienda sin contenido publicado SIEMPRE
 * va a revisión. Un video en revisión queda en el bucket privado hasta que un admin lo apruebe; el estado se lee de
 * la tabla de subidas, no del bucket. Sin un bucket privado distinto del público no se acepta ningún video.
 * No se convierte a otro formato. El audio no se analiza (límite conocido). El archivo temporal se borra siempre.
 */
@Service
public class VideoContenidoService {

    private static final Logger log = LoggerFactory.getLogger(VideoContenidoService.class);
    private static final SecureRandom AZAR = new SecureRandom();

    /**
     * @param videoClave   clave para enviar luego en el contenido
     * @param videoUrl     URL pública del video; null si quedó en revisión
     * @param posterUrl    URL pública del póster; null si quedó en revisión
     * @param enRevision   true si un admin tiene que aprobarlo antes de publicarse
     * @param motivo       motivo genérico de la revisión; null si no hay
     */
    public record VideoSubido(String videoClave, String videoUrl, String posterUrl, boolean enRevision, String motivo,
                              double duracionSegundos) {}

    private final VideoHerramientas herramientas;
    private final AlmacenVideoContenido almacen;
    private final ImageModerationService moderacion;
    private final ContenidoRepository repo;
    private final EmpresaRepository empresaRepository;
    private final ContenidoSubidaService subidas;
    private final DirectorioTemporal temporales;

    public VideoContenidoService(VideoHerramientas herramientas, AlmacenVideoContenido almacen,
                                 ImageModerationService moderacion, ContenidoRepository repo,
                                 EmpresaRepository empresaRepository, ContenidoSubidaService subidas,
                                 DirectorioTemporal temporales) {
        this.herramientas = herramientas;
        this.almacen = almacen;
        this.moderacion = moderacion;
        this.repo = repo;
        this.empresaRepository = empresaRepository;
        this.subidas = subidas;
        this.temporales = temporales;
    }

    private int cupoDe(Long empresaId) {
        return ContenidoReglas.cupoVideos(empresaRepository.findNombrePlanEfectivo(empresaId).orElse(null));
    }

    /** Falla antes de procesar nada si el negocio ya usó todo su cupo de videos (sin contar los rechazados). */
    public void exigirCupo(Long empresaId) {
        int cupo = cupoDe(empresaId);
        if (subidas.contarVideos(empresaId) >= cupo) {
            throw new PlanLimitException("Llegaste al límite de " + cupo + " videos subidos de tu plan. "
                + "Borrá uno o pegá un enlace de YouTube, Instagram o TikTok.", "videos", "Mejorá tu plan en Configuración → Plan.");
        }
    }

    public VideoSubido subir(MultipartFile archivo, Long empresaId, boolean negocioModa) throws IOException {
        if (!herramientas.disponible() || !almacen.bucketPrivadoSeparado()) throw new VideoNoDisponibleException();
        if (archivo == null || archivo.isEmpty()) throw new IllegalArgumentException("Elegí un video para subir");
        exigirCupo(empresaId);
        String ext = VideoContenidoValidador.extension(archivo.getOriginalFilename());
        VideoContenidoValidador.validarTamano(archivo.getSize());

        Path temporal = temporales.crear("hc-video-", "." + ext);
        try {
            archivo.transferTo(temporal);
            VideoContenidoValidador.validarTamano(Files.size(temporal));
            String sha256 = sha256(temporal);
            if (subidas.videoRechazado(empresaId, sha256)) {
                throw new ContenidoRechazoException("Ese video ya fue rechazado y no se puede volver a subir");
            }
            String clave = ContenidoReglas.prefijoVideos(empresaId) + UUID.randomUUID() + "." + ext;
            SondaVideo sonda = sondear(temporal);
            VideoContenidoValidador.validarSonda(sonda, ext);

            double[] momentos = VideoContenidoValidador.momentosDeFotogramas(sonda.duracionSegundos(), AZAR);
            List<byte[]> fotogramas = new ArrayList<>();
            for (double t : momentos) fotogramas.add(fotograma(temporal, t));
            AnalizadorImagen.Veredicto veredicto = moderacion.analizarFotogramas(fotogramas, negocioModa);
            if (ImagenModerada.RECHAZADA.equals(veredicto.estado())) {
                subidas.registrarVideoRechazado(empresaId, clave, sha256);
                throw new ContenidoRechazoException(veredicto.motivo());
            }
            boolean primerContenido = !repo.existsByEmpresaIdAndEstado(empresaId, Contenido.PUBLICADO);
            boolean pasoElFiltro = ImagenModerada.APROBADA.equals(veredicto.estado());
            boolean enRevision = primerContenido || !pasoElFiltro;
            String motivo = !enRevision ? null : (pasoElFiltro ? "Primer video de tu tienda" : veredicto.motivo());

            subidas.registrarVideo(empresaId, clave,
                enRevision ? ContenidoSubida.EN_REVISION : ContenidoSubida.APROBADA, sha256, cupoDe(empresaId));
            try {
                almacen.guardar(temporal, clave, VideoContenidoValidador.contentType(ext),
                    fotogramas.get(VideoContenidoValidador.indicePoster(fotogramas.size())), !enRevision);
            } catch (IOException | RuntimeException e) {
                subidas.eliminar(clave);
                throw e;
            }
            return new VideoSubido(clave,
                enRevision ? null : almacen.urlPublica(clave),
                enRevision ? null : almacen.urlPublica(AlmacenVideoContenido.clavePoster(clave)),
                enRevision, motivo, sonda.duracionSegundos());
        } finally {
            try {
                Files.deleteIfExists(temporal);
            } catch (IOException e) {
                log.warn("[contenido] no se pudo borrar el temporal del video: {}", e.getClass().getSimpleName());
            }
        }
    }

    private static String sha256(Path archivo) throws IOException {
        try (InputStream in = Files.newInputStream(archivo)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private SondaVideo sondear(Path temporal) {
        try {
            return herramientas.sondear(temporal);
        } catch (IOException e) {
            throw new IllegalArgumentException("El archivo no es un video válido o no se pudo leer");
        }
    }

    private byte[] fotograma(Path temporal, double segundo) {
        try {
            return herramientas.fotograma(temporal, segundo);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo revisar el video. Probá con otro archivo.");
        }
    }
}
