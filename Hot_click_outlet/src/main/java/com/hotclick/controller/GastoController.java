package com.hotclick.controller;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.dto.GastoDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Gasto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.GastoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/gastos")
public class GastoController {

    @Autowired private GastoRepository   gastoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private CompanyScope      companyScope;
    @Autowired private JwtUtil           jwtUtil;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> listar(@RequestParam(required = false) String desde,
                                    @RequestParam(required = false) String hasta) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null)
            return ResponseEntity.badRequest().body(ResponseDTO.error("Empresa requerida"));
        LocalDate d = desde != null && !desde.isBlank() ? LocalDate.parse(desde) : null;
        LocalDate h = hasta != null && !hasta.isBlank() ? LocalDate.parse(hasta) : null;
        return ResponseEntity.ok(ResponseDTO.success("OK",
            GastoDTO.desdeLista(gastoRepository.findByEmpresaIdAndPeriodo(empresaId, d, h))));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> crear(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        // Sin negocio no se registran gastos (quedarían huérfanos): 403 EMPRESA_REQUERIDA, fuera del try para que no pase a 500.
        Long empresaId = companyScope.requireEmpresaId();
        try {
            String concepto = (String) body.get("concepto");
            if (concepto == null || concepto.isBlank())
                return ResponseEntity.badRequest().body(ResponseDTO.error("El concepto es requerido"));

            Gasto g = new Gasto();
            g.setConcepto(concepto.trim());
            g.setMonto(Integer.parseInt(body.getOrDefault("monto", "0").toString()));
            g.setCategoria((String) body.get("categoria"));
            g.setNotas((String) body.get("notas"));
            g.setComprobanteUrl((String) body.get("comprobanteUrl"));
            if (body.containsKey("fecha") && body.get("fecha") != null)
                g.setFecha(LocalDate.parse(body.get("fecha").toString()));

            empresaRepository.findById(empresaId).ifPresent(g::setEmpresa);
            String correo = jwtUtil.extractUsername(request.getHeader("Authorization").substring(7));
            usuarioRepository.findByCorreo(correo).ifPresent(g::setUsuario);

            return ResponseEntity.ok(ResponseDTO.success("Gasto registrado", GastoDTO.desde(gastoRepository.save(g))));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al registrar gasto"));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> actualizar(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        try {
            Gasto g = gastoRepository.findConUsuarioById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Gasto no encontrado"));
            ResponseEntity<?> denegado = denegarSiNoEsDelNegocio(g);
            if (denegado != null) return denegado;
            if (body.containsKey("concepto"))      g.setConcepto(body.get("concepto").toString().trim());
            if (body.containsKey("monto"))         g.setMonto(Integer.parseInt(body.get("monto").toString()));
            if (body.containsKey("categoria"))     g.setCategoria((String) body.get("categoria"));
            if (body.containsKey("notas"))         g.setNotas((String) body.get("notas"));
            if (body.containsKey("comprobanteUrl"))g.setComprobanteUrl((String) body.get("comprobanteUrl"));
            if (body.containsKey("fecha") && body.get("fecha") != null)
                g.setFecha(LocalDate.parse(body.get("fecha").toString()));
            gastoRepository.save(g);
            // Se responde con `g` (ya trae el usuario cargado): lo que devuelve save() es el merge, con un proxy LAZY sin inicializar.
            return ResponseEntity.ok(ResponseDTO.success("Gasto actualizado", GastoDTO.desde(g)));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> eliminar(@PathVariable Long id) {
        try {
            Gasto g = gastoRepository.findById(id).orElse(null);
            if (g == null)
                return ResponseEntity.badRequest().body(ResponseDTO.error("Gasto no encontrado"));
            ResponseEntity<?> denegado = denegarSiNoEsDelNegocio(g);
            if (denegado != null) return denegado;
            gastoRepository.deleteById(id);
            return ResponseEntity.ok(ResponseDTO.success("Gasto eliminado", null));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(ResponseDTO.error("Error al eliminar"));
        }
    }

    /**
     * El gasto debe ser del negocio de la sesión. Una cuenta sin negocio no pasa (antes la comprobación se saltaba
     * si no tenía empresa); un gasto sin negocio solo lo toca ADMIN; en soporte, solo el negocio visitado.
     * Devuelve null si se permite.
     */
    private ResponseEntity<?> denegarSiNoEsDelNegocio(Gasto g) {
        try {
            companyScope.assertCanAccessNullable(g.getEmpresa() != null ? g.getEmpresa().getId() : null);
            return null;
        } catch (TenantAccessDeniedException e) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Gasto no pertenece a esta empresa"));
        }
    }
}
