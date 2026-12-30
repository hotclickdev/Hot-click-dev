package com.hotclick.controller;

import com.hotclick.dto.ProductoExtraidoDto;
import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.CatalogoImportService;
import com.hotclick.model.Producto;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.TenantService;
import com.hotclick.service.producto.EmpresaDestinoAlta;
import com.hotclick.service.producto.ProductoAltaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/importar")
public class ImportController {

    private static final Logger log = LoggerFactory.getLogger(ImportController.class);
    /** Tope de filas de la vista previa; es el mismo máximo que ya tiene el CSV de plantilla. */
    private static final int MAX_IMPORT_VISTA_PREVIA = 2000;

    @Autowired private CatalogoImportService importService;
    @Autowired private ProductoAltaService   productoAltaService;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdminRegistroService;
    @Autowired private EmpresaDestinoAlta    empresaDestinoAlta;
    @Autowired private TenantService         tenantService;
    @Autowired private CompanyScope          companyScope;

    // ── Paso 1: Extraer productos ─────────────────────────────────────────────
    // Cada llamada a la IA gasta cupo del negocio de la sesión; sin negocio solo pasa el ADMIN de plataforma.

    @PostMapping("/url")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> extraerDeUrl(@RequestBody Map<String, String> body) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        try {
            String url = body.getOrDefault("url", "").trim();
            List<ProductoExtraidoDto> productos = importService.extraerDeUrl(url, empresaId)
                .stream().limit(MAX_IMPORT_VISTA_PREVIA).toList();
            return ResponseEntity.ok(ResponseDTO.success("Extraídos " + productos.size() + " productos", productos));
        } catch (PlanLimitException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (Exception e) {
            log.error("[import-url] Error: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                .body(ResponseDTO.error("No se pudo acceder a la URL. Verificá que sea pública y accesible."));
        }
    }

    @PostMapping("/pdf")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> extraerDePdf(@RequestParam("archivo") MultipartFile archivo) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        try {
            List<ProductoExtraidoDto> productos = importService.extraerDePdf(archivo, empresaId)
                .stream().limit(MAX_IMPORT_VISTA_PREVIA).toList();
            return ResponseEntity.ok(ResponseDTO.success("Extraídos " + productos.size() + " productos", productos));
        } catch (PlanLimitException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (Exception e) {
            log.error("[import-pdf] Error: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                .body(ResponseDTO.error("No se pudo procesar el PDF. Asegurate de que no esté protegido con contraseña."));
        }
    }

    @PostMapping("/csv")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> extraerDeCsv(@RequestParam("archivo") MultipartFile archivo) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        try {
            List<ProductoExtraidoDto> productos = importService.extraerDeCsv(archivo, empresaId)
                .stream().limit(MAX_IMPORT_VISTA_PREVIA).toList();
            return ResponseEntity.ok(ResponseDTO.success("Extraídos " + productos.size() + " productos", productos));
        } catch (PlanLimitException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (Exception e) {
            log.error("[import-csv] Error: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError()
                .body(ResponseDTO.error("No se pudo procesar el CSV."));
        }
    }

    // ── Paso 2: Confirmar importación ─────────────────────────────────────────

    @PostMapping("/confirmar")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> confirmarImportacion(
            @RequestParam(required = false) Long empresaId,
            @RequestBody List<ProductoExtraidoDto> productos) {
        try {
            if (productos == null || productos.isEmpty()) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("No hay productos para importar."));
            }
            if (productos.size() > 100) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Máximo 100 productos por importación."));
            }

            Empresa empresa = empresaDestinoAlta.resolver(empresaId);
            tenantService.verificarLimiteProductosBulk(empresa.getId(), productos.size());

            String adminCorreo = currentUserName();
            int ok = 0;
            List<String> errores = new ArrayList<>();
            // Cola acotada por el tope de 100 productos de arriba (no es una lista de endpoint sin límite).
            Queue<String> advertencias = new ArrayDeque<>();

            for (ProductoExtraidoDto ext : productos) {
                try {
                    if (ext.getNombreProducto() == null || ext.getNombreProducto().isBlank()) continue;
                    if (ext.getCategoriaId() == null) {
                        errores.add(ext.getNombreProducto() + ": falta categoría");
                        continue;
                    }

                    ProductoRequestDTO dto = new ProductoRequestDTO();
                    dto.setNombreProducto(ext.getNombreProducto());
                    dto.setDescripcionCorta(ext.getDescripcionCorta());
                    dto.setPrecioVenta(ext.getPrecioVenta() != null && ext.getPrecioVenta() > 0 ? ext.getPrecioVenta() : 1);
                    dto.setPrecioCompra(ext.getPrecioCompra() != null ? ext.getPrecioCompra() : 0);
                    dto.setStockActual(ext.getStockActual() != null ? ext.getStockActual() : 0);
                    dto.setStockMinimo(0);
                    dto.setCategoriaId(ext.getCategoriaId());
                    dto.setBodegaId(ext.getBodegaId());
                    dto.setMarcaId(ext.getMarcaId());
                    dto.setMarcaTexto(ext.getMarcaTexto());
                    // Reubica la imagen en nuestro S3 en vez de enlazar al CDN del sitio de origen —
                    // evita que quede bloqueada por CSP y que dependa de que ese sitio siga vivo.
                    dto.setImagenPrincipalUrl(importService.reubicarImagenEnS3(ext.getImagenPrincipalUrl()));
                    dto.setVisibleCatalogo(true);
                    dto.setCondicion("NUEVO");
                    dto.setGrupoVarianteId(ext.getGrupoVarianteId());
                    dto.setColorVariante(ext.getColorVariante());

                    // Mismo pipeline que el alta individual y el bulk: campos solo-admin, moderación de texto y
                    // reglas de publicación (un negocio sin aprobar no publica); la bodega se valida contra la empresa.
                    // Alta + reglas de publicación en una sola transacción: si algo falla, no queda producto.
                    Producto creado = productoAltaService.crearYPublicar(dto, adminCorreo, empresa).producto();
                    // Desde acá el producto ya está confirmado en la BD: un fallo de la auditoría NO es un error
                    // de la fila (si no, el cliente reintenta y duplica el producto).
                    ok++;
                    try {
                        auditoriaAdminRegistroService.registrarSiAdmin("PRODUCTO_CREADO", "PRODUCTO",
                            creado.getId(), empresa.getId(), "Producto creado: " + creado.getNombreProducto());
                    } catch (Exception posterior) {
                        log.error("[import-confirmar] producto {} creado pero falló la auditoría: {}",
                            creado.getId(), posterior.getMessage(), posterior);
                        advertencias.add(ext.getNombreProducto() + ": creado, pero falló el registro de auditoría; no lo vuelvas a importar");
                    }
                } catch (Exception e) {
                    log.warn("[import-confirmar] producto '{}' falló: {}", ext.getNombreProducto(), e.getMessage());
                    errores.add(ext.getNombreProducto() + ": "
                        + com.hotclick.service.producto.ProductoRequestSanitizer.mensajePublico(e));
                }
            }

            String mensaje = ok + " producto(s) importado(s) correctamente.";
            if (!errores.isEmpty()) mensaje += " " + errores.size() + " con errores.";
            if (!advertencias.isEmpty()) mensaje += " " + advertencias.size() + " con advertencias.";

            return ResponseEntity.ok(ResponseDTO.success(mensaje,
                Map.of("ok", ok, "errores", errores, "advertencias", advertencias)));

        } catch (com.hotclick.exception.PlanLimitException e) {
            return ResponseEntity.status(402).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (TenantAccessDeniedException e) {
            return ResponseEntity.status(403).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (IllegalArgumentException | RecursoNoEncontradoException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        } catch (Exception e) {
            log.error("[import-confirmar] Error: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al importar: " + com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    private static String currentUserName() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return "sistema";
        Object principal = auth.getPrincipal();
        if (principal instanceof UserDetails ud) return ud.getUsername();
        return principal != null ? principal.toString() : "sistema";
    }
}
