package com.hotclick.service.copilot;

import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Lo que las herramientas del Copiloto le mandan al modelo no lleva nombres, correos ni teléfonos de compradores. */
@DisplayName("Copilot: los compradores salen como «Cliente N»")
class AiCopilotSinDatosClienteTest {

    private static final Long EMPRESA = 1L;

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final AiCopilotAliasClientes alias = new AiCopilotAliasClientes();
    private final AiCopilotClientesQueries clientes = new AiCopilotClientesQueries();
    private final AiCopilotPedidosQueries pedidos = new AiCopilotPedidosQueries();

    @BeforeEach
    void preparar() {
        ReflectionTestUtils.setField(alias, "jdbc", jdbc);
        ReflectionTestUtils.setField(clientes, "jdbc", jdbc);
        ReflectionTestUtils.setField(clientes, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(clientes, "aliasClientes", alias);
        ReflectionTestUtils.setField(pedidos, "jdbc", jdbc);
        ReflectionTestUtils.setField(pedidos, "aliasClientes", alias);
        // Compradores del negocio 10, 20 y 30: Cliente 1, 2 y 3.
        when(jdbc.queryForList(anyString(), eq(Long.class), eq(EMPRESA), eq(EMPRESA))).thenReturn(List.of(10L, 20L, 30L));
    }

    private static Usuario comprador(long id, String nombre) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre(nombre);
        u.setCorreo(nombre.toLowerCase() + "@example.com");
        u.setTelefono("8888-000" + (id / 10));
        return u;
    }

    private static Map<String, Object> fila(Object... pares) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < pares.length; i += 2) m.put((String) pares[i], pares[i + 1]);
        // Aunque la consulta devolviera un nombre de más, el texto no puede usarlo.
        m.put("nombre_usuario", "Nombre Filtrado");
        return m;
    }

    @Test
    @DisplayName("lista de clientes, ventas por producto y pedidos pendientes usan el mismo alias y ningún dato personal")
    void sinDatosPersonalesYAliasEstable() {
        when(usuarios.findClientesByEmpresa(EMPRESA)).thenReturn(List.of(comprador(30, "Bruno"), comprador(20, "Ana")));
        // La consulta por producto lleva además la fecha de corte como parámetro.
        when(jdbc.queryForList(anyString(), eq(EMPRESA), any(LocalDateTime.class))).thenReturn(
            List.of(fila("nombre_producto", "Taza", "id_cliente", 20L, "veces", 3),
                fila("nombre_producto", "Taza", "id_cliente", null, "veces", 1)));
        when(jdbc.queryForList(anyString(), eq(EMPRESA))).thenAnswer(inv -> {
            return List.of(fila("id_pedido", 7L, "numero_pedido", "ORD-A", "estado_pedido", "PAGADO", "total_pedido", 5000,
                    "id_cliente", 20L),
                fila("id_pedido", 8L, "numero_pedido", "ORD-B", "estado_pedido", "PAGADO", "total_pedido", 900,
                    "id_cliente", null));
        });

        String lista = clientes.getClientesData(EMPRESA);
        String porProducto = clientes.getClientesPorProductoData(EMPRESA);
        String pendientes = pedidos.getPedidosPendientesData(EMPRESA);

        assertThat(lista).contains("Tenés 2 clientes").contains("- Cliente 3").contains("- Cliente 2");
        assertThat(porProducto).contains("Cliente 2 (3 compras)").contains("Cliente sin cuenta (1 compras)");
        assertThat(pendientes).contains("ORD-A (#7) [PAGADO]").contains("— Cliente 2").contains("— Cliente sin cuenta");
        assertThat(lista + porProducto + pendientes)
            .doesNotContain("Ana", "Bruno", "Nombre Filtrado", "@example.com", "8888-", "null");
    }

    @Test
    @DisplayName("ninguna de las consultas pide nombre, correo ni teléfono del comprador")
    void lasConsultasNoPidenDatosPersonales() {
        when(usuarios.findClientesByEmpresa(EMPRESA)).thenReturn(new ArrayList<>());
        when(jdbc.queryForList(anyString(), eq(EMPRESA))).thenReturn(new ArrayList<>());
        clientes.getClientesPorProductoData(EMPRESA);
        pedidos.getPedidosPendientesData(EMPRESA);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), eq(EMPRESA));
        verify(jdbc).queryForList(sql.capture(), eq(EMPRESA), any(LocalDateTime.class));
        assertThat(sql.getAllValues()).hasSize(2).allSatisfy(s ->
            assertThat(s).doesNotContain("u.nombre", "nombre_usuario", "correo", "telefono", "cliente_nombre", "cliente_tel"));
    }
}
