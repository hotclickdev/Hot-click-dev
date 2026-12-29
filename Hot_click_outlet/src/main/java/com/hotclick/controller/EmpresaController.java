package com.hotclick.controller;

import com.hotclick.dto.AsignarPropietarioRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.EmpresaAdminService;
import com.hotclick.service.ImpersonacionService;
import com.hotclick.service.UbicacionDespachoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/empresas")
public class EmpresaController {

    private static final String MOTIVO = "motivo";

    @Autowired private CompanyScope companyScope;
    @Autowired private com.hotclick.service.consola.PropietarioNegocioService propietarioNegocioService;
    @Autowired private EmpresaAdminService empresaAdminService;
    @Autowired private com.hotclick.service.negocio.EmpresaDestacadoService empresaDestacadoService;
    @Autowired private ImpersonacionService impersonacionService;
    @Autowired private UbicacionDespachoService ubicacionDespachoService;

    @GetMapping
    public ResponseDTO listar(@RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "100") int size) {
        return ResponseDTO.success("Empresas", empresaAdminService.listar(page, size));
    }

    @GetMapping("/sin-ubicacion")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseDTO sinUbicacion() {
        return ResponseDTO.success("Negocios sin ubicación de despacho",
            ubicacionDespachoService.activosSinUbicacion());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> detalle(@PathVariable Long id) {
        companyScope.assertCanAccess(id);
        return ResponseEntity.ok(ResponseDTO.success("Empresa", empresaAdminService.detalle(id)));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ResponseDTO> cambiarEstado(@PathVariable Long id,
                                                     @RequestBody Map<String, String> body) {
        companyScope.assertCanAccess(id);
        empresaAdminService.cambiarEstado(id, body.get("estadoEmpresa"), body.get("motivo"));
        return ResponseEntity.ok(ResponseDTO.success("Estado actualizado", null));
    }

    @PutMapping("/{id}/plan")
    public ResponseEntity<ResponseDTO> cambiarPlan(@PathVariable Long id,
                                                   @RequestBody Map<String, String> body) {
        companyScope.assertCanAccess(id);
        String nombrePlan = empresaAdminService.cambiarPlan(id, body.get("plan"));
        return ResponseEntity.ok(ResponseDTO.success("Plan actualizado a " + nombrePlan, null));
    }

    @PutMapping("/{id}/visibilidad")
    public ResponseEntity<ResponseDTO> cambiarVisibilidad(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> body) {
        companyScope.assertCanAccess(id);
        boolean visible = empresaAdminService.cambiarVisibilidad(id, body.get("visibilidadPublica"));
        String msg = visible ? "Negocio visible al público" : "Negocio oculto al público";
        return ResponseEntity.ok(ResponseDTO.success(msg, Map.of("visibilidadPublica", visible)));
    }

    /** Carrusel del inicio: destacar o quitar un negocio (solo superadmin; solo negocios activos y visibles). */
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/destacado")
    public ResponseEntity<ResponseDTO> cambiarDestacado(@PathVariable Long id,
                                                        @RequestBody Map<String, Object> body) {
        companyScope.assertCanAccess(id);
        Map<String, Object> r = empresaDestacadoService.cambiar(id, body.get("destacado"), body.get("orden"));
        String msg = Boolean.TRUE.equals(r.get("destacado")) ? "Negocio destacado en el inicio" : "Negocio quitado del inicio";
        return ResponseEntity.ok(ResponseDTO.success(msg, r));
    }

    @PutMapping("/{id}/cobros-pausados")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> cambiarCobrosPausados(@PathVariable Long id,
                                                             @RequestBody Map<String, Object> body) {
        boolean pausados = empresaAdminService.cambiarCobrosPausados(id, body.get("cobrosPausados"));
        String msg = pausados ? "Cobros en línea pausados" : "Cobros en línea reanudados";
        return ResponseEntity.ok(ResponseDTO.success(msg, Map.of("cobrosPausados", pausados)));
    }

    @PutMapping("/{id}/tienda-pausada")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> cambiarTiendaPausada(@PathVariable Long id,
                                                            @RequestBody Map<String, Object> body) {
        boolean pausada = empresaAdminService.cambiarTiendaPausada(id, body.get("tiendaPausada"));
        return ResponseEntity.ok(ResponseDTO.success(pausada ? "Tienda pausada" : "Tienda reanudada",
            Map.of("tiendaPausada", pausada)));
    }

    @GetMapping("/{id}/productos")
    public ResponseEntity<ResponseDTO> productos(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        companyScope.assertCanAccess(id);
        return ResponseEntity.ok(ResponseDTO.success("Productos", empresaAdminService.productos(id, page, size)));
    }

    @GetMapping("/{id}/pedidos")
    public ResponseEntity<ResponseDTO> pedidos(@PathVariable Long id) {
        companyScope.assertCanAccess(id);
        return ResponseEntity.ok(ResponseDTO.success("Pedidos", empresaAdminService.pedidos(id)));
    }

    @GetMapping("/{id}/equipo")
    public ResponseEntity<ResponseDTO> equipo(@PathVariable Long id) {
        companyScope.assertCanAccess(id);
        return ResponseEntity.ok(ResponseDTO.success("Equipo", empresaAdminService.equipo(id)));
    }

    /**
     * Edición directa de equipo sin impersonar. Todo /api/admin/empresas/**
     * ya exige rol ADMIN (ver SecurityAuthorizationRules), así que
     * assertCanAccess acá solo repite el patrón del resto del controller,
     * pero siempre bypasea. Todos piden motivo y se auditan antes del cambio.
     */
    @PostMapping("/{id}/equipo")
    public ResponseEntity<ResponseDTO> invitarMiembro(@PathVariable Long id, @RequestBody Map<String, String> body) {
        companyScope.assertCanAccess(id);
        empresaAdminService.invitarMiembro(id, body.get("nombre"), body.get("correo"),
            body.get("telefono"), body.getOrDefault("rolEnEmpresa", "EDITOR"), body.get(MOTIVO));
        return ResponseEntity.ok(ResponseDTO.success("Invitación enviada por correo", null));
    }

    @PutMapping("/{id}/equipo/{miembroId}/rol")
    public ResponseEntity<ResponseDTO> cambiarRolMiembro(@PathVariable Long id, @PathVariable Long miembroId,
                                                          @RequestBody Map<String, String> body) {
        companyScope.assertCanAccess(id);
        Map<String, Object> resultado = empresaAdminService.cambiarRolMiembro(id, miembroId,
            body.get("rolEnEmpresa"), body.get(MOTIVO));
        return ResponseEntity.ok(ResponseDTO.success("Rol actualizado", resultado));
    }

    @DeleteMapping("/{id}/equipo/{miembroId}")
    public ResponseEntity<ResponseDTO> eliminarMiembro(@PathVariable Long id, @PathVariable Long miembroId,
                                                       @RequestBody(required = false) Map<String, String> body) {
        companyScope.assertCanAccess(id);
        empresaAdminService.eliminarMiembro(id, miembroId, companyScope.getCurrentUserId(),
            body == null ? null : body.get(MOTIVO));
        return ResponseEntity.ok(ResponseDTO.success("Miembro eliminado del equipo", null));
    }

    /** Indica quién es el dueño: un miembro queda en el acto; un correo de afuera recibe la invitación. Solo ADMIN. */
    @PutMapping("/{id}/propietario")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> asignarPropietario(@PathVariable Long id,
                                                          @RequestBody AsignarPropietarioRequest body) {
        companyScope.assertCanAccess(id);
        return ResponseEntity.ok(ResponseDTO.success("Dueño actualizado", propietarioNegocioService.asignar(id, body)));
    }

    /**
     * Soporte: ver el negocio como vendedor sin perder la identidad ADMIN.
     * Emite JWT de soporte (rol EMPRENDEDOR + empresaId). El "finalizar" vive en
     * ImpersonacionController bajo /api/impersonacion (no /api/admin/**), porque
     * el token de soporte no tiene ROLE_ADMIN. Con {@code motivo} en el cuerpo entra en modo escritura.
     */
    @PostMapping("/{id}/impersonar")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> impersonar(@PathVariable Long id,
                                                  @RequestBody(required = false) Map<String, String> body) {
        String motivo = body == null ? null : body.get("motivo");
        return ResponseEntity.ok(ResponseDTO.success("Sesión de impersonación iniciada",
            impersonacionService.iniciar(id, motivo)));
    }
}
