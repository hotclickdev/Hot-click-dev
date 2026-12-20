package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaAvisos;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaCiclo;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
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
    private final ObligacionFacturaAvisos avisos;
    private final LockProvider lockProvider;

    public AdminFacturaObligacionController(ObligacionFacturaVista vista, ObligacionFacturaService servicio, ObligacionFacturaCiclo ciclo,
                                            ConfiguracionFiscalService config, AuditoriaAdminRegistroService auditoria,
                                            ObligacionFacturaAvisos avisos, LockProvider lockProvider) {
        this.avisos = avisos;
        this.lockProvider = lockProvider;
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
        if (body.activo() && !avisos.correoActivo()) {
            // La suspensión solo cuenta días desde un aviso efectivo al negocio: sin correo encendido no se puede encender.
            return ResponseEntity.status(409).body(ResponseDTO.error(
                "Primero encendé el correo de avisos al negocio (hotclick.correos.factura-obligacion-negocio.enabled): es el aviso que cuenta los 5 días antes de suspender."));
        }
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

    public record Motivo(String motivo) {}

    /** Anula una obligación a mano (reembolso o acuerdo posterior a la entrega). Motivo obligatorio, idempotente, auditado. */
    @PutMapping("/{id}/anular")
    public ResponseEntity<ResponseDTO> anular(@PathVariable Long id, @RequestBody(required = false) Motivo body) {
        try {
            ObligacionFacturaPedido o = servicio.anularAdmin(id, body == null ? null : body.motivo());
            return ResponseEntity.ok(ResponseDTO.success("Obligación anulada", Map.of("id", o.getId(), "estado", o.getEstado())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (ObligacionFacturaService.ConflictoObligacionException e) {
            return ResponseEntity.status(409).body(ResponseDTO.error(e.getMessage()));
        }
    }

    /** Levanta la suspensión de un negocio (sin tocar sus obligaciones). Motivo obligatorio, idempotente, auditado. */
    @PutMapping("/empresas/{empresaId}/levantar-suspension")
    public ResponseEntity<ResponseDTO> levantar(@PathVariable Long empresaId, @RequestBody(required = false) Motivo body) {
        try {
            boolean hecho = servicio.levantarSuspension(empresaId, body == null ? null : body.motivo());
            return ResponseEntity.ok(ResponseDTO.success(hecho ? "Suspensión levantada" : "El negocio ya estaba activo", Map.of("levantada", hecho)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
    }

    /** Corre el ciclo ahora (el job diario lo hace solo). Mismo candado que el job: si ya está corriendo, no se duplica. */
    @PostMapping("/ejecutar-ciclo")
    public ResponseEntity<ResponseDTO> ejecutar() {
        auditoria.registrarSiAdmin("FACTURA_PEDIDO_EJECUTAR_CICLO", "CONFIG_FISCAL", 1L, null, "manual");
        java.util.concurrent.atomic.AtomicReference<ObligacionFacturaCiclo.Resumen> r = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            new DefaultLockingTaskExecutor(lockProvider).executeWithLock((Runnable) () -> r.set(ciclo.ejecutar()),
                new LockConfiguration(java.time.Instant.now(), "obligacion-factura-pedido", java.time.Duration.ofMinutes(30), java.time.Duration.ofSeconds(5)));
        } catch (RuntimeException e) {
            throw e;
        }
        if (r.get() == null) return ResponseEntity.status(409).body(ResponseDTO.error("El ciclo ya se está ejecutando. Esperá a que termine."));
        return ResponseEntity.ok(ResponseDTO.success("Ciclo ejecutado", r.get()));
    }
}
