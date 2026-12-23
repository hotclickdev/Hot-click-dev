package com.hotclick.service.moderacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.storage.StorageImageValidator;
import net.coobird.thumbnailator.Thumbnails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Reduce la imagen (máx. 768 px, JPEG, sin metadatos), la manda en paralelo a todos los proveedores con un
 * tope de tiempo y aplica la {@link PoliticaModeracionImagen}. Nunca lanza: si algo falla, el veredicto es
 * PENDIENTE_REVISION (fail-closed).
 */
@Service
public class AnalizadorImagen {

    private static final Logger log = LoggerFactory.getLogger(AnalizadorImagen.class);
    static final int LADO_MAX = 768;
    private static final StorageImageValidator VALIDADOR = new StorageImageValidator();

    /** Resultado del análisis: estado, motivo genérico y los puntajes de cada proveedor en JSON. */
    public record Veredicto(String estado, String motivo, String puntajesJson, long latenciaMs) {}

    private final List<ProveedorModeracionImagen> proveedores;
    private final PoliticaModeracionImagen politica;
    private final Executor hilos;
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    public AnalizadorImagen(List<ProveedorModeracionImagen> proveedores,
                            @Value("${hotclick.moderacion.imagenes.umbral-rechazo:0.90}") double umbralRechazo,
                            @Value("${hotclick.moderacion.imagenes.umbral-duda:0.40}") double umbralDuda,
                            @Qualifier("moderacionImagenExecutor") Executor hilos) {
        this.hilos = hilos;
        this.proveedores = List.copyOf(proveedores);
        this.politica = new PoliticaModeracionImagen(umbralRechazo, umbralDuda);
    }

    public boolean algunoConfigurado() {
        return proveedores.stream().anyMatch(ProveedorModeracionImagen::configurado);
    }

    public Veredicto analizar(byte[] bytes, long timeoutMs) {
        return analizar(bytes, timeoutMs, ContextoModeracion.GENERAL);
    }

    /** Igual que {@link #analizar(byte[], long)} pero con las reglas del contexto (v3 en el espacio de contenido). */
    public Veredicto analizar(byte[] bytes, long timeoutMs, ContextoModeracion contexto0) {
        final ContextoModeracion contexto = contexto0 == null ? ContextoModeracion.GENERAL : contexto0;
        long inicio = System.currentTimeMillis();
        byte[] reducido;
        try {
            reducido = reducir(bytes);
        } catch (Exception | OutOfMemoryError e) {
            // WebP/AVIF sin lector, archivo corrupto, etc.: no se pudo mirar → duda.
            return new Veredicto(com.hotclick.model.ImagenModerada.PENDIENTE_REVISION,
                PoliticaModeracionImagen.MOTIVO_SIN_ANALISIS, "{\"error\":\"formato no analizable\"}",
                System.currentTimeMillis() - inicio);
        }
        List<CompletableFuture<ResultadoProveedor>> futuros = new ArrayList<>();
        for (ProveedorModeracionImagen p : proveedores) {
            CompletableFuture<ResultadoProveedor> futuro = new CompletableFuture<>();
            try {
                hilos.execute(() -> {
                    try {
                        futuro.complete(contexto.esContenido() ? p.analizar(reducido, contexto) : p.analizar(reducido));
                    } catch (RuntimeException e) {
                        futuro.complete(ResultadoProveedor.error(p.nombre(), "error inesperado"));
                    }
                });
            } catch (RuntimeException e) {
                futuro.complete(ResultadoProveedor.error(p.nombre(), "sin hilos libres"));
            }
            futuros.add(futuro.completeOnTimeout(
                ResultadoProveedor.error(p.nombre(), "tiempo agotado"), timeoutMs, TimeUnit.MILLISECONDS));
        }
        List<ResultadoProveedor> resultados = futuros.stream().map(CompletableFuture::join).toList();
        PoliticaModeracionImagen.Decision d = politica.decidir(resultados, contexto);
        return new Veredicto(d.estado(), d.motivo(), aJson(resultados), System.currentTimeMillis() - inicio);
    }

    /**
     * Versión mínima que sale del servidor: lado mayor ≤ 768 px, JPEG calidad 0,8, sin EXIF/GPS.
     * Mismo tope anti-bomba y semáforo de decodificación que las subidas. En GIF y WebP animados se lee solo
     * el primer cuadro, que es justo lo que se guarda: {@code StorageImageValidator.normalizar} los convierte a
     * un cuadro estático y nunca se publica la animación.
     */
    public static byte[] reducir(byte[] bytes) throws Exception {
        VALIDADOR.verificarDimensiones(bytes);
        return StorageImageValidator.conPermisoDeDecodificacion(() -> {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) throw new IOException("formato no analizable");
            var builder = Thumbnails.of(img);
            if (img.getWidth() > LADO_MAX || img.getHeight() > LADO_MAX) builder.size(LADO_MAX, LADO_MAX);
            else builder.scale(1.0);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            builder.imageType(BufferedImage.TYPE_INT_RGB).outputFormat("jpg").outputQuality(0.8).toOutputStream(out);
            return out.toByteArray();
        });
    }

    private String aJson(List<ResultadoProveedor> resultados) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (ResultadoProveedor r : resultados) {
            Map<String, Object> uno = new LinkedHashMap<>();
            uno.put("configurado", r.configurado());
            uno.put("ok", r.ok());
            uno.put("puntajes", r.puntajes());
            if (r.detalle() != null) uno.put("detalle", r.detalle());
            m.put(r.proveedor(), uno);
        }
        try {
            return mapper.writeValueAsString(m);
        } catch (Exception e) {
            log.debug("[moderacion-imagen] no se pudo serializar puntajes");
            return "{}";
        }
    }
}
