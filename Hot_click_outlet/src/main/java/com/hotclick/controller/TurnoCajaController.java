package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.exception.PosValidacionException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.service.pos.PosEntradas;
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
            // F2-03/F2-13: 0..tope; texto, negativo, decimal o desbordado es 400 con código, no 500.
            Integer monto   = PosEntradas.montoInicial(body.get("montoInicial"));
            TurnoCaja turno = turnoCajaService.abrirTurno(usuarioId, empresaId, monto);
            return ResponseEntity.ok(ResponseDTO.success("Turno abierto correctamente", turno));
        } catch (PlanLimitException e) {
            throw e; // H-36: GlobalExceptionHandler responde 403 LIMIT_REACHED (antes caía en el 500 genérico)
        } catch (PosValidacionException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage(), e.datos()));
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
            // F2-12: 0 es un conteo válido (turno sin efectivo); lo inválido es 400 con código.
            Integer montoDeclarado = PosEntradas.montoDeclarado(body.get("montoDeclarado"));
            String notas = PosEntradas.notas(body.get("notas"));
            TurnoCaja turno = turnoCajaService.cerrarTurno(id, montoDeclarado, notas);
            return ResponseEntity.ok(ResponseDTO.success("Turno cerrado correctamente", turno));
        } catch (PosValidacionException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage(), e.datos()));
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
        Long empresaId = extractEmpresaId(request);
        try {
            Long usuarioId = extractUserId(request);
            return turnoCajaService.getTurnoActivo(usuarioId, empresaId)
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

    /** D-738: aviso de cobros QR que no entraron en el cierre de su turno. Mismo permiso que el historial. */
    @GetMapping("/fuera-de-cierre")
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> getFueraDeCierre(HttpServletRequest request) {
        Long empresaId = extractEmpresaId(request);
        try {
            return ResponseEntity.ok(ResponseDTO.success("OK",
                turnoCajaService.getVentasFueraDeCierre(empresaId)));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al consultar cobros fuera de cierre"));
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
