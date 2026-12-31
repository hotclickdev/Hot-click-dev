package com.hotclick.controller;

import com.hotclick.service.SelfCheckoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Endpoints públicos del terminal de autoservicio.
 * No requieren autenticación — la identidad de la mesa se verifica via qrToken.
 * Rutas bajo /api/qr/{token}.
 */
@RestController
@RequestMapping("/api/qr")
public class SelfCheckoutController {

    private static final Logger log = LoggerFactory.getLogger(SelfCheckoutController.class);

    private final SelfCheckoutService selfCheckoutService;

    public SelfCheckoutController(SelfCheckoutService selfCheckoutService) {
        this.selfCheckoutService = selfCheckoutService;
    }

    /** Info de la mesa + branding de la empresa. */
    @GetMapping("/{token}")
    public ResponseEntity<Map<String, Object>> getMesaInfo(@PathVariable String token) {
        try {
            return ResponseEntity.ok(selfCheckoutService.getMesaInfo(token));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    /** Catálogo de productos activos de la empresa. */
    @GetMapping("/{token}/productos")
    public ResponseEntity<List<Map<String, Object>>> getCatalogo(@PathVariable String token) {
        try {
            return ResponseEntity.ok(selfCheckoutService.getCatalogo(token));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(null);
        }
    }

    /** Crear pedido desde autoservicio. */
    @PostMapping("/{token}/pedido")
    public ResponseEntity<Map<String, Object>> crearPedido(
            @PathVariable String token,
            @RequestBody Map<String, Object> body) {
        try {
            String clienteNombre = textoOpcional(body, "clienteNombre");
            String clienteTel    = textoOpcional(body, "clienteTel");
            String notas         = textoOpcional(body, "notas");
            if (!(body.get("items") instanceof List<?> rawItems) || rawItems.isEmpty())
                return ResponseEntity.badRequest().body(Map.of("error", "El pedido debe tener al menos un producto"));
            if (rawItems.size() > SelfCheckoutService.MAX_LINEAS_POR_PEDIDO)
                return ResponseEntity.badRequest().body(Map.of("error",
                    "El pedido admite máximo " + SelfCheckoutService.MAX_LINEAS_POR_PEDIDO + " productos"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) rawItems;

            if (items.isEmpty())
                return ResponseEntity.badRequest().body(Map.of("error", "El pedido debe tener al menos un producto"));

            Map<String, Object> result = selfCheckoutService.crearPedido(
                token, clienteNombre, clienteTel, notas, items);
            return ResponseEntity.ok(result);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (ArithmeticException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Total del pedido fuera de rango"));
        } catch (Exception e) {
            log.error("[self-checkout] Error creando pedido token={}: {}", tokenEnmascarado(token),
                e.getClass().getSimpleName(), com.hotclick.service.telegram.TelegramTexto.paraLog(e));
            return ResponseEntity.status(500).body(Map.of("error", "Error al procesar el pedido"));
        }
    }

    /** Campo de texto opcional del cuerpo público: otro tipo (número, lista, objeto) es 400, no un 500 por cast. */
    static String textoOpcional(Map<String, Object> body, String campo) {
        Object valor = body.get(campo);
        if (valor == null || valor instanceof String) return (String) valor;
        throw new IllegalArgumentException("El campo " + campo + " debe ser texto");
    }

    /** El token QR es la única credencial de la mesa: en logs solo sus últimos 4 caracteres. */
    static String tokenEnmascarado(String token) {
        if (token == null || token.length() <= 4) return "****";
        return "****" + token.substring(token.length() - 4);
    }
}
