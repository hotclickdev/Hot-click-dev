package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Pedido;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.envio.correos.CandidatoCierreCorreos;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** La consulta de candidatos del cierre automático por rastreo de Correos, contra la base H2 de pruebas. */
class CorreosCierreAutoConsultaIntegracionTest extends BaseIntegrationTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 21, 7, 15);
    private static final String RASTREO = "https://rastreo.correos.go.cr/?codigo=";

    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    private final List<Long> creados = new ArrayList<>();
    private Bodega bodega;

    @BeforeEach
    void armarBodega() {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega cierre Correos");
        b.setDireccionExacta("Calle Test");
        b.setTelefono("00000000");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
    }

    @AfterEach
    void limpiar() {
        pedidoRepository.deleteAllById(creados);
        bodegaRepository.deleteById(bodega.getId());
    }

    private Long pedido(String estado, String metodo, String guia, String url, LocalDateTime fechaEnvio) {
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-CCA-" + System.nanoTime() % 1_000_000_000);
        p.setFechaPedido(AHORA.minusDays(10));
        p.setEstadoPedido(estado);
        p.setOrigen("WEB");
        p.setBodega(bodega);
        p.setUsuarioFinal(testUser);
        p.setSubtotal(10000);
        p.setTotalPedido(10000);
        p.setCostoTotalProductos(7000);
        p.setUtilidadBruta(3000);
        p.setMetodoPago("TARJETA");
        p.setMetodoEnvio(metodo);
        p.setNumeroGuia(guia);
        p.setUrlTracking(url);
        p.setFechaEnvio(fechaEnvio);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setItems(new ArrayList<>());
        Long id = pedidoRepository.saveAndFlush(p).getId();
        creados.add(id);
        return id;
    }

    @Test
    void soloTraeEnviadosPorCorreosConGuiaDentroDeLaVentana() {
        LocalDateTime hace3 = AHORA.minusDays(3);
        Long normal = pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", "CR111", RASTREO + "CR111", hace3);
        Long domicilio = pedido(Constants.PEDIDO_ENVIADO, "DOMICILIO", "CR222", null, null);
        pedido(Constants.PEDIDO_ENTREGADO, "ENVIO_NORMAL_GAM", "CR333", null, hace3);
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", " ", null, hace3);
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", null, null, hace3);
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_PROPIO_NEGOCIO", "CR444", null, hace3);
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_FUERA_GAM", "CR555", "https://otro.example/CR555", hace3);
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_FUERA_GAM", "CR666", null, AHORA.minusDays(90));

        // La H2 es compartida entre clases: solo se miran los pedidos de esta prueba.
        List<CandidatoCierreCorreos> r = pedidoRepository
            .candidatosCierreAutoCorreos(AHORA.minusDays(45), PageRequest.of(0, 500)).stream()
            .filter(c -> creados.contains(c.pedidoId())).toList();

        assertThat(r).extracting(CandidatoCierreCorreos::pedidoId).containsExactly(normal, domicilio);
        assertThat(r.get(0).numeroGuia()).isEqualTo("CR111");
        assertThat(r.get(0).fechaEnvio()).isEqualTo(hace3);
    }

    @Test
    void respetaElTopePorCorrida() {
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", "CR777", null, AHORA.minusDays(1));
        pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", "CR888", null, AHORA.minusDays(1));

        assertThat(pedidoRepository.candidatosCierreAutoCorreos(AHORA.minusDays(45), PageRequest.of(0, 1)))
            .hasSize(1);
    }
}
