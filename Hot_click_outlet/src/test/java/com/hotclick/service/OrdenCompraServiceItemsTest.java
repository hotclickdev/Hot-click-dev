package com.hotclick.service;

import com.hotclick.dto.OrdenCompraDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.OrdenCompra;
import com.hotclick.model.OrdenCompraItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** agregarItems busca todos los productos de la orden en una sola consulta y aísla por negocio. */
@DisplayName("Orden de compra: los productos de las líneas en una consulta")
class OrdenCompraServiceItemsTest {

    private static final Long EMPRESA = 10L;
    private static final Long EMPRESA_AJENA = 99L;

    private ProductoRepository productos;
    private OrdenCompraService servicio;
    private OrdenCompra orden;

    private OrdenCompraService nuevoServicio(ProductoRepository productos) {
        this.productos = productos;
        var servicio = new OrdenCompraService();
        ReflectionTestUtils.setField(servicio, "productoRepository", productos);
        this.servicio = servicio;
        this.orden = new OrdenCompra();
        return servicio;
    }

    private static Producto producto(long id, Long empresaId) {
        var p = new Producto();
        p.setId(id);
        if (empresaId != null) {
            var e = new Empresa();
            e.setId(empresaId);
            p.setEmpresa(e);
        }
        return p;
    }

    private static OrdenCompraDTO.Item linea(Long productoId, int cantidad, int precio) {
        var item = new OrdenCompraDTO.Item();
        item.setProductoId(productoId);
        item.setCantidad(cantidad);
        item.setPrecioUnitario(precio);
        return item;
    }

    private int agregarItems(List<OrdenCompraDTO.Item> lineas) {
        return (Integer) ReflectionTestUtils.invokeMethod(servicio, "agregarItems", orden, lineas, EMPRESA);
    }

    @Test
    @DisplayName("20 líneas con varios productos: una sola consulta, orden y total intactos")
    void veinteLineasUnaConsulta() {
        nuevoServicio(mock(ProductoRepository.class));
        var p1 = producto(1L, EMPRESA);
        var p2 = producto(2L, EMPRESA);
        var p3 = producto(3L, EMPRESA);
        when(productos.findAllById(anyList())).thenReturn(List.of(p2, p3, p1));

        var lineas = new ArrayList<OrdenCompraDTO.Item>();
        // 20 líneas alternando ids, con repetidos entre sí y cantidades/precios variados.
        long[] ids = {1L, 2L, 3L, 1L, 2L, 3L, 1L, 2L, 3L, 1L, 2L, 3L, 1L, 2L, 3L, 1L, 2L, 3L, 1L, 2L};
        int[] cantidades = {2, 1, 5, 3, 1, 1, 4, 2, 1, 2, 3, 1, 1, 1, 2, 5, 1, 3, 2, 1};
        int[] precios = {1000, 500, 250, 750, 100, 999, 50, 200, 300, 400, 600, 700, 800, 900, 110, 220, 330, 440, 550, 660};
        for (int i = 0; i < 20; i++) {
            lineas.add(linea(ids[i], cantidades[i], precios[i]));
        }

        int total = agregarItems(lineas);

        int totalEsperado = 0;
        for (int i = 0; i < 20; i++) totalEsperado += cantidades[i] * precios[i];
        assertThat(total).isEqualTo(totalEsperado);
        // Orden de las líneas y producto correcto en cada una.
        for (int i = 0; i < 20; i++) {
            OrdenCompraItem item = orden.getItems().get(i);
            assertThat(item.getProducto().getId()).isEqualTo(ids[i]);
            assertThat(item.getCantidad()).isEqualTo(cantidades[i]);
            assertThat(item.getPrecioUnitario()).isEqualTo(precios[i]);
            assertThat(item.getCantidadRecibida()).isZero();
        }
        assertThat(orden.getItems()).hasSize(20);

        ArgumentCaptor<List<Long>> idsPedidos = ArgumentCaptor.forClass(List.class);
        verify(productos, times(1)).findAllById(idsPedidos.capture());
        assertThat(idsPedidos.getValue()).containsExactly(1L, 2L, 3L);
        verify(productos, never()).findByIdAndEmpresaId(any(), any());
    }

