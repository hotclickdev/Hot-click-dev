package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.consola.ComisionEfectivoReporte;
import com.hotclick.utils.Constants;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Plataforma: análisis de la comisión por ventas en efectivo. Solo lectura y solo ADMIN; no cobra nada. */
@RestController
@RequestMapping("/api/admin/consola/comision-efectivo")
@PreAuthorize("hasRole('ADMIN')")
public class AdminComisionEfectivoController {

    private final ComisionEfectivoReporte reporte;

    public AdminComisionEfectivoController(ComisionEfectivoReporte reporte) {
        this.reporte = reporte;
    }

    /** Sin fechas: el mes en curso. */
    @GetMapping
    public ResponseEntity<ResponseDTO> periodo(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        LocalDate inicio = desde != null ? desde : LocalDate.now(Constants.ZONA_CR).withDayOfMonth(1);
        LocalDate fin = hasta != null ? hasta : inicio.withDayOfMonth(inicio.lengthOfMonth());
        try {
            return ResponseEntity.ok(ResponseDTO.success("Comisión por efectivo (análisis)", reporte.periodo(inicio, fin)));
        } catch (ComisionEfectivoReporte.DemasiadasVentasException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("El período no es válido."));
        }
    }
}
