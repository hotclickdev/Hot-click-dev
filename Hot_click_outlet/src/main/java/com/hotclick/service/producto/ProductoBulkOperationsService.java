package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.TenantService;
import com.hotclick.utils.BarcodeNormalizer;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ProductoBulkOperationsService {

    private final ProductoRepository productoRepository;
    private final ProductoAltaService productoAltaService;
    private final AuditoriaAdminRegistroService auditoriaAdminRegistroService;
    private final TenantService tenantService;
    private final EmpresaRepository empresaRepository;
    private final ProductoAccessGuard productoAccessGuard;
    private final BodegaTenantGuard bodegaTenantGuard;
    private final Validator validator;
    private final ProductoCacheEvictor cacheEvictor;

    public ProductoBulkOperationsService(ProductoRepository productoRepository,
                                         ProductoAltaService productoAltaService,
                                         AuditoriaAdminRegistroService auditoriaAdminRegistroService,
                                         TenantService tenantService,
                                         EmpresaRepository empresaRepository,
                                         ProductoAccessGuard productoAccessGuard,
                                         BodegaTenantGuard bodegaTenantGuard,
                                         Validator validator,
                                         ProductoCacheEvictor cacheEvictor) {
        this.cacheEvictor = cacheEvictor;
        this.productoRepository = productoRepository;
        this.productoAltaService = productoAltaService;
        this.auditoriaAdminRegistroService = auditoriaAdminRegistroService;
        this.tenantService = tenantService;
        this.empresaRepository = empresaRepository;
        this.productoAccessGuard = productoAccessGuard;
        this.bodegaTenantGuard = bodegaTenantGuard;
        this.validator = validator;
    }

    public int archivarSinStock() {
        Long empresaId = productoAccessGuard.requireEmpresaIdOrAdmin();
        // tenant-global-ok: empresaId de requireEmpresaIdOrAdmin: null solo ADMIN
        List<Producto> sinStock = empresaId != null
            ? productoRepository.findActivosSinStockByEmpresaId(empresaId)
            : productoRepository.findActivosSinStock();
        sinStock.forEach(p -> p.setEstado(0));
        productoRepository.saveAll(sinStock);
        if (!sinStock.isEmpty()) cacheEvictor.evictProductosPublicos();
        return sinStock.size();
    }

    public int ajustarPrecios(double porcentaje) {
        double multiplicador = 1.0 + porcentaje / 100.0;
        Long empresaId = productoAccessGuard.requireEmpresaIdOrAdmin();
        // tenant-global-ok: ajustar-precios es solo ADMIN y usa requireEmpresaIdOrAdmin
        List<Producto> productos = empresaId != null
            ? productoRepository.findActivosByEmpresaId(empresaId)
            : productoRepository.findAllActivos();
        int actualizados = 0;
        for (Producto producto : productos) {
            if (producto.getPrecioVenta() != null) {
                producto.setPrecioVenta((int) Math.round(producto.getPrecioVenta() * multiplicador));
                actualizados++;
            }
        }
        productoRepository.saveAll(productos);
        if (actualizados > 0) cacheEvictor.evictProductosPublicos();
        return actualizados;
    }

    /** Tope de filas por lote; el controlador responde 400 si llega más. */
    public static final int MAX_FILAS = 200;

    public static final String FILA_CREADO = "CREADO";
    public static final String FILA_DUPLICADO = "DUPLICADO";
    public static final String FILA_ERROR = "ERROR";

    /**
     * Importación masiva con resultado por fila. Contrato (compatible hacia atrás): {@code data} conserva
     * {@code ok} y {@code errors}; añade {@code total}, {@code omitidos} y {@code filas}
     * (lista de {@code {fila, estado, productoId?, mensaje?}} con fila base 1).
     * <ul>
     *   <li>Una fila mala (validación, moderación, categoría inexistente...) no aborta el resto.</li>
     *   <li>Dedupe dentro del negocio por código de barras (normalizado) y por SKU: si ya existe (o se repite
     *       en el mismo lote) la fila se omite como DUPLICADO y NO se modifica el producto existente
     *       (precios y stock intactos), así reimportar el mismo archivo no duplica nada.</li>
     *   <li>Cada fila es su propia transacción (alta + reglas de publicación); el lote está acotado a
     *       {@link #MAX_FILAS}. Reimportar tras un corte es seguro gracias al dedupe.</li>
     *   <li>Un SKU nuevo enviado se descarta: el SKU de los productos nuevos lo asigna el sistema por negocio.</li>
     * </ul>
     */
    public BulkImportResult importar(List<ProductoRequestDTO> dtos, String adminCorreo) {
        // IDOR-09: la empresa sale siempre de la sesión; sin empresa → 403 (nunca productos huérfanos)
        Long empresaId = productoAccessGuard.requireEmpresaId();
        if (dtos == null || dtos.isEmpty() || dtos.size() > MAX_FILAS) {
            throw new IllegalArgumentException("El bulk acepta entre 1 y " + MAX_FILAS + " productos por lote");
        }
        Empresa empresa = empresaRepository.findById(empresaId)
            .orElseThrow(() -> new com.hotclick.exception.EmpresaRequeridaException());
        // Todo el lote se rechaza (sin crear nada) si alguna fila apunta a una bodega que no es del negocio.
        // Misma respuesta que una bodega inexistente: no revela si existe ni de quién es.
        dtos.stream().filter(java.util.Objects::nonNull).map(ProductoRequestDTO::getBodegaId)
            .filter(java.util.Objects::nonNull).distinct()
            .forEach(id -> bodegaTenantGuard.exigirDeLaEmpresa(id, empresaId));

        int n = dtos.size();
        String[] estado = new String[n];
        String[] detalle = new String[n];
        Long[] productoIds = new Long[n];

        // 1) Validación por fila (no aborta el lote) y claves normalizadas.
        String[] barcodes = new String[n];
        String[] skus = new String[n];
        for (int i = 0; i < n; i++) {
            ProductoRequestDTO dto = dtos.get(i);
            if (dto == null) {
                estado[i] = FILA_ERROR;
                detalle[i] = "Fila vacía";
                continue;
            }
            String violaciones = validator.validate(dto).stream()
                .map(v -> v.getMessage()).sorted().distinct().collect(java.util.stream.Collectors.joining("; "));
            if (!violaciones.isEmpty()) {
                estado[i] = FILA_ERROR;
                detalle[i] = violaciones;
                continue;
            }
            barcodes[i] = BarcodeNormalizer.paraGuardar(dto.getBarcode());
            String sku = dto.getSku() == null ? null : dto.getSku().trim();
            skus[i] = (sku == null || sku.isEmpty()) ? null : sku;
        }

        // 2) Dedupe contra el catálogo del negocio (consultas por lote, siempre filtradas por empresa).
        Map<String, Long> barcodeExistente = new HashMap<>();
        Map<String, Long> skuExistente = new HashMap<>();
        Set<String> bcs = new HashSet<>();
        Set<String> sks = new HashSet<>();
        for (int i = 0; i < n; i++) {
            if (estado[i] != null) continue;
            if (barcodes[i] != null) bcs.add(barcodes[i]);
            if (skus[i] != null) sks.add(skus[i]);
        }
        if (!bcs.isEmpty()) {
            productoRepository.findClavesPorBarcodes(empresaId, bcs)
                .forEach(c -> barcodeExistente.putIfAbsent(c.getBarcode(), c.getId()));
        }
        if (!sks.isEmpty()) {
            productoRepository.findClavesPorSkus(empresaId, sks)
                .forEach(c -> skuExistente.putIfAbsent(c.getSku(), c.getId()));
        }
        Set<String> vistosBarcode = new HashSet<>();
        Set<String> vistosSku = new HashSet<>();
        int nuevos = 0;
        for (int i = 0; i < n; i++) {
            if (estado[i] != null) continue;
            Long existente = barcodes[i] != null ? barcodeExistente.get(barcodes[i]) : null;
            if (existente == null && skus[i] != null) existente = skuExistente.get(skus[i]);
            if (existente != null) {
                estado[i] = FILA_DUPLICADO;
                productoIds[i] = existente;
                detalle[i] = "Ya existe en tu catálogo (producto " + existente + "); no se modificó";
                continue;
            }
            boolean repetidoEnLote = (barcodes[i] != null && !vistosBarcode.add(barcodes[i]))
                | (skus[i] != null && !vistosSku.add(skus[i]));
            if (repetidoEnLote) {
                estado[i] = FILA_DUPLICADO;
                detalle[i] = "Repetido dentro del mismo archivo (código de barras o SKU); se omitió";
                continue;
            }
            nuevos++;
        }
        // Solo cuentan para el límite del plan las filas que realmente se van a crear.
        if (nuevos > 0) {
            tenantService.verificarLimiteProductosBulk(empresaId, nuevos);
        }

        // 3) Alta fila por fila: una transacción por fila, un fallo no detiene las demás.
        int avisos = 0;
        for (int i = 0; i < n; i++) {
            if (estado[i] != null) continue;
            try {
                // Mismo pipeline que el alta individual (A-1): campos solo-admin, moderación,
                // reglas de publicación del negocio y auditoría de admin.
                Producto producto = productoAltaService.crearYPublicar(dtos.get(i), adminCorreo, empresa).producto();
                estado[i] = FILA_CREADO;
                productoIds[i] = producto.getId();
                // El producto ya está confirmado: un fallo de auditoría no es un error de la fila (un reintento duplicaría).
                try {
                    auditoriaAdminRegistroService.registrarSiAdmin("PRODUCTO_CREADO", "PRODUCTO",
                        producto.getId(), empresa.getId(), "Producto creado: " + producto.getNombreProducto());
                } catch (Exception posterior) {
                    avisos++;
                }
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                if (esClaveDuplicada(e)) {
                    // Carrera con otra importación: la clave única por negocio ya la ocupó alguien más.
                    estado[i] = FILA_DUPLICADO;
                    detalle[i] = "Ya existe un producto con ese SKU o código de barras; se omitió";
                } else {
                    estado[i] = FILA_ERROR;
                    detalle[i] = "No se pudo guardar la fila por un conflicto de datos; revisá los valores";
                }
            } catch (Exception e) {
                estado[i] = FILA_ERROR;
                detalle[i] = ProductoRequestSanitizer.mensajePublico(e);
            }
        }

        // 4) Resultado por fila.
        int ok = 0, errors = 0, omitidos = 0;
        List<Map<String, Object>> filas = new ArrayList<>(n);
        StringBuilder errMsg = new StringBuilder();
        for (int i = 0; i < n; i++) {
            switch (estado[i]) {
                case FILA_CREADO -> ok++;
                case FILA_DUPLICADO -> omitidos++;
                default -> {
                    errors++;
                    if (errors <= 5) {
                        errMsg.append("Fila ").append(i + 1).append(": ").append(detalle[i]).append(". ");
                    }
                }
            }
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("fila", i + 1);
            fila.put("estado", estado[i]);
            if (productoIds[i] != null) fila.put("productoId", productoIds[i]);
            if (detalle[i] != null) fila.put("mensaje", detalle[i]);
            filas.add(fila);
        }
        String mensaje = "Importados: " + ok + " productos"
            + (omitidos > 0 ? ", omitidos por duplicado: " + omitidos : "")
            + (errors > 0 ? ", errores: " + errors + ". " + errMsg : "")
            + (avisos > 0 ? " (" + avisos + " creados con la auditoría fallida: no los reimportes)" : "");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ok", ok);
        data.put("errors", errors);
        data.put("omitidos", omitidos);
        data.put("total", n);
        data.put("filas", filas);
        return new BulkImportResult(mensaje, data);
    }

    /** SQLState 23505 (única violada) y solo de los índices de SKU o código de barras por negocio. */
    static boolean esClaveDuplicada(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            String estado = null;
            String restriccion = null;
            if (t instanceof org.hibernate.exception.ConstraintViolationException cve) {
                estado = cve.getSQLState();
                restriccion = cve.getConstraintName();
            } else if (t instanceof java.sql.SQLException se) {
                estado = se.getSQLState();
            }
            if ("23505".equals(estado)) {
                String texto = ((restriccion != null ? restriccion : "") + " " + t.getMessage())
                    .toLowerCase(java.util.Locale.ROOT);
                if (texto.contains("idx_producto_sku_empresa") || texto.contains("idx_producto_empresa_barcode")) {
                    return true;
                }
            }
        }
        return false;
    }

    public record BulkImportResult(String mensaje, Map<String, Object> data) {
    }
}
