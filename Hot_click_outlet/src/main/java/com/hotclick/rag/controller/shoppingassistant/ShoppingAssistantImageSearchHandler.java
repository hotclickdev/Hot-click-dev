package com.hotclick.rag.controller.shoppingassistant;

import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.rag.service.VectorSearchService;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.catalogo.MarketplaceCatalogo;
import com.hotclick.service.encargofoto.EncargoFotoSugerencias;
import com.hotclick.service.producto.ProductoCatalogQueries;
import com.hotclick.service.shoppingassistant.AsistenteCuotaDiaria;
import com.hotclick.service.storage.StorageImageValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * Búsqueda por imagen del asistente de compras.
 * La similitud es la que mide el buscador (distancia coseno) o la coincidencia de nombre ({@link SimilitudFoto}),
 * nunca un número por posición.
 */
@Component
public class ShoppingAssistantImageSearchHandler {

    private static final Logger log = LoggerFactory.getLogger(ShoppingAssistantImageSearchHandler.class);

    /** Desde esta similitud el resultado es «muy parecido»; por debajo, solo «parecido». */
    static final int SIMILITUD_ALTA = 80;

    private final ShoppingAssistantTenantGuard tenantGuard;
    private final VectorSearchService          vectorSearchService;
    private final GoogleVisionService          visionService;
    private final ProductoCatalogQueries       catalogQueries;
    private final AsistenteCuotaDiaria          cuota;
    private final EncargoFotoSugerencias       sugerencias;
    private final StorageImageValidator        imageValidator = new StorageImageValidator();

    ShoppingAssistantImageSearchHandler(ShoppingAssistantTenantGuard tenantGuard,
                                        VectorSearchService vectorSearchService,
                                        GoogleVisionService visionService,
                                        ProductoCatalogQueries catalogQueries,
                                        AsistenteCuotaDiaria cuota,
                                        EncargoFotoSugerencias sugerencias) {
        this.sugerencias         = sugerencias;
        this.cuota               = cuota;
        this.tenantGuard         = tenantGuard;
        this.vectorSearchService = vectorSearchService;
        this.visionService       = visionService;
        this.catalogQueries      = catalogQueries;
    }

