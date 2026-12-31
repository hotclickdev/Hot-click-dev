package com.hotclick.service.reembolso;

import com.hotclick.model.Empresa;
import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.MovimientoStockRepository.CantidadPorProducto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.stock.StockMovimientoSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

@DisplayName("Reposición de stock: devuelve lo que la venta descontó, una vez y solo en la empresa del pedido")
class ReembolsoStockServiceTest {

    private static final long EMPRESA = 3L;

    private final ProductoRepository productos = mock(ProductoRepository.class);
    private final StockMovimientoSupport soporte = mock(StockMovimientoSupport.class);
    private final MovimientoStockRepository movimientos = mock(MovimientoStockRepository.class);
    private final ReembolsoStockService servicio = new ReembolsoStockService(productos, soporte, movimientos);
    private final Producto normal = producto(5L, EMPRESA, 0);
    private final Producto personalizado = producto(6L, EMPRESA, 0);
    private final Producto ajeno = producto(7L, 99L, 4);

    @BeforeEach
    void armar() {
        personalizado.setEsPersonalizado(true);
        when(soporte.buildMovimiento(any(), anyString(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), any(), any()))
            .thenAnswer(inv -> new MovimientoStock());
        when(productos.findAllByIdsAndEmpresaForUpdate(anyList(), anyLong())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            Long empresa = inv.getArgument(1);
            return Stream.of(normal, personalizado, ajeno)
                .filter(p -> ids.contains(p.getId()) && p.getEmpresa().getId().equals(empresa)).toList();
        });
    }

    @Test
    @DisplayName("Sobreventa: se pidieron 5 y salieron 2, vuelven 2; el personalizado vendido sin stock no suma")
    void devuelveLoDescontado() {
        Pedido pedido = pedido(item(normal, 5), item(personalizado, 1));
        ventas(venta(5L, 2), venta(6L, 0));

        assertThat(servicio.reponerPorCancelacion(this, pedido, "op")).isTrue();

        assertThat(normal.getStockActual()).isEqualTo(2);
        assertThat(personalizado.getStockActual()).isZero();
        assertThat(pedido.getStockRepuestoEn()).isNotNull();
    }

    @Test
    @DisplayName("La segunda llamada, por cancelación o reembolso, no suma otra vez")
    void idempotente() {
        Pedido pedido = pedido(item(normal, 2));
        ventas(venta(5L, 2));

        servicio.reponerPorCancelacion(this, pedido, "op");
        assertThat(servicio.reponerPorCancelacion(this, pedido, "op")).isFalse();
        assertThat(servicio.reponerSiCorresponde(this, pedido, "op")).isFalse();

        assertThat(normal.getStockActual()).isEqualTo(2);
        verify(soporte, times(1)).guardarLote(anyList());
    }

    @Test
    @DisplayName("Un producto de otra empresa no se toca")
    void otraEmpresa() {
        ventas(venta(5L, 1), venta(7L, 3));
        servicio.reponerPorCancelacion(this, pedido(item(normal, 1), item(ajeno, 3)), "op");
        assertThat(normal.getStockActual()).isEqualTo(1);
        assertThat(ajeno.getStockActual()).isEqualTo(4);
    }

    @Test
    @DisplayName("Pedido sin empresa: no repone ni queda marcado como repuesto")
    void sinEmpresa() {
        Pedido pedido = pedido(item(normal, 1));
        pedido.setEmpresa(null);
        assertThat(servicio.reponerPorCancelacion(this, pedido, "op")).isFalse();
        assertThat(pedido.getStockRepuestoEn()).isNull();
        verify(soporte, never()).guardarLote(anyList());
    }

    @Test
    @DisplayName("Pedido viejo sin movimientos de venta: vuelve lo pedido, sin los personalizados")
    void sinRegistroDeVenta() {
        servicio.reponerPorCancelacion(this, pedido(item(normal, 2), item(personalizado, 1)), "op");
        assertThat(normal.getStockActual()).isEqualTo(2);
        assertThat(personalizado.getStockActual()).isZero();
    }

    private void ventas(CantidadPorProducto... filas) {
        when(movimientos.sumarPorProducto(MovimientoStock.VENTA, "PEDIDO", 1L)).thenReturn(List.of(filas));
    }

    private static CantidadPorProducto venta(long productoId, long cantidad) {
        return new CantidadPorProducto() {
            @Override public Long getProductoId() { return productoId; }
            @Override public Long getCantidad() { return cantidad; }
        };
    }

    private static Pedido pedido(PedidoItem... items) {
        Pedido p = new Pedido();
        p.setId(1L);
        p.setNumeroPedido("ORD-1");
        p.setEmpresa(empresa(EMPRESA));
        p.setItems(new ArrayList<>(Arrays.asList(items)));
        p.setStockDescontadoEn(LocalDateTime.now());
        return p;
    }

    private static PedidoItem item(Producto producto, int cantidad) {
        PedidoItem i = new PedidoItem();
        i.setProducto(producto);
        i.setCantidad(cantidad);
        return i;
    }

    private static Producto producto(long id, long empresaId, int stock) {
        Producto p = new Producto();
        p.setId(id);
        p.setEmpresa(empresa(empresaId));
        p.setStockActual(stock);
        p.setStockReservado(0);
        return p;
    }

    private static Empresa empresa(long id) {
        Empresa e = new Empresa();
        e.setId(id);
        return e;
    }

    @Test
    @DisplayName("Producto ya cargado en L1 con @Version vieja: se suelta la copia antes del FOR UPDATE")
    void copiaObsoletaSeSueltaAntesDelForUpdate() {
        EntityManager em = mock(EntityManager.class);
        setField(servicio, "entityManager", em);
        Producto copiaVieja = producto(5L, EMPRESA, 0);
        Producto fresco = producto(5L, EMPRESA, 0);
        when(em.contains(copiaVieja)).thenReturn(true);
        when(productos.findAllByIdsAndEmpresaForUpdate(List.of(5L), EMPRESA)).thenReturn(List.of(fresco));
        ventas(venta(5L, 2));
        try {
            assertThat(servicio.reponerPorCancelacion(this, pedido(item(copiaVieja, 2)), "op")).isTrue();

            var orden = inOrder(em, productos);
            orden.verify(em).detach(copiaVieja);
            orden.verify(productos).findAllByIdsAndEmpresaForUpdate(List.of(5L), EMPRESA);
            verify(em, never()).refresh(any());
            assertThat(fresco.getStockActual()).isEqualTo(2);
            assertThat(copiaVieja.getStockActual()).isZero();
        } finally {
            setField(servicio, "entityManager", null);
        }
    }

    @Test
    @DisplayName("Sin EntityManager (tests viejos): no suelta copias, y sigue reponiendo")
    void sinEntityManagerSigueReponiendo() {
        ventas(venta(5L, 1));

        assertThat(servicio.reponerPorCancelacion(this, pedido(item(normal, 1)), "op")).isTrue();
        assertThat(normal.getStockActual()).isEqualTo(1);
    }
}
