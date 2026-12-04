package com.hotclick.service.contenido;

import com.hotclick.exception.PlanLimitException;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Video subido como archivo (mp4, mov o webm; hasta 60 s, 50 MB y 1080p). Flujo: cupo del plan → formato y peso →
 * ffprobe (duración, resolución, contenedor real) → 3 fotogramas con ffmpeg (10, 50 y 90 %) por el filtro de imágenes
 * → se guarda. Lo grave se rechaza; el texto en un fotograma manda a revisión (no rechaza); el resto se publica.
 * Un video en revisión queda en el bucket privado hasta que un admin lo apruebe. No se convierte a otro formato.
 * El audio no se analiza (límite conocido). El archivo temporal se borra siempre.
 */
@Service
public class VideoContenidoService {

    private static final Logger log = LoggerFactory.getLogger(VideoContenidoService.class);

    /**
     * @param videoClave   clave para enviar luego en el contenido
     * @param videoUrl     URL pública del video; null si quedó en revisión
     * @param posterUrl    URL pública del póster (fotograma central); null si quedó en revisión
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

    public VideoContenidoService(VideoHerramientas herramientas, AlmacenVideoContenido almacen,
                                 ImageModerationService moderacion, ContenidoRepository repo,
                                 EmpresaRepository empresaRepository) {
        this.herramientas = herramientas;
        this.almacen = almacen;
        this.moderacion = moderacion;
        this.repo = repo;
        this.empresaRepository = empresaRepository;
    }

    /** Falla antes de procesar nada si el negocio ya usó todo su cupo de videos. */
    public void exigirCupo(Long empresaId, Long excluirContenidoId) {
        String plan = empresaRepository.findNombrePlanEfectivo(empresaId).orElse(null);
        int cupo = ContenidoReglas.cupoVideos(plan);
        if (repo.contarVideosActivos(empresaId, excluirContenidoId) >= cupo) {
            throw new PlanLimitException("Llegaste al límite de " + cupo + " videos subidos de tu plan. "
                + "Borrá uno o pegá un enlace de YouTube, Instagram o TikTok.", "videos", "Mejorá tu plan en Configuración → Plan.");
        }
    }

    public VideoSubido subir(MultipartFile archivo, Long empresaId, boolean negocioModa) throws IOException {
        if (!herramientas.disponible()) throw new VideoNoDisponibleException();
        if (archivo == null || archivo.isEmpty()) throw new IllegalArgumentException("Elegí un video para subir");
        exigirCupo(empresaId, null);
        String ext = VideoContenidoValidador.extension(archivo.getOriginalFilename());
        VideoContenidoValidador.validarTamano(archivo.getSize());

        Path temporal = Files.createTempFile("hc-video-", "." + ext);
        try {
            archivo.transferTo(temporal);
            VideoContenidoValidador.validarTamano(Files.size(temporal));
            SondaVideo sonda = sondear(temporal);
            VideoContenidoValidador.validarSonda(sonda, ext);

            List<byte[]> fotogramas = new ArrayList<>();
            for (double t : VideoContenidoValidador.momentosDeFotogramas(sonda.duracionSegundos())) {
                fotogramas.add(fotograma(temporal, t));
            }
            AnalizadorImagen.Veredicto veredicto = moderacion.analizarFotogramas(fotogramas, negocioModa);
            if (ImagenModerada.RECHAZADA.equals(veredicto.estado())) {
                throw new ContenidoRechazoException(veredicto.motivo());
            }
            boolean enRevision = !ImagenModerada.APROBADA.equals(veredicto.estado());
            String clave = ContenidoReglas.prefijoVideos(empresaId) + UUID.randomUUID() + "." + ext;
            almacen.guardar(temporal, clave, VideoContenidoValidador.contentType(ext), fotogramas.get(1), !enRevision);
            return new VideoSubido(clave,
                enRevision ? null : almacen.urlPublica(clave),
                enRevision ? null : almacen.urlPublica(AlmacenVideoContenido.clavePoster(clave)),
                enRevision, enRevision ? veredicto.motivo() : null, sonda.duracionSegundos());
        } finally {
            try {
                Files.deleteIfExists(temporal);
            } catch (IOException e) {
                log.warn("[contenido] no se pudo borrar el temporal del video: {}", e.getClass().getSimpleName());
            }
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
