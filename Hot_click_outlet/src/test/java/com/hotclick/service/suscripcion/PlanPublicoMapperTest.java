package com.hotclick.service.suscripcion;

import com.hotclick.model.Plan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * «Tu Plan» arma las tarjetas con lo que publica el API: equipo, cajas, créditos de IA y CRM tienen que viajar en
 * GET /api/billing/planes y GET /api/planes (mismo mapper). Sin estos campos la tarjeta no puede decir lo que incluye.
 */
@DisplayName("PlanPublicoMapper: límites y funciones que muestra «Tu Plan»")
class PlanPublicoMapperTest {

    private static Plan plan(String nombre, int usuarios, int productos, int bodegas, int cajas,
                             boolean crm, boolean compras, int creditosIa) {
        Plan p = new Plan();
        p.setId(1L);
        p.setNombre(nombre);
        p.setPrecioMensual(0);
        p.setMaxUsuarios(usuarios);
        p.setMaxProductos(productos);
        p.setMaxBodegas(bodegas);
        p.setMaxCajas(cajas);
        p.setTienePos(true);
        p.setTieneCrm(crm);
        p.setTieneCompras(compras);
        p.setTieneReportes(true);
        p.setTieneAi(creditosIa != 0);
        p.setTieneApi(false);
        p.setActivo(true);
        p.setMaxCreditosAi(creditosIa);
        p.setComisionPorcentaje(new BigDecimal("9.00"));
        p.setComisionMinimaCrc(0);
        return p;
    }

    @Test
    @DisplayName("Emprendedor (V298): 1 persona, 5 productos, 1 caja, sin IA ni CRM ni compras")
    void emprendedor() {
        Map<String, Object> m = PlanPublicoMapper.base(PlanPublicoVista.de(
            plan("EMPRENDEDOR", 1, 5, 1, 1, false, false, 0)));
        assertThat(m).containsEntry("maxUsuarios", 1).containsEntry("maxProductos", 5)
            .containsEntry("maxBodegas", 1).containsEntry("maxCajas", 1)
            .containsEntry("maxCreditosAi", 0)
            .containsEntry("tieneCrm", false).containsEntry("tieneCompras", false)
            .containsEntry("tieneReportes", true);
    }

    @Test
    @DisplayName("PyME (V298): 2 personas, 15 productos, 2 cajas, 10 créditos de IA, compras sin CRM")
    void pyme() {
        Map<String, Object> m = PlanPublicoMapper.base(PlanPublicoVista.de(
            plan("PYME", 2, 15, 1, 2, false, true, 10)));
        assertThat(m).containsEntry("maxUsuarios", 2).containsEntry("maxProductos", 15)
            .containsEntry("maxCajas", 2).containsEntry("maxCreditosAi", 10)
            .containsEntry("tieneCrm", false).containsEntry("tieneCompras", true);
    }

    @Test
    @DisplayName("Negocio Plus: -1 (sin tope) viaja tal cual y trae CRM")
    void negocioPlus() {
        Map<String, Object> m = PlanPublicoMapper.base(PlanPublicoVista.de(
            plan("NEGOCIO_PLUS", -1, -1, -1, -1, true, true, -1)));
        assertThat(m).containsEntry("maxUsuarios", -1).containsEntry("maxCajas", -1)
            .containsEntry("maxCreditosAi", -1).containsEntry("tieneCrm", true);
    }
}
