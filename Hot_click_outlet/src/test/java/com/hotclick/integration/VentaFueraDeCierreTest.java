package com.hotclick.integration;

import com.hotclick.dto.VentaFueraDeCierreDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.TurnoCaja;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.service.TurnoCajaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("[D-738] Cobros QR que llegan con la caja ya cerrada")
class VentaFueraDeCierreTest extends BaseIntegrationTest {

    private static final LocalDateTime CIERRE = LocalDateTime.of(2026, 12, 1, 18, 0);

    @Autowired private TurnoCajaService turnoCajaService;
    @Autowired private TurnoCajaRepository turnos;
    @Autowired private PosQrSesionRepository sesiones;
    @Autowired private EmpresaRepository empresaRepository;

    private Empresa propia;
    private Empresa ajena;

    @BeforeEach
    void datos() {
        propia = empresa("fuera-cierre");
        ajena = empresa("fuera-cierre-ajena");
    }

    @AfterEach
    void limpiar() {
        sesiones.deleteAll();
        turnos.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("solo sale el pago posterior al cierre, del propio negocio, y no cambia los totales")
    void listaSoloLoPosteriorAlCierre() {
        TurnoCaja cerrado = turno(propia, "CERRADO");
        sesion(propia, cerrado, "PAGADO", CIERRE.plusMinutes(3), 5000);
        sesion(propia, cerrado, "PAGADO", CIERRE.minusMinutes(3), 1000);
        sesion(propia, cerrado, "PENDIENTE", null, 2000);
        sesion(propia, turno(propia, "ABIERTO"), "PAGADO", CIERRE.plusMinutes(3), 3000);
        sesion(ajena, turno(ajena, "CERRADO"), "PAGADO", CIERRE.plusMinutes(3), 4000);

        assertThat(turnoCajaService.getVentasFueraDeCierre(propia.getId()))
            .extracting(VentaFueraDeCierreDTO::turnoId, VentaFueraDeCierreDTO::monto)
            .containsExactly(org.assertj.core.groups.Tuple.tuple(cerrado.getId(), 5000));

        TurnoCaja despues = turnos.findById(cerrado.getId()).orElseThrow();
        assertThat(despues.getTotalSinpe()).isZero();
        assertThat(despues.getNumTransacciones()).isZero();
    }

    @Test
    @DisplayName("sin sesión responde 401")
    void sinSesion() throws Exception {
        mockMvc.perform(get("/api/pos/caja/fuera-de-cierre").accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isUnauthorized());
    }

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private TurnoCaja turno(Empresa empresa, String estado) {
        TurnoCaja t = new TurnoCaja();
        t.setEmpresa(empresa);
        t.setUsuario(adminUser);
        t.setMontoInicial(0);
        t.setFechaApertura(CIERRE.minusHours(8));
        t.setFechaCierre("CERRADO".equals(estado) ? CIERRE : null);
        t.setEstado(estado);
        return turnos.saveAndFlush(t);
    }

    private void sesion(Empresa empresa, TurnoCaja turno, String estado, LocalDateTime pago, int total) {
        PosQrSesion s = new PosQrSesion();
        s.setToken("d738" + System.nanoTime());
        s.setEmpresa(empresa);
        s.setUsuario(adminUser);
        s.setTurno(turno);
        s.setItemsJson("[]");
        s.setTotal(total);
        s.setMetodoPago("SINPE");
        s.setEstado(estado);
        s.setFechaPago(pago);
        s.setFechaExpiracion(CIERRE.plusHours(1));
        sesiones.saveAndFlush(s);
    }
}
