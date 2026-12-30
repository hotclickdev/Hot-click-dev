package com.hotclick.controller;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.BccrService;
import com.hotclick.service.ExtraccionService;
import com.hotclick.service.ExtraccionService.ResultadoExtraccion;
import com.hotclick.service.GoogleVisionService;
import com.hotclick.service.PrecioSugeridoService;
import com.hotclick.service.PublicacionFacebookService;
import com.hotclick.service.ai.CupoIaHerramientas;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;


/**
 * Hallazgo 4 (auditoría 2026-12-01): solo ADMIN o EMPRENDEDOR (un comprador ya no puede gastar IA ni
 * escribir precios). El producto se busca SIEMPRE con la empresa de la sesión ({@code requireEmpresaId});
 * un id de otra tienda responde 404 y nunca llega a la IA ni a la base. Las rutas que usan IA gastan cupo
 * ({@link CupoIaHerramientas}) antes de llamarla.
 */
@RestController
@RequestMapping("/api/extraccion")
@PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
public class ExtraccionController {

    private static final Logger log = LoggerFactory.getLogger(ExtraccionController.class);

    @Autowired private GoogleVisionService visionService;
    @Autowired private ExtraccionService extraccionService;
    @Autowired private PrecioSugeridoService precioService;
    @Autowired private PublicacionFacebookService publicacionService;
    @Autowired private ProductoRepository productoRepo;
    @Autowired private BccrService bccrService;
    @Autowired private CompanyScope companyScope;
    @Autowired private CupoIaHerramientas cupoIa;

    // Rate limit: max 10 llamadas IA por empresa por minuto (evita costos descontrolados #25)
    private static final int AI_MAX_PER_MINUTE = 10;
    private static final int MAX_IMAGENES_DETALLES = 5;
    /** Tope por imagen antes de leerla a memoria o enviarla a base64. */
    private static final long MAX_BYTES_IMAGEN = 10L * 1024 * 1024;
    private static final String MSG_IMAGEN_MUY_PESADA = "La imagen no puede superar 10 MB";
    private static final com.hotclick.service.storage.StorageImageValidator VALIDADOR_IMAGEN =
        new com.hotclick.service.storage.StorageImageValidator();

