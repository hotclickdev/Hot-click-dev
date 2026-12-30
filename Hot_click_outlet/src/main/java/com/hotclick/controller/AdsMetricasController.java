package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.AdsGastoDiario;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.analytics.AdsMetricasService;
import com.hotclick.utils.Constants;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/ads")
@PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
public class AdsMetricasController {

    private static final int MAX_RANGO_DIAS = 366;
    private static final int CANAL_MAX = 40;
    private static final int CAMPANA_MAX = 255;
    private static final int NOTAS_MAX = 1000;

    private final AdsMetricasService adsMetricasService;
    private final CompanyScope companyScope;

    public AdsMetricasController(AdsMetricasService adsMetricasService, CompanyScope companyScope) {
        this.adsMetricasService = adsMetricasService;
        this.companyScope = companyScope;
    }

    @GetMapping("/metricas")
    public ResponseEntity<?> metricas(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta,
            @RequestParam(defaultValue = "7") int ventanaDias) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin(); // null solo ADMIN (vista global)
        LocalDate hastaD;
        LocalDate desdeD;
        try {
            hastaD = parseOr(hasta, LocalDate.now(Constants.ZONA_CR), "hasta");
            desdeD = parseOr(desde, hastaD.minusDays(29), "desde");
            validarRango(desdeD, hastaD);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
        int ventana = ventanaDias == 1 || ventanaDias == 28 ? ventanaDias : 7;
        return ResponseEntity.ok(ResponseDTO.success("OK",
            adsMetricasService.resumen(empresaId, desdeD, hastaD, ventana)));
    }

    @GetMapping("/gastos")
    public ResponseEntity<?> listarGastos(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin(); // null solo ADMIN (vista global)
        LocalDate hastaD;
        LocalDate desdeD;
        try {
            hastaD = parseOr(hasta, LocalDate.now(Constants.ZONA_CR), "hasta");
            desdeD = parseOr(desde, hastaD.minusDays(29), "desde");
            validarRango(desdeD, hastaD);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
        return ResponseEntity.ok(ResponseDTO.success("OK",
            adsMetricasService.listarGastos(empresaId, desdeD, hastaD)));
    }

    @PostMapping("/gastos")
    public ResponseEntity<?> crearGasto(@RequestBody Map<String, Object> body) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin(); // null solo ADMIN (vista global)
        String fecha = str(body.get("fecha"));
        String campana = str(body.get("campana"));
        if (fecha == null || campana == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("fecha y campana son requeridos"));
        }
        LocalDate fechaD;
        String canal;
        String notas;
        int monto = 0;
        try {
            fechaD = parseOr(fecha, null, "fecha");
            if (fechaD.isAfter(LocalDate.now(Constants.ZONA_CR))) {
                throw new IllegalArgumentException("fecha no puede ser en el futuro");
            }
            canal = str(body.get("canal"));
            notas = str(body.get("notas"));
            if (canal != null && canal.length() > CANAL_MAX) {
                throw new IllegalArgumentException("canal no puede pasar de " + CANAL_MAX + " caracteres");
            }
            if (campana.length() > CAMPANA_MAX) {
                throw new IllegalArgumentException("campana no puede pasar de " + CAMPANA_MAX + " caracteres");
            }
            if (notas != null && notas.length() > NOTAS_MAX) {
                throw new IllegalArgumentException("notas no pueden pasar de " + NOTAS_MAX + " caracteres");
            }
            if (body.containsKey("montoCrc")) {
                Object montoRaw = body.get("montoCrc");
                if (montoRaw == null) {
                    throw new IllegalArgumentException("montoCrc no puede ser nulo");
                }
                try {
                    monto = Integer.parseInt(String.valueOf(montoRaw).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("montoCrc inválido");
                }
                if (monto < 0) {
                    throw new IllegalArgumentException("montoCrc no puede ser negativo");
                }
            }
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
        AdsGastoDiario g = adsMetricasService.upsertGasto(
            empresaId,
            fechaD,
            canal,
            campana,
            monto,
            notas,
            "manual");
        return ResponseEntity.ok(ResponseDTO.success("Gasto registrado", g));
    }

    @DeleteMapping("/gastos/{id}")
    public ResponseEntity<?> eliminarGasto(@PathVariable Long id) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin(); // null solo ADMIN (vista global)
        try {
            adsMetricasService.eliminarGasto(id, empresaId);
            return ResponseEntity.ok(ResponseDTO.success("Gasto eliminado", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    private static LocalDate parseOr(String raw, LocalDate fallback, String campo) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return LocalDate.parse(raw);
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException(campo + ": fecha inválida, use el formato AAAA-MM-DD");
        }
    }

    private static void validarRango(LocalDate desdeD, LocalDate hastaD) {
        if (desdeD.isAfter(hastaD)) {
            throw new IllegalArgumentException("desde no puede ser posterior a hasta");
        }
        if (ChronoUnit.DAYS.between(desdeD, hastaD) > MAX_RANGO_DIAS) {
            throw new IllegalArgumentException("El rango desde-hasta no puede pasar de " + MAX_RANGO_DIAS + " días");
        }
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = o.toString().trim();
        return s.isEmpty() ? null : s;
    }
}
