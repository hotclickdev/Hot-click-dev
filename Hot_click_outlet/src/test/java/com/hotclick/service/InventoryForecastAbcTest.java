package com.hotclick.service;

import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/**
 * Análisis ABC del inventario: clasificación por acumulado ANTES del producto
 * y una sola consulta agrupada por producto para todo el negocio.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ABC | clasificación correcta + 1 consulta por negocio")
class InventoryForecastAbcTest {

    @Mock ProductoRepository productoRepository;

    /** JdbcTemplate simulado: devuelve filas fijas y cuenta las consultas. */
    static class JdbcSimulado extends JdbcTemplate {
        List<Map<String, Object>> filas = new ArrayList<>();
        int consultas;

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            consultas++;
            return filas;
        }
    }

    JdbcSimulado jdbc = new JdbcSimulado();
    InventoryForecastService service;

    @BeforeEach
    void setup() {
        service = new InventoryForecastService();
        ReflectionTestUtils.setField(service, "productoRepository", productoRepository);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
    }

    private Producto producto(long id) {
        Producto p = new Producto();
        p.setId(id);
        return p;
    }

    private Map<String, Object> fila(long productoId, double ingresos, double unidades, LocalDateTime ultimaVenta) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("producto_id", productoId);
        m.put("ingresos", ingresos);
        m.put("unidades", unidades);
        m.put("ultima_venta", ultimaVenta);
        return m;
    }

    @SuppressWarnings("unchecked")
    private List<Producto> guardados() {
        ArgumentCaptor<List<Producto>> captor = ArgumentCaptor.forClass(List.class);
        verify(productoRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Un solo producto con ventas queda en A")
    void unicoProductoConVentas_quedaEnA() {
        jdbc.filas.add(fila(1L, 100, 10, LocalDateTime.now()));
        when(producto(1L));

        service.actualizarAnalisisEmpresa(7L);

        Producto p = guardados().get(0);
        assertThat(p.getClasificacionAbc()).isEqualTo("A");
        assertThat(p.getDemandaDiariaAvg()).isEqualByComparingTo(BigDecimal.valueOf(10.0 / 30).setScale(2, java.math.RoundingMode.HALF_UP));
        assertThat(p.getFechaUltimaVenta()).isNotNull();
    }

    @Test
    @DisplayName("Producto que concentra 95% de ingresos queda en A; el resto en C")
    void productoQueConcentra95_quedaEnA() {
        jdbc.filas.add(fila(1L, 95, 5, null));
        jdbc.filas.add(fila(2L, 5, 1, null));
        when(producto(1L), producto(2L));

        service.actualizarAnalisisEmpresa(7L);

        List<Producto> gs = guardados();
        assertThat(gs.get(0).getId()).isEqualTo(1L);
        assertThat(gs.get(0).getClasificacionAbc()).isEqualTo("A");
        assertThat(gs.get(1).getClasificacionAbc()).isEqualTo("C");
    }

    @Test
    @DisplayName("Reparto parejo entre 5 productos: A, A, A, A, B (acumulado antes del producto)")
    void repartoParejo_usaAcumuladoAntes() {
        for (long i = 1; i <= 5; i++) jdbc.filas.add(fila(i, 20, 2, null));
        when(producto(1L), producto(2L), producto(3L), producto(4L), producto(5L));

        service.actualizarAnalisisEmpresa(7L);

        List<Producto> gs = guardados();
        assertThat(gs.stream().map(Producto::getClasificacionAbc))
            .containsExactly("A", "A", "A", "A", "B");
    }

    @Test
    @DisplayName("Producto sin ventas: demanda 0, clase C y su última venta guardada no se borra")
    void sinVentas_demandaCero_yUltimaVentaSeConserva() {
        LocalDateTime anterior = LocalDateTime.now().minusDays(45);
        jdbc.filas.add(fila(2L, 50, 3, null)); // solo el producto 2 vendió
        Producto sinVentas = producto(1L);
        sinVentas.setFechaUltimaVenta(anterior);
        when(sinVentas, producto(2L));

        service.actualizarAnalisisEmpresa(7L);

        List<Producto> gs = guardados();
        Producto p1 = gs.stream().filter(p -> p.getId() == 1L).findFirst().orElseThrow();
        assertThat(p1.getClasificacionAbc()).isEqualTo("C");
        assertThat(p1.getDemandaDiariaAvg()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(p1.getFechaUltimaVenta()).isEqualTo(anterior);
    }

    @Test
    @DisplayName("200 productos se analizan con UNA sola consulta de ventas")
    void doscientosProductos_unaSolaConsulta() {
        List<Producto> productos = new ArrayList<>();
        for (long i = 1; i <= 200; i++) {
            productos.add(producto(i));
            jdbc.filas.add(fila(i, 1, 1, null));
        }
        org.mockito.Mockito.when(productoRepository.findActivosByEmpresaId(7L)).thenReturn(productos);

        service.actualizarAnalisisEmpresa(7L);

        assertThat(jdbc.consultas).isEqualTo(1);
        assertThat(guardados()).hasSize(200);
    }

    @Test
    @DisplayName("Empates de ingresos: el orden queda determinado por id")
    void empate_ordenPorId() {
        jdbc.filas.add(fila(9L, 50, 1, null));
        jdbc.filas.add(fila(3L, 50, 1, null));
        when(producto(9L), producto(3L));

        service.actualizarAnalisisEmpresa(7L);

        List<Producto> gs = guardados();
        assertThat(gs.get(0).getId()).isEqualTo(3L);
        assertThat(gs.get(1).getId()).isEqualTo(9L);
    }

    private void when(Producto... lista) {
        org.mockito.Mockito.when(productoRepository.findActivosByEmpresaId(7L)).thenReturn(List.of(lista));
    }
}
