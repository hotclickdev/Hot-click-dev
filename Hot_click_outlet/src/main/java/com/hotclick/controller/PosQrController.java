package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.PosQrSesion;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.PosQrService;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.service.pos.PosQrSessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Endpoints para el flujo de pago QR desde el POS.
 * - Rutas autenticadas (/api/pos/qr): crean y gestionan sesiones.
 * - Rutas públicas (/api/pos/qr/pago): el cliente escanea el QR y paga.
 */
@RestController
@RequestMapping("/api/pos/qr")
public class PosQrController {

    private static final Logger log = LoggerFactory.getLogger(PosQrController.class);

    // BAJO 4: respuestas con mensajes constantes; el detalle de la excepción solo va al log.
    static final String MSG_ERROR_GENERAR_QR = "Error al generar QR";
    static final String MSG_DATOS_QR_INVALIDOS = "Revisá los productos, las cantidades y el método de pago.";
    static final String MSG_SIN_STOCK_QR = "No hay stock suficiente para generar el QR.";
    static final String MSG_PAGO_TARJETA_NO_INICIADO = "No se pudo iniciar el pago con tarjeta";
    static final String MSG_SINPE_NO_INICIADO = "No se pudo iniciar el SINPE Móvil. Generá un QR nuevo o cobrá con otro método.";
    static final String MSG_QR_CON_DESCUENTO = "Con descuento, cobrá en efectivo.";

    /** Mensajes de negocio ya constantes que sí se pueden mostrar tal cual. */
    static final String MSG_SIN_TURNO_QR = com.hotclick.exception.TurnoCajaRequeridoException.MSG_SIN_TURNO;
    static final String MSG_SINPE_SOLO_WEBHOOK =
        "SINPE Móvil se confirma solo cuando ONVO acredita el pago; la confirmación manual está retirada.";

    /** Mensajes fijos de la validación del receptor de la factura: el cajero necesita saber qué corregir. */
    private static final java.util.Set<String> MSG_RECEPTOR = java.util.Set.of(
        com.hotclick.service.pos.ReceptorFactura.MSG_TIPO,
        com.hotclick.service.pos.ReceptorFactura.MSG_IDENTIFICACION,
        com.hotclick.service.pos.ReceptorFactura.MSG_NOMBRE,
        com.hotclick.service.pos.ReceptorFactura.MSG_CORREO);

    private static final java.util.Set<String> MSG_CREAR_PUBLICOS = java.util.Set.of(
        com.hotclick.service.pos.PosQrStockReserva.MSG_TOPE_PENDIENTES,
        com.hotclick.service.pos.PosQrSessionService.MSG_NO_APROBADO,
        com.hotclick.service.pos.PosQrSessionService.MSG_TARJETA_NO_DISPONIBLE);

    @Autowired private PosQrService    posQrService;
    @Autowired private JwtUtil         jwtUtil;
    @Autowired private TurnoCajaService turnoCajaService;

    // ── AUTH: cajero crea sesión ────────────────────────────────

    @PostMapping
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> crearSesion(@RequestBody Map<String, Object> body,
                                          HttpServletRequest request) {
        // US-02: el cobro por QR no sabe aplicar descuentos (cobraría el total completo), así que no se crea.
        Object descuento = body.get("descuentoGlobal");
        if (descuento != null && !(descuento instanceof Number n && n.doubleValue() == 0)) {
            return ResponseEntity.status(409).body(ResponseDTO.error(MSG_QR_CON_DESCUENTO,
                Map.of("codigo", "POS_QR_CON_DESCUENTO")));
        }
        try {
            Long usuarioId  = extractUserId(request);
            Long empresaId  = extractEmpresaId(request);
            String metodo   = (String) body.getOrDefault("metodoPago", "TARJETA");
            Object metodos  = body.get("metodosPago");
            @SuppressWarnings("unchecked")
            var items = (java.util.List<Map<String, Object>>) body.get("items");
            String notas    = (String) body.get("notas");
            Long clienteId  = PosQrSessionService.longOpcional(body.get("clienteId"));
            Long bodegaId   = PosQrSessionService.longOpcional(body.get("bodegaId"));

            // E2E-POS-01: igual que la venta en efectivo, no hay cobro QR fuera de un turno de caja abierto.
            Long turnoId = turnoCajaService.getTurnoActivo(usuarioId, empresaId)
                .map(t -> t.getId()).orElse(null);
            if (turnoId == null) {
                return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_SIN_TURNO_QR, com.hotclick.exception.TurnoCajaRequeridoException.datos()));
            }

