package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaCiclo;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaService;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaVista;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Plataforma: obligaciones de factura por pedido, tablero de atascos, negocios suspendidos e interruptor general. Solo ADMIN. */
@RestController
@RequestMapping("/api/admin/factura-obligaciones")
@PreAuthorize("hasRole('ADMIN')")
public class AdminFacturaObligacionController {

    private final ObligacionFacturaVista vista;
    private final ObligacionFacturaService servicio;
    private final ObligacionFacturaCiclo ciclo;
    private final ConfiguracionFiscalService config;
    private final AuditoriaAdminRegistroService auditoria;

    public AdminFacturaObligacionController(ObligacionFacturaVista vista, ObligacionFacturaService servicio, ObligacionFacturaCiclo ciclo,
                                            ConfiguracionFiscalService config, AuditoriaAdminRegistroService auditoria) {
        this.vista = vista;
        this.servicio = servicio;
        this.ciclo = ciclo;
        this.config = config;
        this.auditoria = auditoria;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> listar(@RequestParam(required = false) String estado) {
        return ResponseEntity.ok(ResponseDTO.success("Obligaciones de factura", vista.delAdmin(estado)));
    }

    public record Interruptor(Boolean activo) {}

    @PutMapping("/interruptor")
    public ResponseEntity<ResponseDTO> interruptor(@RequestBody Interruptor body) {
        if (body == null || body.activo() == null) return ResponseEntity.badRequest().body(ResponseDTO.error("Falta el valor."));
        boolean v = config.actualizarFacturaRecargo(body.activo());
        auditoria.registrarSiAdmin("FACTURA_RECARGO_INTERRUPTOR", "CONFIG_FISCAL", 1L, null, v ? "encendido" : "apagado");
        return ResponseEntity.ok(ResponseDTO.success("Interruptor actualizado", Map.of("activo", v)));
    }

    public record Contacto(String nota) {}

    @PutMapping("/{id}/contactado")
    public ResponseEntity<ResponseDTO> contactado(@PathVariable Long id, @RequestBody(required = false) Contacto body) {
        ObligacionFacturaPedido o = servicio.marcarContactado(id, body == null ? null : body.nota());
        return ResponseEntity.ok(ResponseDTO.success("Marcado como contactado", Map.of("id", o.getId(), "contactado", o.isContactado())));
    }

    /** Corre el ciclo ahora (el job diario lo hace solo; esto es solo para comprobar sin esperar). */
    @PostMapping("/ejecutar-ciclo")
    public ResponseEntity<ResponseDTO> ejecutar() {
        return ResponseEntity.ok(ResponseDTO.success("Ciclo ejecutado", ciclo.ejecutar()));
    }
}
