package com.hotclick.controller;

import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.dto.GastoDTO;
import com.hotclick.dto.GastoRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Gasto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.GastoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.JwtUtil;
import com.hotclick.security.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Optional;

@RestController
@RequestMapping("/api/gastos")
public class GastoController {

    private static final Logger log = LoggerFactory.getLogger(GastoController.class);

    /** Mismo texto para un gasto que no existe y para uno de otro negocio: nada distingue un caso del otro. */
    static final String GASTO_NO_ENCONTRADO = "Gasto no encontrado";

    @Autowired private GastoRepository   gastoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private CompanyScope      companyScope;
    @Autowired private JwtUtil           jwtUtil;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> listar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null)
            return ResponseEntity.badRequest().body(ResponseDTO.error("Empresa requerida"));
        return ResponseEntity.ok(ResponseDTO.success("OK",
            GastoDTO.desdeLista(gastoRepository.findByEmpresaIdAndPeriodo(empresaId, desde, hasta))));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> crear(@Valid @RequestBody GastoRequest req, HttpServletRequest request) {
        // Sin negocio no se registran gastos (quedarían huérfanos): 403 EMPRESA_REQUERIDA.
        Long empresaId = companyScope.requireEmpresaId();
        if (req.concepto() == null || req.concepto().isBlank())
            return ResponseEntity.badRequest().body(ResponseDTO.error("El concepto es requerido"));
        if (req.monto() == null)
            return ResponseEntity.badRequest().body(ResponseDTO.error("El monto es requerido"));

        Gasto g = new Gasto();
        g.setConcepto(req.concepto().trim());
        g.setMonto(req.monto());
        g.setCategoria(textoOpcional(req.categoria()));
        g.setNotas(textoOpcional(req.notas()));
        g.setComprobanteUrl(textoOpcional(req.comprobanteUrl()));
        if (req.fecha() != null) g.setFecha(req.fecha());

        g.setEmpresa(empresaRepository.findById(empresaId).orElseThrow(EmpresaRequeridaException::new));
        String correo = jwtUtil.extractUsername(request.getHeader("Authorization").substring(7));
        usuarioRepository.findByCorreo(correo).ifPresent(g::setUsuario);

        return ResponseEntity.ok(ResponseDTO.success("Gasto registrado", GastoDTO.desde(gastoRepository.save(g))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> actualizar(@PathVariable Long id, @Valid @RequestBody GastoRequest req) {
        Gasto g = delNegocio(gastoRepository.findConUsuarioById(id));
        if (req.concepto() != null) {
            if (req.concepto().isBlank())
                return ResponseEntity.badRequest().body(ResponseDTO.error("El concepto es requerido"));
            g.setConcepto(req.concepto().trim());
        }
        if (req.monto() != null)          g.setMonto(req.monto());
        if (req.categoria() != null)      g.setCategoria(textoOpcional(req.categoria()));
        if (req.notas() != null)          g.setNotas(textoOpcional(req.notas()));
        if (req.comprobanteUrl() != null) g.setComprobanteUrl(textoOpcional(req.comprobanteUrl()));
        if (req.fecha() != null)          g.setFecha(req.fecha());
        gastoRepository.save(g);
        // Se responde con `g` (ya trae el usuario cargado): lo que devuelve save() es el merge, con un proxy LAZY sin inicializar.
        return ResponseEntity.ok(ResponseDTO.success("Gasto actualizado", GastoDTO.desde(g)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> eliminar(@PathVariable Long id) {
        Gasto g = delNegocio(gastoRepository.findById(id));
        gastoRepository.deleteById(g.getId());
        return ResponseEntity.ok(ResponseDTO.success("Gasto eliminado", null));
    }

    /**
     * El gasto debe ser del negocio de la sesión. Una cuenta sin negocio no pasa; un gasto sin negocio solo lo
     * toca ADMIN; en soporte, solo el negocio visitado. Si no existe o es de otro negocio se responde igual (404,
     * mismo texto), para que nadie pueda averiguar qué ids existen en otros negocios.
     */
    private Gasto delNegocio(Optional<Gasto> encontrado) {
        Gasto g = encontrado.orElseThrow(() -> new RecursoNoEncontradoException(GASTO_NO_ENCONTRADO));
        Long duenoId = g.getEmpresa() != null ? g.getEmpresa().getId() : null;
        try {
            companyScope.assertCanAccessNullable(duenoId);
        } catch (TenantAccessDeniedException e) {
            log.warn("Gasto de otro negocio: acceso rechazado (gasto={}, negocioDueno={}, negocioSesion={})",
                g.getId(), duenoId, TenantContext.get());
            throw new RecursoNoEncontradoException(GASTO_NO_ENCONTRADO);
        }
        return g;
    }

    /** Texto recortado; vacío se guarda como null. strip() y no trim(): recorta lo mismo que {@code HttpsUrlValidator}. */
    private static String textoOpcional(String texto) {
        if (texto == null) return null;
        String limpio = texto.strip();
        return limpio.isEmpty() ? null : limpio;
    }
}