    /** Vacío, >10 MB o cuyo contenido no sea imagen: 400 sin leer el archivo ni gastar cupo IA. */
    private static ResponseEntity<ResponseDTO> validarImagen(MultipartFile img) throws java.io.IOException {
        if (img.isEmpty())
            return ResponseEntity.badRequest().body(ResponseDTO.error("La imagen es requerida"));
        if (img.getSize() > MAX_BYTES_IMAGEN)
            return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_IMAGEN_MUY_PESADA));
        String ct = img.getContentType();
        if (ct == null || !ct.startsWith("image/"))
            return ResponseEntity.badRequest().body(ResponseDTO.error("El archivo debe ser una imagen"));
        // Magic bytes con solo los primeros 12 bytes del stream: no se carga la imagen completa a memoria aquí.
        try (var in = img.getInputStream()) {
            if (!VALIDADOR_IMAGEN.esImagenPorContenido(in.readNBytes(12)))
                return ResponseEntity.badRequest().body(ResponseDTO.error("El archivo debe ser una imagen"));
        }
        return null;
    }
    private final Cache<Long, AtomicInteger> aiCallsPerMinute = Caffeine.newBuilder()
        .maximumSize(5_000)
        .expireAfterWrite(60, TimeUnit.SECONDS)
        .build();

    /**
     * Analiza una imagen y extrae precios de ecommerce.
     * Si se pasa productoId, guarda los precios en BD y genera entrada FB.
     */
    private ResponseEntity<ResponseDTO> checkAiRateLimit() {
        Long eid = companyScope.getCurrentEmpresaId();
        if (eid != null) {
            int calls = aiCallsPerMinute.asMap()
                .computeIfAbsent(eid, k -> new AtomicInteger(0))
                .incrementAndGet();
            if (calls > AI_MAX_PER_MINUTE) {
                return ResponseEntity.status(429).body(ResponseDTO.error(
                    "Límite de análisis IA alcanzado (" + AI_MAX_PER_MINUTE + "/minuto). Esperá un momento e intentá de nuevo."));
            }
        }
        return null;
    }

    @PostMapping("/analizar")
    public ResponseEntity<ResponseDTO> analizar(
            @RequestParam MultipartFile imagen,
            @RequestParam(required = false) Long productoId) {
        // IDOR: el producto se valida antes de gastar IA; si no es de la empresa de la sesión → 404.
        Producto producto = productoId != null ? productoDeMiEmpresa(productoId) : null;
        // Sin negocio solo pasa el administrador de plataforma: nadie más gasta IA.
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        try {
            // Validar antes del rate limit: una petición inválida no debe consumir el cupo.
            var valida = validarImagen(imagen);
            if (valida != null) return valida;
            var rateLimitResponse = checkAiRateLimit();
            if (rateLimitResponse != null) return rateLimitResponse;

            String base64 = Base64.getEncoder().encodeToString(
                com.hotclick.service.moderacion.ImagenSinMetadatos.limpiar(imagen.getBytes(), 1568, 0.85));
            cupoIa.reservar(empresaId, CupoIaHerramientas.Herramienta.EXTRACCION);
            boolean iaRespondio = false;
            try {
                ResultadoExtraccion resultado = extraccionService.extraer(base64, visionService);
                // El proveedor caído no lanza: Vision devuelve VisionResult.conFallo(). Con respuesta
                // del proveedor la consulta queda gastada, aunque falle algo después (guardar/publicar).
                iaRespondio = !resultado.proveedorFallo;

                // Con el proveedor caído no se toca lo guardado: guardarPrecios borra los precios anteriores.
                if (producto != null && !resultado.proveedorFallo) {
                    precioService.guardarPrecios(producto, resultado);
                    publicacionService.crearOActualizar(producto.getId(), null);
                }

                return ResponseEntity.ok(ResponseDTO.success("Análisis completado", resultado));
            } finally {
                if (!iaRespondio) cupoIa.devolver(empresaId);
            }
        } catch (PlanLimitException e) {
            throw e;
        } catch (com.hotclick.exception.ImagenOcupadaException e) {
            return ocupada(e);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /** Busca precios por nombre de producto (sin Vision API). */
    @PostMapping("/buscar")
    public ResponseEntity<ResponseDTO> buscarPorNombre(
            @RequestBody Map<String, Object> body) {
        String nombre = body.get("nombre") instanceof String n ? n : null;
        if (nombre == null || nombre.isBlank())
            return ResponseEntity.badRequest().body(ResponseDTO.error("El nombre del producto es requerido"));
        Long productoId;
        try {
            productoId = body.get("productoId") != null ? Long.valueOf(body.get("productoId").toString()) : null;
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("productoId inválido"));
        }
        // IDOR: validar dueño antes de buscar (404 si es de otra empresa).
        Producto producto = productoId != null ? productoDeMiEmpresa(productoId) : null;
        // El scraper hace peticiones salientes: mismo tope por empresa que el análisis con IA.
        var rateLimitResponse = checkAiRateLimit();
        if (rateLimitResponse != null) return rateLimitResponse;
        try {
            var resultado = extraccionService.extraerPorNombre(nombre);

            if (producto != null) {
                precioService.guardarPrecios(producto, resultado);
                publicacionService.crearOActualizar(producto.getId(), null);
            }

            return ResponseEntity.ok(ResponseDTO.success("Búsqueda completada", resultado));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /**
     * Producto de la empresa de la sesión (nunca del id de empresa que mande el cliente). Sin empresa
     * en la sesión → 403 (EmpresaRequeridaException); de otra empresa o inexistente → 404.
     */
    private Producto productoDeMiEmpresa(Long productoId) {
        Long empresaId = companyScope.requireEmpresaId();
        return productoRepo.findByIdAndEmpresaId(productoId, empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
    }

    /** Devuelve el tipo de cambio USD→CRC actual del BCCR. */
    @GetMapping("/tipo-cambio")
    public ResponseEntity<ResponseDTO> tipoCambio() {
        int tc = bccrService.getTipoCambioVenta();
        return ResponseEntity.ok(ResponseDTO.success("Tipo de cambio", Map.of("tipoCambio", tc)));
    }

    /** Analiza una o varias imágenes y devuelve detalles del producto para auto-completar el formulario. */
    @PostMapping("/detalles-producto")
    public ResponseEntity<ResponseDTO> detallesProducto(
            @RequestParam("imagenes") List<MultipartFile> imagenes) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        try {
            if (imagenes == null || imagenes.isEmpty())
                return ResponseEntity.badRequest().body(ResponseDTO.error("Se requiere al menos una imagen"));

            if (imagenes.size() > MAX_IMAGENES_DETALLES)
                return ResponseEntity.badRequest().body(ResponseDTO.error(
                    "Podés analizar hasta " + MAX_IMAGENES_DETALLES + " imágenes a la vez."));

            // Validar todas antes del rate limit: una petición inválida no debe consumir el cupo.
            List<String> base64List = new ArrayList<>();
            for (MultipartFile img : imagenes) {
                var valida = validarImagen(img);
                if (valida != null) return valida;
            }
            var rateLimitResponse = checkAiRateLimit();
            if (rateLimitResponse != null) return rateLimitResponse;

            for (MultipartFile img : imagenes) {
                try {
                    // Sin EXIF/GPS; nunca se envía el original.
                    base64List.add(Base64.getEncoder().encodeToString(
                        com.hotclick.service.moderacion.ImagenSinMetadatos.limpiar(img.getBytes(), 1568, 0.85)));
                } catch (com.hotclick.exception.ImagenOcupadaException e) {
                    throw e;
                } catch (Exception e) {
                    log.warn("[extraccion] imagen omitida: no se pudo limpiar");
                }
            }

            if (base64List.isEmpty())
                return ResponseEntity.badRequest().body(ResponseDTO.error("Ninguna imagen válida recibida"));

            cupoIa.reservar(empresaId, CupoIaHerramientas.Herramienta.EXTRACCION);
            boolean iaRespondio = false;
            try {
                var detalles = extraccionService.extraerDetallesProducto(base64List, visionService, empresaId);
                // Gemini caído no lanza, llega el resultado marcado. Con datos parciales de Vision la
                // consulta queda gastada; solo se devuelve si el proveedor falló y no se obtuvo nada.
                iaRespondio = !detalles.proveedorFallo || !sinDatos(detalles);
                return ResponseEntity.ok(ResponseDTO.success("Detalles extraídos", detalles));
            } finally {
                if (!iaRespondio) cupoIa.devolver(empresaId);
            }
        } catch (PlanLimitException e) {
            throw e;
        } catch (com.hotclick.exception.ImagenOcupadaException e) {
            return ocupada(e);
        } catch (Exception e) {
            log.error("Error en detalles-producto: {}", e.getMessage());
            return ResponseEntity.ok(ResponseDTO.success("Análisis completado", new ExtraccionService.DetallesProducto()));
        }
    }

    /** Sin datos reales del proveedor (las plantillas de relleno no cuentan como resultado). */
    private static boolean sinDatos(ExtraccionService.DetallesProducto d) {
        return esVacio(d.nombre) && esVacio(d.marca) && esVacio(d.descripcionLarga)
            && esVacio(d.fuenteDetalles)
            && (d.todasEtiquetas == null || d.todasEtiquetas.isEmpty())
            && (d.precios == null || d.precios.isEmpty());
    }

    private static boolean esVacio(String s) {
        return s == null || s.isBlank();
    }

    /** Semáforo de decodificación ocupado: 503 para que el cliente reintente (no es un error de la imagen). */
    private static ResponseEntity<ResponseDTO> ocupada(com.hotclick.exception.ImagenOcupadaException e) {
        return ResponseEntity.status(503)
            .header("Retry-After", String.valueOf(com.hotclick.exception.ImagenOcupadaException.RETRY_AFTER_SEGUNDOS))
            .body(ResponseDTO.error(e.getMessage()));
    }
}
