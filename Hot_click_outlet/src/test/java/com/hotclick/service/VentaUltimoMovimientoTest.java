package com.hotclick.service;

import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CarritoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La venta manual marca la referencia del ÚLTIMO movimiento de inventario de cada producto.
 * Debe leerse con la variante paginada (PageRequest.of(0, 1)): un producto con mucha historia
 * no puede cargar miles de filas por venta.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("VentaService — referencia del último movimiento de inventario")
class VentaUltimoMovimientoTest {

    private static final String CORREO = "operador.ficticio@example.test";
    private static final String NUMERO_PEDIDO = "HC-20261228-TEST0001";

    @Mock private PedidoService pedidoService;
    @Mock private com.hotclick.repository.PedidoRepository pedidoRepository;
    @Mock private StockService stockService;
    @Mock private ProductoRepository productoRepository;
    @Mock private BodegaRepository bodegaRepository;
    @Mock private com.hotclick.service.producto.BodegaTenantGuard bodegaTenantGuard;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private CarritoRepository carritoRepository;
    @Mock private MovimientoStockRepository movimientoStockRepository;
    @Mock private EmpresaRepository empresaRepository;

    @InjectMocks private VentaService service;

    private static Producto producto(Long id, String nombre) {
        Empresa empresa = new Empresa();
        empresa.setId(1L);
        Producto p = new Producto();
        p.setId(id);
        p.setNombreProducto(nombre);
        p.setEmpresa(empresa);
        p.setEstado(com.hotclick.utils.Constants.ESTADO_ACTIVO);
        p.setEsUnico(false);
        p.setStockActual(10);
        p.setStockReservado(0);
        p.setPrecioVenta(5000);
        p.setPrecioCompra(3000);
        return p;
    }

    private static VentaRequestDTO.ItemVentaDTO item(Long productoId, int cantidad) {
        VentaRequestDTO.ItemVentaDTO item = new VentaRequestDTO.ItemVentaDTO();
        item.setProductoId(productoId);
        item.setCantidad(cantidad);
        return item;
    }

    private void prepararBase(Producto producto) {
        when(empresaRepository.findById(1L)).thenReturn(Optional.of(new Empresa()));
        when(usuarioRepository.findByCorreo(anyString())).thenReturn(Optional.of(new Usuario()));
        when(bodegaRepository.findByEmpresaIdAndEstadoOrderByFechaCreacionAsc(eq(1L), any()))
            .thenReturn(List.of(new com.hotclick.model.Bodega()));
        when(productoRepository.findEmpresaIdById(producto.getId())).thenReturn(Optional.of(1L));
        when(productoRepository.findByIdForUpdate(producto.getId())).thenReturn(Optional.of(producto));
        when(pedidoService.crearPedido(any(Pedido.class))).thenAnswer(inv -> {
            Pedido pedido = inv.getArgument(0);
            pedido.setNumeroPedido(NUMERO_PEDIDO);
            return pedido;
        });
    }

    @Test
    @DisplayName("Con movimientos: el último recibe la referencia y NUNCA se llama la variante que devuelve la lista completa")
    void conMovimientos_usaLaVariantePaginada() {
        Producto producto = producto(7L, "Taza azul");
        prepararBase(producto);
        MovimientoStock ultimo = new MovimientoStock();
        when(movimientoStockRepository.findByProductoIdOrderByFechaMovimientoDesc(eq(7L), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(ultimo)));

        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setItems(List.of(item(7L, 1)));

        service.crearVenta(dto, CORREO, 1L);

        ArgumentCaptor<Pageable> paginas = ArgumentCaptor.forClass(Pageable.class);
        verify(movimientoStockRepository)
            .findByProductoIdOrderByFechaMovimientoDesc(eq(7L), paginas.capture());
        assertThat(paginas.getValue().getPageNumber()).isZero();
        assertThat(paginas.getValue().getPageSize()).isEqualTo(1);
        verify(movimientoStockRepository, never())
            .findByProductoIdOrderByFechaMovimientoDesc(anyLong());
        assertThat(ultimo.getReferencia()).isEqualTo(NUMERO_PEDIDO);
        verify(movimientoStockRepository).save(ultimo);
    }

    @Test
    @DisplayName("Sin movimientos: no guarda nada y la venta se completa igual")
    void sinMovimientos_noGuardaNada() {
        Producto producto = producto(9L, "Libreta");
        prepararBase(producto);
        when(movimientoStockRepository.findByProductoIdOrderByFechaMovimientoDesc(eq(9L), any(Pageable.class)))
            .thenReturn(Page.empty());

        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setItems(List.of(item(9L, 1)));

        Pedido pedido = service.crearVenta(dto, CORREO, 1L);

        verify(movimientoStockRepository, never()).save(any(MovimientoStock.class));
        verify(movimientoStockRepository, never())
            .findByProductoIdOrderByFechaMovimientoDesc(anyLong());
        assertThat(pedido.getNumeroPedido()).isEqualTo(NUMERO_PEDIDO);
    }

    @Test
    @DisplayName("Dos productos: cada uno paga una consulta de 1 fila y cada último movimiento recibe la referencia")
    void dosProductos_unaConsultaPaginadaPorProducto() {
        Producto uno = producto(3L, "Llavero");
        Producto dos = producto(5L, "Collar");
        prepararBase(uno);
        prepararBase(dos);
        MovimientoStock ultimoUno = new MovimientoStock();
        MovimientoStock ultimoDos = new MovimientoStock();
        when(movimientoStockRepository.findByProductoIdOrderByFechaMovimientoDesc(eq(3L), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(ultimoUno)));
        when(movimientoStockRepository.findByProductoIdOrderByFechaMovimientoDesc(eq(5L), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(ultimoDos)));

        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setItems(List.of(item(3L, 1), item(5L, 2)));

        service.crearVenta(dto, CORREO, 1L);

        ArgumentCaptor<Pageable> paginas = ArgumentCaptor.forClass(Pageable.class);
        verify(movimientoStockRepository)
            .findByProductoIdOrderByFechaMovimientoDesc(eq(3L), paginas.capture());
        verify(movimientoStockRepository)
            .findByProductoIdOrderByFechaMovimientoDesc(eq(5L), paginas.capture());
        assertThat(paginas.getAllValues())
            .allSatisfy(p -> assertThat(p.getPageSize()).isEqualTo(1));
        verify(movimientoStockRepository, never())
            .findByProductoIdOrderByFechaMovimientoDesc(anyLong());
        assertThat(ultimoUno.getReferencia()).isEqualTo(NUMERO_PEDIDO);
        assertThat(ultimoDos.getReferencia()).isEqualTo(NUMERO_PEDIDO);
        verify(movimientoStockRepository).save(ultimoUno);
        verify(movimientoStockRepository).save(ultimoDos);
        verify(productoRepository).findAllByIdsAndEmpresaForUpdate(anyList(), eq(1L));
    }
}
