package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.EquipoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/empresa/equipo")
public class EquipoController {

    private static final Set<String> ROLES_PERMITIDOS = Set.of("EDITOR", "LECTOR", "ADMIN", "CAJERO");
    /** Misma respuesta exista o no la cuenta, ya sea miembro o no: evita enumerar correos. */
    static final String MSG_INVITACION_ENVIADA = "Invitación enviada";
    private static final String CAJERO = "CAJERO";
    /** Largos de las columnas de la invitación. */
    private static final int MAX_NOMBRE = 150;
    private static final int MAX_CORREO = 150;
    private static final int MAX_TELEFONO = 20;
    /** Un solo @, sin espacios y con punto en el dominio; que la dirección exista lo prueba el propio enlace. */
    private static final Pattern FORMATO_CORREO = Pattern.compile("[^\\s@]++@[^\\s@.]++(?:\\.[^\\s@.]++)++");
    private static final String MSG_ROL_INVALIDO = "Rol inválido. Valores aceptados: EDITOR, LECTOR, ADMIN, CAJERO";

    @Autowired private CompanyScope companyScope;
    @Autowired private EquipoService equipoService;
    @Autowired private com.hotclick.security.PropietarioGuard propietarioGuard;

    /** El Dueño y soporte con escritura reciben el equipo completo; los demás (y soporte en solo lectura), nombre y rol. */
    @GetMapping
    public ResponseEntity<ResponseDTO> listar() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Solo disponible para empresas"));
        }
        boolean gestiona = propietarioGuard.puedeEditarNegocio(empresaId);
        return ResponseEntity.ok(ResponseDTO.success("Equipo",
            gestiona ? equipoService.listar(empresaId) : equipoService.listarParaCompaneros(empresaId)));
    }

    /** R-019: invitaciones pendientes del negocio; solo el propietario (igual que invitar), con la empresa de la sesión. */
    @GetMapping("/invitaciones")
    public ResponseEntity<ResponseDTO> invitacionesPendientes() {
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede ver las invitaciones");
        if (denegado != null) return denegado;
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Solo disponible para empresas"));
        }
        return ResponseEntity.ok(ResponseDTO.success("Invitaciones pendientes", equipoService.listarInvitacionesPendientes(empresaId)));
    }

    /** Reenvía una invitación pendiente: enlace nuevo de 7 días; el anterior deja de servir. Solo el propietario. */
    @PostMapping("/invitaciones/{id}/reenviar")
    public ResponseEntity<ResponseDTO> reenviarInvitacion(@PathVariable Long id) {
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede reenviar invitaciones");
        if (denegado != null) return denegado;
        equipoService.reenviarInvitacion(id, companyScope.getCurrentEmpresaIdOrOwn(), companyScope.getCurrentUserId());
        return ResponseEntity.ok(ResponseDTO.success(MSG_INVITACION_ENVIADA, null));
    }

    /** Revoca una invitación pendiente: su enlace deja de servir y libera el cupo. Solo el propietario. */
    @DeleteMapping("/invitaciones/{id}")
    public ResponseEntity<ResponseDTO> revocarInvitacion(@PathVariable Long id) {
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede cancelar invitaciones");
        if (denegado != null) return denegado;
        equipoService.revocarInvitacion(id, companyScope.getCurrentEmpresaIdOrOwn());
        return ResponseEntity.ok(ResponseDTO.success("Invitación cancelada", null));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> invitar(@RequestBody Map<String, String> body) {
        if (CAJERO.equals(body.get("rolEnEmpresa"))) return invitarCajero(body);
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede agregar miembros");
        if (denegado != null) return denegado;
        // Empresa destino: UNA sola vez (la del token activo, multi-negocio). El service la bloquea, cuenta el cupo
        // y da de alta al miembro sobre esa misma empresa; antes el alta usaba usuario.empresa (otro negocio).
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null || !propietarioGuard.puedeGestionarEmpresa(empresaId)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Sin empresa asociada", java.util.Map.of("codigo", com.hotclick.exception.EmpresaRequeridaException.CODIGO)));
        }
        ResponseEntity<ResponseDTO> invalido = validarInvitacion(body);
        if (invalido != null) return invalido;
        String rolEnEmpresa = body.getOrDefault("rolEnEmpresa", "EDITOR");
        equipoService.invitar(
            empresaId,
            body.get("nombre"),
            body.get("correo").trim().toLowerCase(java.util.Locale.ROOT),
            normalizarTelefono(body.get("telefono")),
            rolEnEmpresa, companyScope.getCurrentUserId());
        return ResponseEntity.ok(ResponseDTO.success(MSG_INVITACION_ENVIADA, null));
    }

    @PutMapping("/{id}/rol")
    public ResponseEntity<ResponseDTO> cambiarRol(@PathVariable Long id, @RequestBody Map<String, String> body) {
        if (CAJERO.equals(body.get("rolEnEmpresa"))) return asignarCajero(id);
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede cambiar roles");
        if (denegado != null) return denegado;
        Long empresaId = companyScope.getCurrentEmpresaId();
        if (empresaId == null) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Sin empresa asociada", java.util.Map.of("codigo", com.hotclick.exception.EmpresaRequeridaException.CODIGO)));
        }
        String nuevoRol = body.get("rolEnEmpresa");
        if (nuevoRol == null || !ROLES_PERMITIDOS.contains(nuevoRol)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_ROL_INVALIDO));
        }
        return ResponseEntity.ok(ResponseDTO.success("Rol actualizado a " + nuevoRol,
            equipoService.cambiarRol(id, empresaId, nuevoRol)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        ResponseEntity<ResponseDTO> denegado = denegarSiNoEmprendedor("Solo el emprendedor puede eliminar miembros");
        if (denegado != null) return denegado;
        Long empresaId = companyScope.getCurrentEmpresaId();
        if (empresaId == null) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Sin empresa asociada", java.util.Map.of("codigo", com.hotclick.exception.EmpresaRequeridaException.CODIGO)));
        }
        equipoService.eliminar(id, empresaId, companyScope.getCurrentUserId());
        return ResponseEntity.ok(ResponseDTO.success("Miembro eliminado del equipo", null));
    }

    /** CAJERO: lo invita el PROPIETARIO o el ADMIN de equipo, siempre sobre la empresa del token. */
    private ResponseEntity<ResponseDTO> invitarCajero(Map<String, String> body) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (!companyScope.isEmprendedor() || empresaId == null || !propietarioGuard.puedeAsignarCajero(empresaId, null)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Solo el propietario o un admin del equipo puede agregar cajeros"));
        }
        ResponseEntity<ResponseDTO> invalido = validarInvitacion(body);
        if (invalido != null) return invalido;
        equipoService.invitar(empresaId, body.get("nombre"),
            body.get("correo").trim().toLowerCase(java.util.Locale.ROOT),
            normalizarTelefono(body.get("telefono")), CAJERO, companyScope.getCurrentUserId());
        return ResponseEntity.ok(ResponseDTO.success(MSG_INVITACION_ENVIADA, null));
    }

    /** Pasar a CAJERO a un miembro existente: solo el PROPIETARIO y nunca sobre sí mismo (ni al propietario/ADMIN). */
    private ResponseEntity<ResponseDTO> asignarCajero(Long id) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (!companyScope.isEmprendedor() || empresaId == null || !propietarioGuard.puedeAsignarCajero(empresaId, id)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Solo el propietario puede pasar a cajero a un miembro existente"));
        }
        if (equipoService.esAdminOPropietario(id, empresaId) && !propietarioGuard.puedeEditarNegocio(empresaId)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Un admin del equipo no puede cambiar el rol de otro admin"));
        }
        return ResponseEntity.ok(ResponseDTO.success("Rol actualizado a " + CAJERO,
            equipoService.cambiarRol(id, empresaId, CAJERO)));
    }

    /** Igual que la columna usuario.telefono: null o blanco ⇒ "00000000"; nunca se pasa vacío al service. */
    private static String normalizarTelefono(String telefono) {
        return (telefono == null || telefono.isBlank()) ? "00000000" : telefono.trim();
    }

    private ResponseEntity<ResponseDTO> denegarSiNoEmprendedor(String mensaje) {
        // QA3-012: los miembros de equipo (EDITOR, LECTOR, ADMIN) también llevan rol Spring
        // EMPRENDEDOR; hace falta ser PROPIETARIO de la empresa o soporte con escritura.
        // Invitar exige además puedeGestionarEmpresa: soporte invita solo por EquipoSoporteController (código 2FA).
        if (!companyScope.isEmprendedor()
                || !propietarioGuard.puedeEditarNegocio(companyScope.getCurrentEmpresaIdOrOwn())) {
            return ResponseEntity.status(403).body(ResponseDTO.error(mensaje));
        }
        return null;
    }

    private ResponseEntity<ResponseDTO> validarInvitacion(Map<String, String> body) {
        if (body.get("nombre") == null || body.get("nombre").isBlank()) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El nombre es requerido"));
        }
        if (body.get("correo") == null || body.get("correo").isBlank()) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El correo es requerido"));
        }
        String correo = body.get("correo").trim();
        if (correo.length() > MAX_CORREO || !FORMATO_CORREO.matcher(correo).matches()) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El correo no es válido"));
        }
        if (body.get("nombre").trim().length() > MAX_NOMBRE) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El nombre no puede superar 150 caracteres"));
        }
        if (body.get("telefono") != null && body.get("telefono").trim().length() > MAX_TELEFONO) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El teléfono no puede superar 20 caracteres"));
        }
        // La contraseña ya no es parte de la API: si llega "password" se ignora (nunca se usa).
        String rolEnEmpresa = body.getOrDefault("rolEnEmpresa", "EDITOR");
        if (!ROLES_PERMITIDOS.contains(rolEnEmpresa)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_ROL_INVALIDO));
        }
        return null;
    }
}