    public ResponseEntity<Map<String, Object>> searchByImage(MultipartFile image, String empresaSlug,
                                                             String visitorId) {
        if (image.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen está vacía");
        }
        if (image.getSize() > 5 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen no puede superar 5 MB");
        }
        String ct = image.getContentType();
        if (ct == null || (!ct.startsWith("image/jpeg") && !ct.startsWith("image/png")
                && !ct.startsWith("image/webp") && !ct.startsWith("image/gif"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formato no permitido. Usá JPG, PNG o WebP");
        }

        byte[] bytes;
        try {
            bytes = image.getBytes();
        } catch (Exception e) {
            log.warn("[img-search] Error leyendo imagen: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo procesar la imagen");
        }
        if (!imageValidator.esImagenPorContenido(bytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo no es una imagen válida");
        }

        boolean marketplace = MarketplaceCatalogo.esMarketplace(empresaSlug);
        Long empresaId = idEmpresaParaBusqueda(empresaSlug, marketplace);

        // ALTO-1: Vision cuesta dinero → misma cuota que el chat, ANTES de llamar a Vision.
        AsistenteCuotaDiaria.Reserva reserva = cuota.reservar(empresaId, marketplace, visitorId);
        if (!reserva.permitida()) {
            Map<String, Object> agotado = new LinkedHashMap<>();
            agotado.put("analisis",   Map.of());
            agotado.put("productos",  List.of());
            agotado.put("encontrado", false);
            agotado.put("mensaje",    reserva.mensaje());
            agotado.put("acciones",   reserva.acciones());
            return ResponseEntity.ok(agotado);
        }

        GoogleVisionService.VisionResult vision;
        try {
            // Sin EXIF/GPS: se re-codifica a JPEG antes de salir al proveedor de visión (Ley 8968).
            byte[] limpia = com.hotclick.service.moderacion.ImagenSinMetadatos.limpiar(bytes, 1568, 0.85);
            String base64 = Base64.getEncoder().encodeToString(limpia);
            vision = visionService.analizar(base64);
        } catch (com.hotclick.exception.ImagenOcupadaException e) {
            cuota.devolver(reserva);
            throw e;   // GlobalExceptionHandler → 503 con Retry-After
        } catch (Exception e) {
            cuota.devolver(reserva);
            log.warn("[img-search] Error leyendo imagen: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo procesar la imagen");
        }

        // Construir query de texto a partir de las etiquetas de Vision
        String etiquetaPrincipal = vision.getEtiquetaPrincipal();
        String categoriaFisica   = vision.getCategoriaFisica();
        String query = buildImageQuery(vision);

        // Falló el proveedor y no hay etiquetas: no se sabe si el producto está, así que no es «sin coincidencias».
        boolean fallido = vision.fallo && query.isBlank();
        // Sin análisis (falló o no hay clave de Vision) la persona no recibió nada: no le gasta el cupo del día.
        if (fallido || !visionService.estaConfigurada()) cuota.devolver(reserva);
        if (fallido) {
            return analisisFallido();
        }

        VectorSearchService.ResultadoFoto encontrados = query.isBlank()
            ? new VectorSearchService.ResultadoFoto(List.of(), List.of())
            : vectorSearchService.buscarParaFoto(empresaId, query, 5, marketplace);
        List<VectorSearchService.ProductoPuntuado> coincidencias = encontrados.coincidencias();

        // Tienda y categoría de cada resultado (Figma 27:882): la tienda con la regla pública del catálogo.
        Map<Long, String> tiendas = catalogQueries.tiendasVisibles(
            coincidencias.stream().map(c -> c.producto().id()).filter(Objects::nonNull).toList());
        List<Map<String, Object>> productosConSim = coincidencias.stream()
            .map(c -> productoJson(c, SimilitudFoto.puntaje(vision.etiquetas, c.producto().nombre(), c.similitud()), tiendas))
            .toList();

        Map<String, Object> analisis = new LinkedHashMap<>();
        analisis.put("etiquetaPrincipal", etiquetaPrincipal);
        analisis.put("categoria",         categoriaFisica);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("analisis",   analisis);
        result.put("productos",  productosConSim);
        result.put("encontrado", !productosConSim.isEmpty());
        result.put("confianza",  confianza(productosConSim));
        // Sin clave de Vision la foto nunca se reconoce: el cliente debe decir «no disponible», no «no está en el catálogo».
        result.put("analisisDisponible", visionService.estaConfigurada());

        // Encargo y negocios parecidos: solo en el marketplace y con el interruptor encendido.
        if (marketplace && sugerencias.habilitadas()) {
            result.put("encargos", sugerencias.para(query, encontrados.cercanos()));
        }

        log.debug("[img-search] empresa={} etiqueta='{}' resultados={}",
            empresaId, etiquetaPrincipal, productosConSim.size());

        return ResponseEntity.ok(result);
    }

    /** 503: el proveedor no analizó la foto. El detalle queda en el log del servidor, no en la respuesta. */
    private static ResponseEntity<Map<String, Object>> analisisFallido() {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("analisis",           Map.of());
        cuerpo.put("productos",          List.of());
        cuerpo.put("encontrado",         false);
        cuerpo.put("analisisDisponible", true);
        cuerpo.put("analisisFallo",      true);
        cuerpo.put("message",            "No pudimos analizar la foto, probá de nuevo");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(cuerpo);
    }

    /** ALTA si algo es muy parecido de verdad; BAJA si solo hay parecidos; NINGUNA sin resultados. */
    private static String confianza(List<Map<String, Object>> productos) {
        if (productos.isEmpty()) return "NINGUNA";
        boolean alta = productos.stream().anyMatch(p -> p.get("similarity") instanceof Integer s && s >= SIMILITUD_ALTA);
        return alta ? "ALTA" : "BAJA";
    }

    private static Map<String, Object> productoJson(VectorSearchService.ProductoPuntuado c, Integer similitud,
                                                    Map<Long, String> tiendas) {
        ProductoContexto p = c.producto();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id",              p.id());
        m.put("nombre",          p.nombre());
        m.put("sku",             p.sku());
        m.put("precio",          p.precio());
        m.put("descripcionCorta", p.descripcionCorta());
        m.put("imagenUrl",       p.imagenUrl());
        m.put("empresaNombre",   tiendas.get(p.id()));
        m.put("categoria",       p.categoria());
        m.put("similarity",      similitud);
        return m;
    }

    /**
     * En el marketplace la búsqueda no filtra por empresa. Si no existe la fila
     * con slug {@code hotclick}, igual hay que analizar la foto.
     */
    private Long idEmpresaParaBusqueda(String empresaSlug, boolean marketplace) {
        if (marketplace) {
            return null;
        }
        return tenantGuard.requireEmpresaActivaForImageSearch(empresaSlug).getId();
    }

    private String buildImageQuery(GoogleVisionService.VisionResult vision) {
        List<String> partes = new ArrayList<>();
        if (!vision.webEntities.isEmpty()) {
            vision.webEntities.stream().limit(3)
                .map(e -> e.description)
                .forEach(partes::add);
        }
        if (!vision.labelsFisicos.isEmpty()) {
            vision.labelsFisicos.stream().limit(2).forEach(partes::add);
        }
        // bestGuessLabels quedan en etiquetas. Sin esto, una foto reconocida
        // buscaba con query vacía y el catálogo devolvía cero productos.
        vision.etiquetas.stream().limit(2).filter(e -> !partes.contains(e)).forEach(partes::add);
        return String.join(" ", partes);
    }
}
