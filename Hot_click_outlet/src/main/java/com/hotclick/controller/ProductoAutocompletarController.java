package com.hotclick.controller;

import com.hotclick.repository.CategoriaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ClaudeProductoVisionService;
import com.hotclick.service.ClaudeProductoVisionService.AnalisisFallidoException;
import com.hotclick.service.ClaudeProductoVisionService.Sugerencia;
import com.hotclick.service.producto.ProductoAutocompletarCuota;
import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.hotclick.dto.ResponseDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code POST /api/productos/autocompletar}: el negocio sube la foto de un producto y la IA propone la ficha
 * (nombre, descripciones, categoría, ocasiones, etiquetas). No crea nada: devuelve sugerencias para que la persona
 * las revise. Apagado por defecto ({@code hotclick.producto.autocompletar.enabled}): 404.
 *
 * <p>El negocio sale del token ({@link CompanyScope}), nunca del pedido: no hay parámetro de empresa.
 */
@RestController
@RequestMapping("/api/productos")
public class ProductoAutocompletarController {

    private static final Logger log = LoggerFactory.getLogger(ProductoAutocompletarController.class);

    static final long MAX_BYTES = 5L * 1024 * 1024;
    static final BigDecimal MAX_PRECIO = new BigDecimal("999999999");
    /** Colones: hasta 9 enteros y 2 decimales, sin exponente, signo ni separadores. El texto se valida ANTES de convertirlo. */
    private static final Pattern PRECIO = Pattern.compile("\\d{1,9}(\\.\\d{1,2})?");
    static final int MAX_LARGO_PRECIO = 12;

    private final CompanyScope companyScope;
    private final ProductoAutocompletarCuota cuota;
    private final ClaudeProductoVisionService vision;
    private final CategoriaRepository categorias;
    private final boolean habilitado;
    private final StorageImageValidator imageValidator = new StorageImageValidator();

    @Autowired
    public ProductoAutocompletarController(CompanyScope companyScope, ProductoAutocompletarCuota cuota,
            ClaudeProductoVisionService vision, CategoriaRepository categorias,
            @Value("${hotclick.producto.autocompletar.enabled:false}") boolean habilitado) {
        this.companyScope = companyScope;
        this.cuota = cuota;
        this.vision = vision;
        this.categorias = categorias;
        this.habilitado = habilitado;
    }

    @PostMapping(value = "/autocompletar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<Map<String, Object>> autocompletar(
            @RequestParam("imagen") MultipartFile imagen,
            @RequestParam(value = "precioVenta", required = false) String precioVenta) {
        if (!habilitado) throw new ResponseStatusException(HttpStatus.NOT_FOUND);

        // 403 si no hay negocio en el token (comprador, ADMIN sin impersonar, vendedor sin negocio).
        Long empresaId = companyScope.requireEmpresaId();

        byte[] bytes = leerImagen(imagen);
        BigDecimal precio = leerPrecio(precioVenta);
        if (!vision.estaConfigurada()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "El análisis no está disponible por ahora");
        }

        ProductoAutocompletarCuota.Reserva reserva = cuota.reservar(empresaId);
        if (reserva == null) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Llegaste al límite de autocompletados de hoy. Mañana podés usarlo de nuevo.");
        }

        Sugerencia s;
        try {
            // Las categorías son las del negocio del token (más las globales), nunca las que pida el cliente.
            s = vision.analizar(bytes, empresaId, precio, nombresDeCategorias(empresaId));
        } catch (AnalisisFallidoException e) {
            // Si Anthropic respondió y cobró (rechazo, respuesta cortada o fuera del esquema), el cupo se gasta:
            // devolverlo permitiría repetir fotos hechas para fallar sin que el tope diario avance.
            if (!e.cobrado()) cuota.devolver(reserva);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No pudimos analizar la foto, probá de nuevo");
        } catch (IllegalArgumentException e) {
            cuota.devolver(reserva);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo procesar la imagen");
        } catch (RuntimeException e) {
            cuota.devolver(reserva);
            log.warn("[producto-autocompletar] Error inesperado empresa={}: {}", empresaId, e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No pudimos analizar la foto, probá de nuevo");
        }
        return ResponseEntity.ok(aJson(s));
    }

    private byte[] leerImagen(MultipartFile imagen) {
        if (imagen == null || imagen.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen está vacía");
        }
        if (imagen.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen no puede superar 5 MB");
        }
        String ct = imagen.getContentType();
        if (ct == null || (!ct.startsWith("image/jpeg") && !ct.startsWith("image/png")
                && !ct.startsWith("image/webp") && !ct.startsWith("image/gif"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formato no permitido. Usá JPG, PNG o WebP");
        }
        byte[] bytes;
        try {
            bytes = imagen.getBytes();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo procesar la imagen");
        }
        if (!imageValidator.esImagenPorContenido(bytes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo no es una imagen válida");
        }
        return bytes;
    }

    private static BigDecimal leerPrecio(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String v = valor.strip();
        if (v.length() > MAX_LARGO_PRECIO || !PRECIO.matcher(v).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio de venta no es válido");
        }
        BigDecimal p = new BigDecimal(v);
        if (p.compareTo(MAX_PRECIO) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio de venta no es válido");
        }
        return p;
    }

    /**
     * Sin este manejador el global respondería 500 (y avisaría a Sentry) por un 404 de función apagada, un 400 de
     * entrada inválida, un 429 de cupo agotado o un 502 del proveedor.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ResponseDTO> estado(ResponseStatusException ex) {
        String mensaje = ex.getReason() == null ? "Recurso no encontrado" : ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(ResponseDTO.error(mensaje));
    }

    /** Tope fijo: al prompt no entran más de 120 nombres, así que no se arma una lista mayor. */
    private List<String> nombresDeCategorias(Long empresaId) {
        return categorias.findNombresActivosDeEmpresaOGlobales(empresaId, Constants.ESTADO_ACTIVO,
            PageRequest.of(0, ClaudeProductoVisionService.MAX_CATEGORIAS_EN_PROMPT));
    }

    private static Map<String, Object> aJson(Sugerencia s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nombre", s.nombre());
        m.put("descripcionCorta", s.descripcionCorta());
        m.put("descripcionLarga", s.descripcionLarga());
        m.put("categoriaSugerida", s.categoriaSugerida());
        m.put("ocasionesSugeridas", s.ocasionesSugeridas());
        m.put("etiquetas", s.etiquetas());
        m.put("confianza", s.confianza());
        return m;
    }
}