    @Test
    @DisplayName("producto repetido en dos líneas: ambas usan el mismo producto y una sola consulta")
    void productoRepetidoUnaConsulta() {
        nuevoServicio(mock(ProductoRepository.class));
        var p7 = producto(7L, EMPRESA);
        when(productos.findAllById(anyList())).thenReturn(List.of(p7));

        int total = agregarItems(List.of(linea(7L, 2, 500), linea(7L, 3, 500)));

        assertThat(total).isEqualTo(2500);
        assertThat(orden.getItems()).hasSize(2);
        assertThat(orden.getItems().get(0).getProducto()).isSameAs(p7);
        assertThat(orden.getItems().get(1).getProducto()).isSameAs(p7);
        ArgumentCaptor<List<Long>> idsPedidos = ArgumentCaptor.forClass(List.class);
        verify(productos, times(1)).findAllById(idsPedidos.capture());
        assertThat(idsPedidos.getValue()).containsExactly(7L);
    }

    @Test
    @DisplayName("id nulo en la línea: mismo 404 y no se llama a la base si no hay ids")
    void idNuloMismo404() {
        nuevoServicio(mock(ProductoRepository.class));

        assertThatThrownBy(() -> agregarItems(List.of(linea(null, 1, 100))))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Producto no encontrado");
        verify(productos, never()).findAllById(any());
        verify(productos, never()).findByIdAndEmpresaId(any(), any());
        assertThat(orden.getItems()).isEmpty();

        // Con ids válidos además del nulo, solo se consultan los no nulos y el 404 es el mismo.
        var p1 = producto(1L, EMPRESA);
        when(productos.findAllById(anyList())).thenReturn(List.of(p1));
        ArgumentCaptor<List<Long>> idsPedidos = ArgumentCaptor.forClass(List.class);
        assertThatThrownBy(() -> agregarItems(List.of(linea(1L, 1, 100), linea(null, 1, 100))))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Producto no encontrado");
        verify(productos, times(1)).findAllById(idsPedidos.capture());
        assertThat(idsPedidos.getValue()).containsExactly(1L);
    }

    @Test
    @DisplayName("id inexistente: mismo 404 que hoy, sin distinguir el motivo")
    void idInexistenteMismo404() {
        nuevoServicio(mock(ProductoRepository.class));
        when(productos.findAllById(anyList())).thenReturn(List.of(producto(1L, EMPRESA)));

        assertThatThrownBy(() -> agregarItems(List.of(linea(404L, 1, 100))))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Producto no encontrado");
        assertThat(orden.getItems()).isEmpty();
        verify(productos, times(1)).findAllById(anyList());
    }

    @Test
    @DisplayName("producto de otro negocio: no pasa el filtro de empresa y da el mismo 404")
    void productoAjenoMismo404() {
        nuevoServicio(mock(ProductoRepository.class));
        when(productos.findAllById(anyList()))
            .thenReturn(List.of(producto(5L, EMPRESA_AJENA), producto(1L, EMPRESA)));

        assertThatThrownBy(() -> agregarItems(List.of(linea(5L, 1, 100))))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Producto no encontrado");
        assertThat(orden.getItems()).isEmpty();

        // El producto propio sí se acepta en la misma consulta (dos llamadas a agregarItems, una consulta cada una).
        int total = agregarItems(List.of(linea(1L, 2, 100)));
        assertThat(total).isEqualTo(200);
        assertThat(orden.getItems().stream().map(i -> i.getProducto().getId()).collect(Collectors.toList()))
            .containsExactly(1L);
        verify(productos, times(2)).findAllById(anyList());
    }

    @Test
    @DisplayName("total que no cabe en int, cantidad no positiva o precio negativo se rechazan")
    void montosInvalidos() {
        nuevoServicio(mock(ProductoRepository.class));
        when(productos.findAllById(anyList())).thenReturn(List.of(producto(1L, EMPRESA)));

        assertThatThrownBy(() -> agregarItems(List.of(linea(1L, 100_000, 100_000))))
            .hasMessageContaining("Monto fuera de rango");
        assertThatThrownBy(() -> agregarItems(List.of(linea(1L, -1, 100))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> agregarItems(List.of(linea(1L, 1, -100))))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
