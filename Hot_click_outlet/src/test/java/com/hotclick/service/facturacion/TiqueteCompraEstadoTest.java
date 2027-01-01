package com.hotclick.service.facturacion;

import com.hotclick.model.Compra;
import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.ComprobanteFiscalRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ClaveNumericaService;
import com.hotclick.service.ConsecutivoFiscalService;
import com.hotclick.service.FirmaDigitalService;
import com.hotclick.service.XmlFacturaBuilder;
import com.hotclick.service.hacienda.XmlFacturaSchemaValidator;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Tiquete de compra: solo los paquetes que siguen siendo venta")
class TiqueteCompraEstadoTest {

    private final ComprobanteFiscalRepository comprobantes = mock(ComprobanteFiscalRepository.class);
    private final PedidoRepository pedidos = mock(PedidoRepository.class);

    private static Pedido paquete(String estado, int precio) {
        Producto producto = new Producto();
        producto.setCodigoCabys("1234567890123"); // ficticio, solo la forma
        producto.setPorcentajeIva(BigDecimal.ZERO);
        PedidoItem item = new PedidoItem();
        item.setProducto(producto);
        item.setCantidad(1);
        item.setPrecioUnitarioMomento(precio);
        Pedido pedido = new Pedido();
        pedido.setEstadoPedido(estado);
        pedido.setItems(List.of(item));
        return pedido;
    }

    private FacturacionEmisionSupport soporte(ConsecutivoFiscalService consecutivos) {
        EmpresaRepository empresas = mock(EmpresaRepository.class);
        Empresa hotclick = new Empresa();
        hotclick.setId(Constants.EMPRESA_PLATAFORMA_ID);
        hotclick.setCedulaJuridica("3101999999"); // ficticia
        when(empresas.findById(Constants.EMPRESA_PLATAFORMA_ID)).thenReturn(Optional.of(hotclick));
        ClaveNumericaService claves = mock(ClaveNumericaService.class);
        when(claves.generar(anyString(), anyString(), any())).thenReturn("1".repeat(50));
        when(comprobantes.save(any())).thenAnswer(i -> i.getArgument(0));
        return new FacturacionEmisionSupport(comprobantes, consecutivos, claves,
            mock(CompanyScope.class), pedidos, empresas);
    }

    @Test
    @DisplayName("el paquete en revisión por sobreventa no entra en el total")
    void totalSoloDeLoVendido() {
        when(pedidos.findByCompra_IdOrderByNumeroPaqueteAsc(77L)).thenReturn(List.of(
            paquete(Constants.PEDIDO_PAGADO, 1000),
            paquete(Constants.PEDIDO_REVISION_SOBREVENTA, 500)));

        ComprobanteFiscal cf = soporte(mock(ConsecutivoFiscalService.class)).emitirTiqueteDeCompra(77L);

        assertThat(cf.getTotalFactura()).isEqualTo(1000);
    }

    @Test
    @DisplayName("si ningún paquete sigue siendo venta no se reserva consecutivo")
    void sinVentaNoHayTiquete() {
        ConsecutivoFiscalService consecutivos = mock(ConsecutivoFiscalService.class);
        when(pedidos.findByCompra_IdOrderByNumeroPaqueteAsc(77L))
            .thenReturn(List.of(paquete(Constants.PEDIDO_CANCELADO, 1000)));

        assertThat(soporte(consecutivos).emitirTiqueteDeCompra(77L)).isNull();
        verifyNoInteractions(consecutivos);
    }

    private List<Pedido> paquetesEnElXml(int totalComprobante, List<Pedido> paquetes) {
        Compra compra = new Compra();
        compra.setId(77L);
        Empresa empresa = new Empresa();
        ComprobanteFiscal cf = new ComprobanteFiscal();
        cf.setCompra(compra);
        cf.setEmpresa(empresa);
        cf.setTipo(ComprobanteFiscal.TIPO_TIQUETE);
        cf.setTotalFactura(totalComprobante);
        when(comprobantes.findById(9L)).thenReturn(Optional.of(cf));
        when(pedidos.findByCompra_IdOrderByNumeroPaqueteAsc(77L)).thenReturn(paquetes);
        XmlFacturaBuilder builder = mock(XmlFacturaBuilder.class);
        @SuppressWarnings("unchecked")
        List<Pedido>[] enviados = new List[1];
        when(builder.construir(eq(cf), eq(empresa), anyList())).thenAnswer(i -> {
            enviados[0] = i.getArgument(2);
            return "<xml/>";
        });
        new ComprobanteXmlPreparer(comprobantes, pedidos, builder,
            mock(FirmaDigitalService.class), mock(XmlFacturaSchemaValidator.class)).preparar(9L);
        return enviados[0];
    }

    @Test
    @DisplayName("el XML deja fuera el paquete que no entró en el total")
    void xmlCuadraConElTotal() {
        Pedido vendido = paquete(Constants.PEDIDO_PAGADO, 1000);
        Pedido sinVenta = paquete(Constants.PEDIDO_REVISION_SOBREVENTA, 500);

        assertThat(paquetesEnElXml(1000, List.of(vendido, sinVenta))).containsExactly(vendido);
    }

    @Test
    @DisplayName("un paquete cancelado después de emitir no cambia el comprobante")
    void canceladoDespuesSigueEnElXml() {
        Pedido vendido = paquete(Constants.PEDIDO_PAGADO, 1000);
        Pedido cancelado = paquete(Constants.PEDIDO_CANCELADO, 500);

        assertThat(paquetesEnElXml(1500, List.of(vendido, cancelado))).containsExactly(vendido, cancelado);
    }

    @Test
    @DisplayName("si el total no cuadra con ningún conjunto, no se arma el XML")
    void totalQueNoCuadraNoSeEnvia() {
        List<Pedido> paquetes = List.of(
            paquete(Constants.PEDIDO_PAGADO, 1000),
            paquete(Constants.PEDIDO_CANCELADO, 500));

        assertThatThrownBy(() -> paquetesEnElXml(1200, paquetes))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("cuadran");
    }
}