            boolean factura = Boolean.TRUE.equals(body.get("facturaElectronica"));
            var receptor = factura ? com.hotclick.service.pos.ReceptorFactura.desdeCuerpo(body.get("receptorFactura")) : null;
            var sesion = receptor == null
                ? posQrService.crearSesion(usuarioId, empresaId, turnoId, metodo, metodos, items, notas, clienteId, bodegaId, factura)
                : posQrService.crearSesion(usuarioId, empresaId, turnoId, metodo, metodos, items, notas, clienteId, bodegaId, factura, receptor);
            return ResponseEntity.ok(ResponseDTO.success("QR generado", sesion));
        } catch (Exception e) {
            log.error("[POS-QR] Error creando sesión: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(ResponseDTO.error(mensajeCrear(e)));
        }
    }

    /**
     * E2E-POS-03 (decisión vigente 2026-10-25, reemplaza la del 2026-10-22): SINPE Móvil del POS se confirma
     * SOLO con el webhook ONVO {@code payment-intent.succeeded}. La confirmación manual con referencia quedó
     * retirada: la ruta responde 410 y nunca cambia el estado de la sesión.
     */
    @PutMapping("/{token}/confirmar-sinpe")
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> confirmarSinpe(@PathVariable String token) {
        return ResponseEntity.status(410).body(ResponseDTO.error(MSG_SINPE_SOLO_WEBHOOK));
    }

    @DeleteMapping("/{token}")
    @PreAuthorize("hasAuthority('pos.usar') or hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> cancelar(@PathVariable String token, HttpServletRequest request) {
        try {
            Long empresaId = extractEmpresaId(request);
            posQrService.cancelar(token, empresaId);
            return ResponseEntity.ok(ResponseDTO.success("Sesión cancelada", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    // ── PÚBLICO: el cliente escanea el QR ──────────────────────

    /** 404 público común: el QR no existe, venció o fue cancelado. */
    private static ResponseEntity<Map<String, String>> qrNoEncontrado() {
        return ResponseEntity.status(404).body(Map.of("error", "QR no encontrado o expirado"));
    }

    /** Info de la sesión para mostrar al cliente (productos + total + método). */
    @GetMapping("/pago/{token}")
    public ResponseEntity<?> infoPublica(@PathVariable String token) {
        try {
            return ResponseEntity.ok(posQrService.getInfoPublica(token));
        } catch (java.util.NoSuchElementException e) {
            return qrNoEncontrado();
        }
    }

    /** Comprobante del cobro pagado ("Ver comprobante" en la página del QR). */
    @GetMapping("/pago/{token}/comprobante")
    public ResponseEntity<?> comprobante(@PathVariable String token) {
        try {
            return ResponseEntity.ok(posQrService.getComprobante(token));
        } catch (java.util.NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", "QR no encontrado"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", "El cobro todavía no está pagado"));
        }
    }

    /** Correo del comprador para mandarle el recibo; no se guarda. */
    public record ReciboRequest(String correo) {}

    /** Manda el recibo del cobro pagado, una sola vez por cobro. 404 con el interruptor apagado. */
    @PostMapping("/pago/{token}/recibo")
    public ResponseEntity<Map<String, String>> enviarRecibo(@PathVariable String token,
                                                            @RequestBody(required = false) ReciboRequest body) {
        try {
            return switch (posQrService.enviarRecibo(token, body == null ? null : body.correo())) {
                case ENVIADO -> ResponseEntity.ok(Map.of("estado", "ENVIADO"));
                case YA_ENVIADO -> ResponseEntity.status(409).body(Map.of("estado", "YA_ENVIADO", "error", "El recibo de este cobro ya se envió"));
                case VENCIDO -> ResponseEntity.status(409).body(Map.of("estado", "VENCIDO", "error", "El recibo se puede pedir hasta 24 horas después del pago"));
                case FALLO -> ResponseEntity.status(503).body(Map.of("error", "No pudimos enviar el recibo. Probá de nuevo."));
            };
        } catch (java.util.NoSuchElementException e) {
            return qrNoEncontrado();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Revisá el correo"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", "El cobro todavía no está pagado"));
        }
    }

    /** Datos del pagador para SINPE Móvil por ONVO (identificación según tipo ONVO 0-5/9 y SINPE del pagador). */
    public record SinpeOnvoRequest(String identificacion, Integer tipoIdentificacion, String telefono) {}

    /**
     * Cliente inicia SINPE Móvil por ONVO: crea y confirma el intent ANTES de transferir y devuelve
     * el destino y el monto exacto. El pago se da por hecho solo con payment-intent.succeeded.
     */
    @PostMapping("/pago/{token}/sinpe-onvo")
    public ResponseEntity<?> iniciarSinpeOnvo(@PathVariable String token, @RequestBody(required = false) SinpeOnvoRequest body) {
        try {
            SinpeOnvoRequest b = body == null ? new SinpeOnvoRequest(null, null, null) : body;
            return ResponseEntity.ok(posQrService.iniciarSinpeOnvo(token, b.identificacion(), b.tipoIdentificacion(), b.telefono()));
        } catch (java.util.NoSuchElementException e) {
            return qrNoEncontrado();
        } catch (IllegalArgumentException e) {
            // Mensaje constante: nunca se devuelve el detalle de la excepción (podría venir de ONVO o de un parser).
            return ResponseEntity.badRequest().body(Map.of("error", com.hotclick.service.pos.PosSinpeOnvoService.MSG_IDENTIFICACION));
        } catch (IllegalStateException e) {
            log.warn("[POS-SINPE-ONVO] No iniciado token={}: {}",
                com.hotclick.service.pos.PosQrVentaService.mascararToken(token), e.getMessage());
            boolean noDisponible = com.hotclick.service.pos.PosSinpeOnvoService.MSG_NO_DISPONIBLE.equals(e.getMessage());
            return ResponseEntity.status(noDisponible ? 503 : 409).body(Map.of("error",
                noDisponible ? com.hotclick.service.pos.PosSinpeOnvoService.MSG_NO_DISPONIBLE : MSG_SINPE_NO_INICIADO));
        } catch (RuntimeException e) {
            log.error("[POS-SINPE-ONVO] ONVO falló token={}: {}",
                com.hotclick.service.pos.PosQrVentaService.mascararToken(token), e.getMessage());
            return ResponseEntity.status(503).body(Map.of("error", "SINPE Móvil no disponible en este momento. Probá de nuevo o pagá con tarjeta."));
        }
    }

    /**
     * Cliente paga con tarjeta (Apple Pay y Google Pay incluidos) en la página hospedada de ONVO: crea la sesión de
     * checkout por el total exacto del QR y devuelve su URL. La venta se cierra solo cuando ONVO confirma el cobro.
     */
    @PostMapping("/pago/{token}/tarjeta-onvo")
    public ResponseEntity<?> iniciarTarjetaOnvo(@PathVariable String token) {
        try {
            return ResponseEntity.ok(posQrService.iniciarTarjetaOnvo(token));
        } catch (java.util.NoSuchElementException e) {
            return qrNoEncontrado();
        } catch (IllegalStateException e) {
            String detalle = e.getMessage();
            boolean publico = com.hotclick.service.pos.PosTarjetaOnvoService.MSG_NO_DISPONIBLE.equals(detalle)
                || com.hotclick.service.pos.PosTarjetaOnvoService.MSG_ABIERTO_SINPE.equals(detalle)
                || com.hotclick.service.pos.PosTarjetaOnvoService.MSG_NO_CERRADA.equals(detalle)
                || com.hotclick.service.pos.PosTarjetaOnvoService.MSG_CONCURRENTE.equals(detalle)
                || com.hotclick.service.pos.PosTarjetaOnvoService.MSG_LIGADA_A_PEDIDO.equals(detalle);
            return ResponseEntity.status(409).body(Map.of("error", publico ? detalle : MSG_PAGO_TARJETA_NO_INICIADO));
        } catch (RuntimeException e) {
            log.error("[POS-TARJETA-ONVO] ONVO falló token={}: {}",
                com.hotclick.service.pos.PosQrVentaService.mascararToken(token), e.getClass().getSimpleName());
            return ResponseEntity.status(503).body(Map.of("error", "El pago con tarjeta no está disponible en este momento. Probá de nuevo."));
        }
    }

    /** Polling de estado — cajero y cliente consultan si el pago está confirmado. */
    @GetMapping("/pago/{token}/estado")
    public ResponseEntity<?> estado(@PathVariable String token) {
        try {
            return ResponseEntity.ok(posQrService.consultarEstado(token));
        } catch (java.util.NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Sesión no encontrada"));
        }
    }

    // ── helpers ────────────────────────────────────────────────

    private Long extractUserId(HttpServletRequest req) {
        return jwtUtil.extractUserId(req.getHeader("Authorization").substring(7));
    }

    private Long extractEmpresaId(HttpServletRequest req) {
        Long id = jwtUtil.extractEmpresaId(req.getHeader("Authorization").substring(7));
        if (id == null) throw new IllegalStateException("No hay empresa en el token");
        return id;
    }

    /** Solo devuelve constantes conocidas; cualquier otro detalle queda en el log. */
    static String mensajePagoTarjeta(IllegalStateException e) {
        String detalle = e.getMessage();
        if (com.hotclick.service.pos.PosQrVentaService.MSG_TARJETA_NO_DISPONIBLE.equals(detalle)) {
            return com.hotclick.service.pos.PosQrVentaService.MSG_TARJETA_NO_DISPONIBLE;
        }
        if (com.hotclick.service.pos.PosQrVentaService.MSG_SINPE_SOLO_ONVO.equals(detalle)) {
            return com.hotclick.service.pos.PosQrVentaService.MSG_SINPE_SOLO_ONVO;
        }
        return MSG_PAGO_TARJETA_NO_INICIADO;
    }

    /** Mensaje constante para el error al generar el QR (nunca el texto crudo de la excepción). */
    static String mensajeCrear(Exception e) {
        if (e instanceof com.hotclick.exception.StockInsuficienteException) return MSG_SIN_STOCK_QR;
        if (e instanceof IllegalArgumentException && MSG_RECEPTOR.contains(e.getMessage())) return e.getMessage();
        if (e instanceof IllegalArgumentException) return MSG_DATOS_QR_INVALIDOS;
        String detalle = e.getMessage();
        for (String publico : MSG_CREAR_PUBLICOS) {
            if (publico.equals(detalle)) return publico;
        }
        return MSG_ERROR_GENERAR_QR;
    }
}
