package com.hotclick.service.envio.correos;

import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PedidoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CorreosCierreAutoServiceTest {

    private static final LocalDateTime ENTREGA = LocalDateTime.of(2026, 12, 20, 10, 30);
    private static final CorreosSeguimiento SEGUIMIENTO =
        new CorreosSeguimiento(CorreosSeguimiento.Estado.ENTREGADO, ENTREGA);

    private final PedidoRepository pedidos = mock(PedidoRepository.class);
    private final PedidoService pedidoService = mock(PedidoService.class);
    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
    private final CorreosCierreAutoService service = new CorreosCierreAutoService(pedidos, pedidoService, auditoria);

    private static Pedido pedido(String estado, String metodo, String guia, String url) {
        Pedido p = new Pedido();
        p.setId(7L);
        p.setEstadoPedido(estado);
        p.setMetodoEnvio(metodo);
        p.setNumeroGuia(guia);
        p.setUrlTracking(url);
        return p;
    }

    private static CandidatoCierreCorreos candidato() {
        return new CandidatoCierreCorreos(7L, "GUIA-7", ENTREGA.minusDays(2));
    }

    @Test
    void cierraPorElCaminoNormalYAudita() {
        when(pedidos.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido(Constants.PEDIDO_ENVIADO,
            "ENVIO_NORMAL_GAM", "GUIA-7", "https://rastreo.correos.go.cr/?codigo=GUIA-7")));

        assertThat(service.cerrar(candidato(), SEGUIMIENTO)).isTrue();

        verify(pedidoService).cambiarEstado(eq(7L), eq(Constants.PEDIDO_ENTREGADO), contains("20/12/2026 10:30"));
        verify(auditoria).registrar(eq(CorreosCierreAutoService.ACCION_AUDITORIA), eq("PEDIDO"), eq(7L), any(),
            contains("ENVIADO → ENTREGADO"));
    }

    @Test
    void yaEntregadoNoSeTocaDeNuevo() {
        when(pedidos.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido(Constants.PEDIDO_ENTREGADO,
            "ENVIO_NORMAL_GAM", "GUIA-7", null)));

        assertThat(service.cerrar(candidato(), SEGUIMIENTO)).isFalse();
        verifyNoInteractions(pedidoService, auditoria);
    }

    @Test
    void siCambioLaGuiaNoSeCierraConLaRespuestaVieja() {
        when(pedidos.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido(Constants.PEDIDO_ENVIADO,
            "DOMICILIO", "GUIA-NUEVA", null)));

        assertThat(service.cerrar(candidato(), SEGUIMIENTO)).isFalse();
        verifyNoInteractions(pedidoService, auditoria);
    }

    @Test
    void pedidoBorradoNoFalla() {
        when(pedidos.findByIdForUpdate(anyLong())).thenReturn(Optional.empty());

        assertThat(service.cerrar(candidato(), SEGUIMIENTO)).isFalse();
        verifyNoInteractions(pedidoService, auditoria);
    }

    @Test
    void soloPedidosPorCorreosConRastreoDeCorreos() {
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_FUERA_GAM", "GUIA-7", null), "GUIA-7")).isTrue();
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_ENVIADO, "ENVIO_PROPIO_NEGOCIO", "GUIA-7", null), "GUIA-7")).isFalse();
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_ENVIADO, Constants.ENVIO_RETIRO, "GUIA-7", null), "GUIA-7")).isFalse();
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", "GUIA-7", "https://otro-courier.example/x"),
            "GUIA-7")).isFalse();
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_CANCELADO, "ENVIO_NORMAL_GAM", "GUIA-7", null), "GUIA-7")).isFalse();
        assertThat(CorreosCierreAutoService.sigueEnviadoPorCorreos(
            pedido(Constants.PEDIDO_ENVIADO, "ENVIO_NORMAL_GAM", "GUIA-7", null), null)).isFalse();
    }

    @Test
    void candidatosPideLaPrimeraPaginaConElTope() {
        LocalDateTime desde = LocalDateTime.of(2026, 11, 6, 7, 15);
        service.candidatos(desde, 300);
        verify(pedidos).candidatosCierreAutoCorreos(eq(desde),
            eq(org.springframework.data.domain.PageRequest.of(0, 300)));
        verifyNoInteractions(pedidoService, auditoria);
    }
}
