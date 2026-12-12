package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.TurnoCaja;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.TurnoCajaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/pos/caja")
public class TurnoCajaController {

    @Autowired private TurnoCajaService turnoCajaService;
    @Autowired private JwtUtil          jwtUtil;

    // El POS está disponible para todos los planes (decisión de negocio jul
    // 2026) — no se gatea por feature "pos". El tope de cajas por plan
    // (maxCajas = turnos abiertos a la vez) lo aplica TurnoCajaService.abrirTurno.

    @PostMapping("/abrir")
    @PreAuthorize("hasAuthority('pos.caja.abrir') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> abrir(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        // Fuera del try: sin negocio en el token es 403 EMPRESA_REQUERIDA (manejador global), no un 400/500 genérico.
        Long empresaId  = extractEmpresaId(request);
        try {
            Long usuarioId  = extractUserId(request);
            Integer monto   = body.containsKey("montoInicial")
                ? Integer.valueOf(body.get("montoInicial").toString()) : 0;
            TurnoCaja turno = turnoCajaService.abrirTurno(usuarioId, empresaId, monto);
            return ResponseEntity.ok(ResponseDTO.success("Turno abierto correctamente", turno));
        } catch (PlanLimitException e) {
            throw e; // H-36: GlobalExceptionHandler responde 403 LIMIT_REACHED (antes caía en el 500 genérico)
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al abrir turno"));
        }
    }

    @PutMapping("/{id}/cerrar")
    @PreAuthorize("hasAuthority('pos.caja.cerrar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> cerrar(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        try {
            Integer montoDeclarado = body.containsKey("montoDeclarado")
                ? Integer.valueOf(body.get("montoDeclarado").toString()) : 0;
            String notas = (String) body.get("notas");
            TurnoCaja turno = turnoCajaService.cerrarTurno(id, montoDeclarado, notas);
            return ResponseEntity.ok(ResponseDTO.success("Turno cerrado correctamente", turno));
        } catch (TenantAccessDeniedException | SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(e.getMessage()));
        } catch (RecursoNoEncontradoException e) {
            // QA6-R4-02: turno inexistente → 404, no 500.
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseDTO.error("Turno no encontrado"));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al cerrar turno"));
        }
    }

    @GetMapping("/activo")
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> getActivo(HttpServletRequest request) {
        try {
            Long usuarioId = extractUserId(request);
            return turnoCajaService.getTurnoActivo(usuarioId)
                .map(t -> ResponseEntity.ok(ResponseDTO.success("OK", t)))
                .orElseGet(() -> ResponseEntity.ok(ResponseDTO.success("Sin turno activo", null)));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al consultar turno"));
        }
    }

    @GetMapping("/historial")
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> getHistorial(HttpServletRequest request) {
        Long empresaId = extractEmpresaId(request);
        try {
            return ResponseEntity.ok(ResponseDTO.success("OK",
                turnoCajaService.getHistorial(empresaId)));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al consultar historial"));
        }
    }

    private Long extractUserId(HttpServletRequest request) {
        return jwtUtil.extractUserId(request.getHeader("Authorization").substring(7));
    }

    private Long extractEmpresaId(HttpServletRequest request) {
        Long id = jwtUtil.extractEmpresaId(request.getHeader("Authorization").substring(7));
        if (id == null) throw new com.hotclick.exception.EmpresaRequeridaException();
        return id;
    }
}
