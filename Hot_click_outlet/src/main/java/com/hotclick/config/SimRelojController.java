package com.hotclick.config;

import com.hotclick.scheduler.SimAvanzarDiaService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/**
 * Reloj de la simulación local: {@code POST /api/admin/sim/avanzar-dia?fecha=AAAA-MM-DD[&hoyDatos=AAAA-MM-DD]}
 * corre los jobs diarios en orden para ese día (ver {@link SimAvanzarDiaService}).
 *
 * <p>Tres candados, como {@link QaCuentasSeeder}: el bean solo existe con perfil {@code sim} más {@code dev} o
 * {@code test} y sin perfil productivo; solo ADMIN; y si {@code app.url} es pública o hay perfil {@code prod},
 * responde 403 sin correr nada.
 */
@RestController
@RequestMapping("/api/admin/sim")
@Profile("sim & (dev | test) & !prod & !production & !staging")
@PreAuthorize("hasRole('ADMIN')")
public class SimRelojController {

    private static final Logger log = LoggerFactory.getLogger(SimRelojController.class);

    private final SimAvanzarDiaService avanzarDia;
    private final Environment environment;
    private final String appUrl;

    public SimRelojController(SimAvanzarDiaService avanzarDia, Environment environment,
                              @Value("${app.url:http://localhost:3000}") String appUrl) {
        this.avanzarDia = avanzarDia;
        this.environment = environment;
        this.appUrl = appUrl;
    }

    @PostMapping("/avanzar-dia")
    public ResponseEntity<Map<String, Object>> avanzarDia(
            @RequestParam("fecha") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(value = "hoyDatos", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hoyDatos) {
        if (ClaveSemilla.esProduccion(appUrl, environment.getActiveProfiles())) {
            log.error("[sim-avanzar-dia] app.url o perfil de producción: no se corre nada.");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "solo en simulación local"));
        }
        LocalDate dia = hoyDatos != null ? hoyDatos : LocalDate.now(Constants.ZONA_CR);
        log.info("[sim-avanzar-dia] fecha simulada={} hoyDatos={}", fecha, dia);
        return ResponseEntity.ok(avanzarDia.avanzarDia(fecha, dia));
    }
}
