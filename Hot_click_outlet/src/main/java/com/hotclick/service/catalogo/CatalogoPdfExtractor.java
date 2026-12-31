package com.hotclick.service.catalogo;

import com.hotclick.dto.ProductoExtraidoDto;
import com.hotclick.service.storage.StorageImageValidator;
import net.coobird.thumbnailator.Thumbnails;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class CatalogoPdfExtractor {

    private static final Logger log = LoggerFactory.getLogger(CatalogoPdfExtractor.class);

    private static final int MAX_PRODUCTOS = 100;
    private static final int MAX_PAGINAS_VISION = 45;
    private static final int PAGINAS_POR_LOTE_VISION = 6;
    private static final int DPI_RENDER_VISION = 100;
    private static final int MAX_TEXT_CHARS = 14_000;

    static final String MSG_DEMASIADAS_PAGINAS = "El PDF tiene demasiadas páginas (máximo %d). Dividilo en partes.";
    static final String MSG_OCUPADO = "Hay otros catálogos PDF procesándose. Intentá de nuevo en un momento.";

    /** Hallazgo 11: PDFs procesándose a la vez en el servidor (cada uno puede usar bastante memoria). */
    private final Semaphore enProceso;
    private final CatalogoClaudeClient claudeClient;
    private final PaginasPdfPendientes paginasPendientes;
    private final int maxPaginas;
    private final long maxMemoriaBytes;

    public CatalogoPdfExtractor(CatalogoClaudeClient claudeClient, PaginasPdfPendientes paginasPendientes,
                                @Value("${hotclick.catalogo.pdf.max-paginas:100}") int maxPaginas,
                                @Value("${hotclick.catalogo.pdf.max-memoria-mb:64}") long maxMemoriaMb,
                                @Value("${hotclick.catalogo.pdf.concurrentes:2}") int concurrentes) {
        this.claudeClient = claudeClient;
        this.paginasPendientes = paginasPendientes;
        this.maxPaginas = Math.max(1, maxPaginas);
        this.maxMemoriaBytes = Math.max(8, maxMemoriaMb) * 1024 * 1024;
        this.enProceso = new Semaphore(Math.max(1, concurrentes));
    }

    public List<ProductoExtraidoDto> extraerDePdf(MultipartFile archivo, Long empresaId) throws Exception {
        // El plazo empieza antes de la cola: la espera por un cupo también cuenta para el proxy.
        try (PlazoLectura plazo = PlazoLectura.iniciar()) {
            if (!enProceso.tryAcquire(15, TimeUnit.SECONDS)) throw new IllegalArgumentException(MSG_OCUPADO);
            try {
                return extraer(archivo.getBytes(), empresaId);
            } finally {
                enProceso.release();
            }
        }
    }

    private List<ProductoExtraidoDto> extraer(byte[] pdfBytes, Long empresaId) throws Exception {
        String texto;
        int numPaginas;
        try (PDDocument pdf = cargar(pdfBytes)) {
            numPaginas = pdf.getNumberOfPages();
            verificarPaginas(numPaginas, maxPaginas);
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(numPaginas);
            texto = stripper.getText(pdf).trim();
        }

        // Sin nombre de archivo ni texto del catálogo en logs (inyección de líneas y datos del vendedor).
        log.info("[import-pdf] {} páginas, {} chars de texto extraído", numPaginas, texto.length());

        if (!texto.isBlank()) {
            return claudeClient.extraerConClaude(truncar(texto), "catálogo PDF", empresaId);
        }

        log.info("[import-pdf] sin texto extraíble, se reintenta con visión (páginas rasterizadas)");
        return extraerDePdfEscaneado(pdfBytes, numPaginas, empresaId);
    }

    /**
     * Hallazgo 11: memoria acotada. Hasta {@code max-memoria-mb} en RAM y el resto en archivo temporal,
     * con un tope total de 4 veces eso: un PDF que se infla más falla en vez de tumbar la JVM.
     */
    private PDDocument cargar(byte[] pdfBytes) throws IOException {
        MemoryUsageSetting memoria = MemoryUsageSetting.setupMixed(maxMemoriaBytes, maxMemoriaBytes * 4);
        return Loader.loadPDF(pdfBytes, "", null, null, memoria.streamCache);
    }

    static void verificarPaginas(int numPaginas, int maxPaginas) {
        if (numPaginas > maxPaginas) {
            throw new IllegalArgumentException(String.format(MSG_DEMASIADAS_PAGINAS, maxPaginas));
        }
    }

    private List<ProductoExtraidoDto> extraerDePdfEscaneado(byte[] pdfBytes, int numPaginas, Long empresaId) throws Exception {
        int paginasAProcesar = Math.min(numPaginas, MAX_PAGINAS_VISION);
        if (numPaginas > MAX_PAGINAS_VISION) {
            log.warn("[import-pdf] PDF de {} páginas supera el máximo de {} páginas para visión — se procesan solo las primeras",
                numPaginas, MAX_PAGINAS_VISION);
        }

        List<ProductoExtraidoDto> resultado = new ArrayList<>();
        try (PDDocument pdf = cargar(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(pdf);
            // R2: deja a PDFBox submuestrear imágenes embebidas más grandes que la salida.
            renderer.setSubsamplingAllowed(true);

            for (int inicio = 0; inicio < paginasAProcesar && resultado.size() < MAX_PRODUCTOS; inicio += PAGINAS_POR_LOTE_VISION) {
                int fin = Math.min(inicio + PAGINAS_POR_LOTE_VISION, paginasAProcesar);
                List<Map<String, Object>> contenido = new ArrayList<>();

                for (int i = inicio; i < fin; i++) {
                    byte[] jpg;
                    // R2: una página chica puede traer una imagen embebida de 30000×30000; se lee
                    // ancho/alto del diccionario del XObject, sin decodificarla, y se rechaza el PDF.
                    verificarImagenesEmbebidas(pdf.getPage(i).getResources());
                    // FULL-01: no rasterizar páginas gigantes (MediaBox enorme → BufferedImage de GB).
                    var caja = pdf.getPage(i).getCropBox();
                    double escala = DPI_RENDER_VISION / 72.0;
                    double anchoPx = caja.getWidth() * escala;
                    double altoPx = caja.getHeight() * escala;
                    if (anchoPx > StorageImageValidator.MAX_LADO_PX || altoPx > StorageImageValidator.MAX_LADO_PX
                            || anchoPx * altoPx > StorageImageValidator.MAX_PIXELES) {
                        log.warn("[import-pdf] página {} demasiado grande para rasterizar ({}x{} px) — se omite",
                            i + 1, (long) anchoPx, (long) altoPx);
                        continue;
                    }
                    try {
                        BufferedImage img = renderer.renderImageWithDPI(i, DPI_RENDER_VISION);
                        jpg = aJpegBytes(img);
                    } catch (Exception | OutOfMemoryError e) {
                        log.warn("[import-pdf] no se pudo renderizar página {}: {}", i + 1, e.getMessage());
                        continue;
                    }

                    // Hallazgo 11: la página NO se publica todavía. Queda en memoria y se sube (con filtro) solo
                    // si el vendedor confirma un producto que la usa (ver CatalogoImageRelocationService).
                    String urlReferencia = paginasPendientes.guardar(jpg);

                    contenido.add(Map.of("type", "text", "text",
                        "Página " + (i + 1) + " del catálogo (imagen de referencia: " + urlReferencia + "):"));
                    contenido.add(Map.of("type", "image", "source", Map.of(
                        "type", "base64",
                        "media_type", "image/jpeg",
                        "data", Base64.getEncoder().encodeToString(jpg))));
                }

                if (contenido.isEmpty()) {
                    continue;
                }

                contenido.add(Map.of("type", "text", "text",
                    "Para cada producto que encuentres, usá como imagenPrincipalUrl la 'imagen de referencia' " +
                        "de la página en la que aparece (te la di arriba de cada imagen) — es la foto de la página " +
                        "completa, no un recorte del producto individual. Si una página no tiene imagen de referencia, poné null."));

                try {
                    List<ProductoExtraidoDto> productosLote = claudeClient.extraerConClaudeVision(contenido, empresaId);
                    resultado.addAll(productosLote);
                    log.info("[import-pdf] páginas {}-{}: {} productos", inicio + 1, fin, productosLote.size());
                } catch (com.hotclick.exception.PlanLimitException e) {
                    // Sin cupo para el siguiente lote: se entrega lo leído; si no hay nada, se avisa del cupo.
                    if (resultado.isEmpty()) throw e;
                    break;
                } catch (RespuestaIaCortadaException e) {
                    throw e; // saltar el lote dejaría la vista previa incompleta sin aviso
                } catch (Exception e) {
                    log.warn("[import-pdf] falló la extracción del lote de páginas {}-{}: {}", inicio + 1, fin, e.getMessage());
                }
            }
        }

        if (resultado.isEmpty()) {
            throw new IllegalArgumentException(
                "No se pudieron extraer productos de este PDF escaneado. Probá con el modo URL o CSV.");
        }

        return resultado.size() > MAX_PRODUCTOS ? resultado.subList(0, MAX_PRODUCTOS) : resultado;
    }

    static final String MSG_IMAGEN_EMBEBIDA_GRANDE =
        "El PDF trae una imagen demasiado grande para procesar (máximo 40 megapíxeles).";

    /**
     * R2: recorre los XObject de imagen de los recursos de la página (y de los Form XObject
     * anidados) y rechaza cualquiera con Width × Height por encima de
     * {@link StorageImageValidator#MAX_PIXELES}. Lee solo el diccionario COS: nunca llama a
     * {@code getImage()}, que es lo que decodifica.
     *
     * @throws IllegalArgumentException si alguna imagen supera el tope (→ 400).
     */
    static void verificarImagenesEmbebidas(PDResources recursos) {
        if (recursos == null) return;
        verificarImagenesEmbebidas(recursos.getCOSObject(), new HashSet<>(), 0);
    }

    private static void verificarImagenesEmbebidas(COSDictionary recursos, Set<COSBase> vistos, int profundidad) {
        if (recursos == null || profundidad > 10 || !vistos.add(recursos)) return;
        COSDictionary xobjetos = recursos.getCOSDictionary(COSName.XOBJECT);
        if (xobjetos == null) return;
        for (COSName nombre : xobjetos.keySet()) {
            if (!(xobjetos.getDictionaryObject(nombre) instanceof COSStream xobjeto)) continue;
            COSName subtipo = xobjeto.getCOSName(COSName.SUBTYPE);
            if (COSName.IMAGE.equals(subtipo)) {
                long ancho = Math.max(0, xobjeto.getInt(COSName.WIDTH, 0));
                long alto = Math.max(0, xobjeto.getInt(COSName.HEIGHT, 0));
                if (ancho * alto > StorageImageValidator.MAX_PIXELES) {
                    log.warn("[import-pdf] imagen embebida {} de {}x{} — se rechaza el PDF", nombre.getName(), ancho, alto);
                    throw new IllegalArgumentException(MSG_IMAGEN_EMBEBIDA_GRANDE);
                }
            } else if (COSName.FORM.equals(subtipo)) {
                verificarImagenesEmbebidas(xobjeto.getCOSDictionary(COSName.RESOURCES), vistos, profundidad + 1);
            }
        }
    }

    private byte[] aJpegBytes(BufferedImage img) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thumbnails.of(img).scale(1.0).outputQuality(0.85).outputFormat("jpg").toOutputStream(out);
        return out.toByteArray();
    }

    private String truncar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.length() > MAX_TEXT_CHARS ? texto.substring(0, MAX_TEXT_CHARS) + "\n[... texto truncado ...]" : texto;
    }
}
