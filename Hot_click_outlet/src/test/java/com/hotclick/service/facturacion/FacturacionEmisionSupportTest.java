package com.hotclick.service.facturacion;

import com.hotclick.model.Compra;
import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.repository.ComprobanteFiscalRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ClaveNumericaService;
import com.hotclick.service.ConsecutivoFiscalService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("FacturacionEmisionSupport — un comprobante en ERROR no se reemite")
class FacturacionEmisionSupportTest {

    @Test
    @DisplayName("ERROR y PENDIENTE_CONFIG cuentan como activos")
    void estadosActivosIncluyenError() {
        assertThat(FacturacionEmisionSupport.ESTADOS_ACTIVOS)
            .contains(ComprobanteFiscal.ESTADO_ERROR, ComprobanteFiscal.ESTADO_PENDIENTE_CONFIG);
    }

    @Test
    @DisplayName("si el pedido ya tiene un comprobante en ERROR, emitir otro falla y no reserva consecutivo")
    @SuppressWarnings("unchecked")
    void errorBloqueaReemision() {
        ComprobanteFiscalRepository repo = mock(ComprobanteFiscalRepository.class);
        ConsecutivoFiscalService consecutivos = mock(ConsecutivoFiscalService.class);
        // Simula la BD: el único comprobante del pedido 5 está en ERROR.
        when(repo.existsByPedidoIdAndEstadoIn(eq(5L), anyList()))
            .thenAnswer(i -> ((List<String>) i.getArgument(1)).contains(ComprobanteFiscal.ESTADO_ERROR));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true); // Área 7 N1: solo el admin de HotClick emite
        FacturacionEmisionSupport support = new FacturacionEmisionSupport(repo, consecutivos,
            mock(ClaveNumericaService.class), scope, mock(PedidoRepository.class),
            mock(EmpresaRepository.class));

        Empresa empresa = new Empresa();
        empresa.setId(1L);
        Pedido pedido = new Pedido();
        pedido.setId(5L);
        pedido.setEmpresa(empresa);

        assertThatThrownBy(() -> support.emitir(pedido, ComprobanteFiscal.TIPO_TIQUETE))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("activo");
        verifyNoInteractions(consecutivos);
    }

    @Test
    @DisplayName("si la compra ya tiene el tiquete automático, no se emite otro por uno de sus pedidos")
    void tiqueteDeCompraBloqueaEmisionPorPedido() {
        ComprobanteFiscalRepository repo = mock(ComprobanteFiscalRepository.class);
        ConsecutivoFiscalService consecutivos = mock(ConsecutivoFiscalService.class);
        when(repo.findFirstByCompra_IdAndEstadoIn(eq(77L), anyCollection()))
            .thenReturn(Optional.of(new ComprobanteFiscal()));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true);
        FacturacionEmisionSupport support = new FacturacionEmisionSupport(repo, consecutivos,
            mock(ClaveNumericaService.class), scope, mock(PedidoRepository.class),
            mock(EmpresaRepository.class));

        Compra compra = new Compra();
        compra.setId(77L);
        Pedido pedido = new Pedido();
        pedido.setId(5L);
        pedido.setEmpresa(new Empresa());
        pedido.setCompra(compra);

        assertThatThrownBy(() -> support.emitir(pedido, ComprobanteFiscal.TIPO_TIQUETE))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("compra");
        verifyNoInteractions(consecutivos);
    }

    @Test
    @DisplayName("si un paquete ya se facturó aparte, no sale el tiquete de toda la compra")
    void comprobanteDePedidoBloqueaTiqueteDeCompra() {
        ComprobanteFiscalRepository repo = mock(ComprobanteFiscalRepository.class);
        ConsecutivoFiscalService consecutivos = mock(ConsecutivoFiscalService.class);
        PedidoRepository pedidos = mock(PedidoRepository.class);
        Pedido primero = new Pedido();
        primero.setId(5L);
        Pedido segundo = new Pedido();
        segundo.setId(6L);
        when(pedidos.findByCompra_IdOrderByNumeroPaqueteAsc(77L)).thenReturn(List.of(primero, segundo));
        when(repo.existsByPedidoIdAndEstadoIn(eq(6L), anyList())).thenReturn(true);
        FacturacionEmisionSupport support = new FacturacionEmisionSupport(repo, consecutivos,
            mock(ClaveNumericaService.class), mock(CompanyScope.class), pedidos,
            mock(EmpresaRepository.class));

        assertThat(support.emitirTiqueteDeCompra(77L)).isNull();
        verifyNoInteractions(consecutivos);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("Nota de crédito u otro tipo, o venta deshecha: falla sin reservar consecutivo")
    void tipoAjenoOVentaDeshechaNoReservanConsecutivo() {
        ConsecutivoFiscalService consecutivos = mock(ConsecutivoFiscalService.class);
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.isAdminIT()).thenReturn(true);
        FacturacionEmisionSupport support = new FacturacionEmisionSupport(mock(ComprobanteFiscalRepository.class),
            consecutivos, mock(ClaveNumericaService.class), scope, mock(PedidoRepository.class),
            mock(EmpresaRepository.class));
        Pedido pedido = new Pedido();
        pedido.setId(5L);
        pedido.setEmpresa(new Empresa());

        assertThatThrownBy(() -> support.emitir(pedido, ComprobanteFiscal.TIPO_N_CREDITO))
            .isInstanceOf(IllegalArgumentException.class);
        for (String estado : List.of("CANCELADO", "REEMBOLSO_PENDIENTE", "REVISION_SOBREVENTA", "ANULADO", "DEVUELTO")) {
            pedido.setEstadoPedido(estado);
            assertThatThrownBy(() -> support.emitir(pedido, ComprobanteFiscal.TIPO_TIQUETE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(estado);
        }
        verifyNoInteractions(consecutivos);
    }
}
