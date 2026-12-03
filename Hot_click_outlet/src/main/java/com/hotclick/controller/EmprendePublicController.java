package com.hotclick.controller;

import com.hotclick.dto.CupoEmprendedorEstado;
import com.hotclick.service.CupoEmprendedorService;
import com.hotclick.service.suscripcion.PreciosPlanesConfig;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/emprende")
public class EmprendePublicController {

    private final CupoEmprendedorService cupoEmprendedorService;

    private final PreciosPlanesConfig preciosPlanes;

    /** Meses gratis con y sin cupo (días), desde config. Sin bean (tests con constructor) no se publican. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.suscripcion.OfertaMesesGratis ofertaMeses;

    public EmprendePublicController(CupoEmprendedorService cupoEmprendedorService, PreciosPlanesConfig preciosPlanes) {
        this.cupoEmprendedorService = cupoEmprendedorService;
        this.preciosPlanes = preciosPlanes;
    }

    @GetMapping("/cupos")
    public Map<String, Object> cupos() {
        CupoEmprendedorEstado e = cupoEmprendedorService.estadoPublico();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("usados", e.usados());
        m.put("limite", e.limite());
        m.put("cuposGratisDisponibles", e.cuposGratisDisponibles());
        // Período gratis en palabras (p. ej. «3 meses»), derivado de TRIAL_EMPRENDEDOR_DIAS; la UI no lo fija.
        m.put("periodoGratis", e.periodoGratis());
        // Meses gratis calculados en el servidor: con cupo (primeros N) y sin cupo (del N+1 en adelante); la UI los
        // convierte a texto traducido. «Actuales» es lo que recibiría hoy quien llegue: con cupo el primero, si no el segundo.
        if (ofertaMeses != null) {
            m.put("diasGratisConCupo", ofertaMeses.diasConCupo());
            m.put("diasGratisSinCupo", ofertaMeses.diasSinCupo());
            m.put("diasGratisActuales", ofertaMeses.diasEmprendedor(e.hayCupoGratis()));
        }
        // Mensualidad USD de Emprendedor sin cupo, solo desde config; null si no está fijada (la UI no inventa monto).
        BigDecimal usd = preciosPlanes.precioUsd("EMPRENDEDOR").filter(v -> v.signum() > 0).orElse(null);
        m.put("mensualidadUsdSinCupo", usd);
        // Moneda de ese monto (CRC, USD...) desde PLANES_MONEDA; null si no está configurada (la UI no asume moneda).
        m.put("moneda", preciosPlanes.monedaPublica().orElse(null));
        return m;
    }
}
