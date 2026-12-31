package com.hotclick.controller;
import com.hotclick.service.SaludBaseDatos;
import com.hotclick.service.whatsapp.WhatsAppOperacionStatus;
import com.hotclick.utils.Constants;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;


@RestController
@RequestMapping("/api")
public class HealthController {

    private final WhatsAppOperacionStatus whatsAppOperacionStatus;

    private final SaludBaseDatos saludBaseDatos;

    public HealthController(WhatsAppOperacionStatus whatsAppOperacionStatus, SaludBaseDatos saludBaseDatos) {
        this.whatsAppOperacionStatus = whatsAppOperacionStatus;
        this.saludBaseDatos = saludBaseDatos;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> response = new HashMap<>();
        response.put("status", "UP");
        response.put("timestamp", OffsetDateTime.now(Constants.ZONA_CR).toString());
        response.put("service", "HOT_CLICK Outlet");
        response.put("version", "1.1");
        return response;
    }

    /** Para el monitoreo externo: 503 si la base no responde. {@code /health} sigue siendo solo «la app vive». */
    @GetMapping("/health/db")
    public ResponseEntity<Map<String, String>> baseDeDatos() {
        boolean responde = saludBaseDatos.responde();
        String estado = responde ? "UP" : "DOWN";
        return ResponseEntity
                .status(responde ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("status", estado, "db", estado));
    }
}
