package com.hotclick.service.payment;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.security.TenantContext;
import com.hotclick.service.envio.EnvioPropio;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Envío propio del negocio: la tarifa la fija el negocio en su bodega y se calcula en el servidor. Nunca se confía en
 * el monto del cliente ni se acepta el método si la bodega no lo tiene activado (sería envío gratis a ciegas).
 */
@DisplayName("Envío propio del negocio | tarifa de la bodega, validación y total")
class EnvioPropioNegocioTest {

    private static final String PROPIO = "ENVIO_PROPIO_NEGOCIO";
    private static final String GAM = "ENVIO_NORMAL_GAM";

    @AfterEach void limpiar() { TenantContext.clear(); }

    private final Map<Long, Producto> productos = new HashMap<>();
    private final List<PaymentCheckoutRequest.ItemDTO> items = new ArrayList<>();
    private long siguienteId = 5000L;

    private static Empresa empresa(long id) { Empresa e = new Empresa(); e.setId(id); e.setNombreEmpresa("N" + id); return e; }

    private static Bodega bodega(long id, Empresa e, boolean propio, int tarifa) {
        Bodega b = new Bodega(); b.setId(id); b.setEmpresa(e); b.setPermiteRetiroCliente(false);
        b.setEnvioPropio(propio); b.setEnvioPropioTarifaCrc(tarifa);
        return b;
    }

    private void producto(Empresa e, Bodega propia) {
        Producto p = new Producto(); p.setId(siguienteId); p.setNombreProducto("P" + siguienteId);
        p.setPrecioVenta(10_000); p.setPrecioCompra(5_000); p.setEmpresa(e); p.setBodega(propia);
        productos.put(siguienteId, p);
        PaymentCheckoutRequest.ItemDTO item = new PaymentCheckoutRequest.ItemDTO();
        item.setProductoId(siguienteId++); item.setCantidad(1);
        items.add(item);
    }

    private PaymentCheckoutRequest req(String metodo) {
        PaymentCheckoutRequest r = new PaymentCheckoutRequest();
        r.setItems(items); r.setMetodoEnvio(metodo); r.setProvider("ONVO");
        r.setProvincia("San José"); r.setCanton("Escazú");
        return r;
    }

    private static CheckoutGrupoFactory factory() {
        OrderPricingService pricing = new OrderPricingService();
        CheckoutOrderFactory orders = mock(CheckoutOrderFactory.class);
        when(orders.crearSubpedido(any(), anyInt(), anyInt(), any(), any(), any(), any(), any(), any(), any()))
            .thenAnswer(inv -> {
                OrderPricingResult r = inv.getArgument(0);
                Pedido p = new Pedido();
                p.setCostoEnvio(r.costoEnvio()); p.setTotalPedido(r.total());
                p.setBodega(inv.getArgument(5)); p.setMetodoEnvio(inv.getArgument(6));
                return p;
            });
        return new CheckoutGrupoFactory(new CheckoutValidator(), new CheckoutPaquetesPlanner(), pricing, orders);
    }

    private CheckoutGrupoFactory.Grupo crear(PaymentCheckoutRequest r) {
        return factory().crear(r, new StockReservationResult(0, 0, productos), null, "ONVO", null, "PENDIENTE");
    }

    @Test
    @DisplayName("Envío propio con tarifa ₡3.500: el pedido y el cobro llevan ₡3.500 (no la tarifa de HotClick)")
    void tarifaDeLaBodega() {
        Empresa a = empresa(91L);
        producto(a, bodega(911L, a, true, 3500));
        CheckoutGrupoFactory.Grupo g = crear(req(PROPIO));
        assertThat(g.subpedidos()).hasSize(1);
        assertThat(g.subpedidos().get(0).pricing().costoEnvio()).isEqualTo(3500);
        assertThat(g.subpedidos().get(0).pedido().getMetodoEnvio()).isEqualTo(PROPIO);
        assertThat(g.totalCobro()).isEqualTo(10_000 + 3500);
    }

