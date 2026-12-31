package com.hotclick.controller;

import com.hotclick.model.ConsentimientoLog;
import com.hotclick.repository.ConsentimientoLogRepository;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.security.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/consentimiento")
public class ConsentimientoController {

    private static final Logger log = LoggerFactory.getLogger(ConsentimientoController.class);
    private static final Set<String> TIPOS_VALIDOS = Set.of("REGISTRO", "CHECKOUT", "VENDEDOR", "MAYORIA_EDAD");

    private final ConsentimientoLogRepository repo;
    private final JwtUtil                    jwt;
    private final ClientIpResolver           clientIpResolver;

    public ConsentimientoController(ConsentimientoLogRepository repo, JwtUtil jwt, ClientIpResolver clientIpResolver) {
        this.repo = repo;
        this.jwt  = jwt;
        this.clientIpResolver = clientIpResolver;
    }

    @com.hotclick.security.PermiteLector // acción personal / de comprador
    @PostMapping
    public ResponseEntity<Map<String, Object>> registrar(
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            HttpServletRequest request) {

        String tipo = body.getOrDefault("tipo", "").toUpperCase(Locale.ROOT);
        if (!TIPOS_VALIDOS.contains(tipo)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Tipo inválido"));
        }

        Long usuarioId = null;
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                String token = authHeader.substring(7);
                usuarioId = jwt.extractUserId(token);
            } catch (Exception e) { log.warn("token error: {}", e.getMessage()); }
        }

        String ip        = clientIpResolver.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        if (userAgent != null && userAgent.length() > 500) {
            userAgent = userAgent.substring(0, 500);
        }

        repo.save(new ConsentimientoLog(usuarioId, tipo, ip, userAgent));
        return ResponseEntity.ok(Map.of("registrado", true));
    }
}