    @Test
    @DisplayName("Envío propio gratis (tarifa 0): costo 0 y total = productos")
    void envioGratis() {
        Empresa a = empresa(92L);
        producto(a, bodega(921L, a, true, 0));
        CheckoutGrupoFactory.Grupo g = crear(req(PROPIO));
        assertThat(g.subpedidos().get(0).pricing().costoEnvio()).isZero();
        assertThat(g.totalCobro()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("La bodega sin envío propio rechaza el método (409) antes de cobrar: no hay envío gratis a ciegas")
    void bodegaSinEnvioPropioRechaza() {
        Empresa a = empresa(93L);
        producto(a, bodega(931L, a, false, 0));
        assertThatThrownBy(() -> crear(req(PROPIO))).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("elegí otro método de envío");
    }

    @Test
    @DisplayName("Tarifa guardada con envío propio apagado no se cobra (queda en 0 si se forzara el cálculo)")
    void tarifaIgnoradaSiEstaApagado() {
        assertThat(EnvioPropio.tarifa(bodega(1L, empresa(1L), false, 9000))).isZero();
        assertThat(EnvioPropio.tarifa(null)).isZero();
        assertThat(EnvioPropio.tarifa(bodega(1L, empresa(1L), true, 9000))).isEqualTo(9000);
    }

    @Test
    @DisplayName("Dos bodegas del mismo negocio con envío propio pagan un solo viaje (el más caro)")
    void dosBodegasPropioUnViaje() {
        Empresa a = empresa(94L);
        producto(a, bodega(941L, a, true, 2000));
        producto(a, bodega(942L, a, true, 3000));
        CheckoutGrupoFactory.Grupo g = crear(req(PROPIO));
        assertThat(g.subpedidos()).extracting(s -> s.pricing().costoEnvio()).containsExactly(3000, 0);
        assertThat(g.totalCobro()).isEqualTo(20_000 + 3000);
    }

    @Test
    @DisplayName("Envío propio y envío de HotClick del mismo negocio no se mezclan: cada uno cobra lo suyo")
    void propioNoSeMezclaConElDeHotClick() {
        Empresa a = empresa(95L);
        Bodega conPropio = bodega(951L, a, true, 1500);
        Bodega sinPropio = bodega(952L, a, false, 0);
        producto(a, conPropio);
        producto(a, sinPropio);
        PaymentCheckoutRequest r = req(GAM);
        PaymentCheckoutRequest.EnvioPaqueteDTO e1 = new PaymentCheckoutRequest.EnvioPaqueteDTO();
        e1.setBodegaId(951L); e1.setMetodoEnvio(PROPIO);
        PaymentCheckoutRequest.EnvioPaqueteDTO e2 = new PaymentCheckoutRequest.EnvioPaqueteDTO();
        e2.setBodegaId(952L); e2.setMetodoEnvio(GAM);
        r.setEnvios(List.of(e1, e2));
        CheckoutGrupoFactory.Grupo g = crear(r);
        assertThat(g.subpedidos()).extracting(s -> s.pricing().costoEnvio()).containsExactly(1500, 4000);
        assertThat(g.totalCobro()).isEqualTo(20_000 + 1500 + 4000);
    }

    @Test
    @DisplayName("El método propio está en la lista del checkout y no cuesta nada en la tabla de HotClick")
    void metodoEnListaYSinTarifaDeHotClick() {
        assertThat(CheckoutValidator.METODOS_ENVIO_CHECKOUT).contains(PROPIO);
        assertThat(new OrderPricingService().calcularCostoEnvio(PROPIO)).isZero();
    }

    @Test
    @DisplayName("Pedido de envío propio se reconoce como entrega propia; el de HotClick no")
    void reconocePedidoPropio() {
        Pedido p = new Pedido();
        p.setMetodoEnvio(PROPIO);
        assertThat(EnvioPropio.esEntregaPropia(p)).isTrue();
        p.setMetodoEnvio(GAM);
        assertThat(EnvioPropio.esEntregaPropia(p)).isFalse();
        assertThat(EnvioPropio.esEntregaPropia(null)).isFalse();
    }

    @Test
    @DisplayName("Tarifa del formulario: vacío = 0, entero válido, y rechaza negativos, decimales y topes")
    void parsearTarifa() {
        assertThat(EnvioPropio.parsearTarifa(null)).isZero();
        assertThat(EnvioPropio.parsearTarifa("  ")).isZero();
        assertThat(EnvioPropio.parsearTarifa(" 2500 ")).isEqualTo(2500);
        assertThat(EnvioPropio.parsearTarifa("100000")).isEqualTo(100_000);
        assertThatThrownBy(() -> EnvioPropio.parsearTarifa("-1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EnvioPropio.parsearTarifa("100001")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EnvioPropio.parsearTarifa("12,5")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EnvioPropio.parsearTarifa("abc")).isInstanceOf(IllegalArgumentException.class);
    }
}
