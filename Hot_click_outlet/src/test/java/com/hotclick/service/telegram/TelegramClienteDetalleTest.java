package com.hotclick.service.telegram;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.crm.CrmAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Ficha de cliente por Telegram")
class TelegramClienteDetalleTest {

    private static final long CHAT_ID = 777L;
    private static final long CLIENTE = 5L;
    private static final long EMPRESA = 9L;

    private static final Pattern IN_ESTADOS =
        Pattern.compile("estado_pedido IN \\('(.*)'\\)");

    private final TelegramFlujoSupport support = mock(TelegramFlujoSupport.class);
    private final TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private final TelegramVinculacion v = mock(TelegramVinculacion.class);
    private final Usuario c = new Usuario();
    private final TelegramClienteDetalleBuilder builder = new TelegramClienteDetalleBuilder();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(builder, "support", support);
        ReflectionTestUtils.setField(builder, "bot", bot);
        ReflectionTestUtils.setField(builder, "usuarioRepository", usuarioRepository);
        ReflectionTestUtils.setField(builder, "jdbc", jdbc);
        ReflectionTestUtils.setField(builder, "pedidoRepository", mock(com.hotclick.repository.PedidoRepository.class));

        when(v.getChatId()).thenReturn(CHAT_ID);
        c.setNombre("Ana");
        c.setApellidoPaterno("Mora");
        c.setTelefono("00000000");
        when(support.nombreCompleto(c)).thenReturn("Ana Mora");
        when(support.clientePerteneceAEmpresa(CLIENTE, EMPRESA)).thenReturn(true);
        when(usuarioRepository.findById(CLIENTE)).thenReturn(Optional.of(c));
        when(jdbc.queryForMap(anyString(), anyLong(), anyLong()))
            .thenReturn(Map.of("pedidos", 3L, "total", 9000));
        when(jdbc.queryForList(anyString(), anyLong(), anyLong()))
            .thenReturn(List.of());
    }

    private String mensaje() {
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), texto.capture(), anyList());
        return texto.getValue();
    }

    private static Map<String, Object> fila(String nombre, int unidades) {
        Map<String, Object> f = new HashMap<>();
        f.put("nombre_producto", nombre);
        f.put("unidades", unidades);
        return f;
    }

    private static Set<String> estadosDe(String sql) {
        Matcher m = IN_ESTADOS.matcher(sql);
        assertThat(m.find()).as("la consulta filtra por estado_pedido").isTrue();
        Set<String> estados = new LinkedHashSet<>();
        for (String e : m.group(1).split("','")) estados.add(e.trim());
        return estados;
    }

    private ArgumentCaptor<String> sqlDeStats() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForMap(sql.capture(), anyLong(), anyLong());
        return sql;
    }

    private ArgumentCaptor<String> sqlDeCompras() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), anyLong(), anyLong());
        return sql;
    }

    @Test
    void lasDosConsultasUsanLosMismosEstadosQueElCrm() {
        when(jdbc.queryForList(anyString(), anyLong(), anyLong()))
            .thenReturn(List.of(fila("Gar naranja", 2)));

        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        assertThat(estadosDe(sqlDeStats().getValue())).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
        assertThat(estadosDe(sqlDeCompras().getValue())).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
    }

    @Test
    void elFiltroEsPruebaQuedaEnLaMismaLineaDelEstado() {
        when(jdbc.queryForList(anyString(), anyLong(), anyLong()))
            .thenReturn(List.of(fila("Gar naranja", 2)));

        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        for (String sql : List.of(sqlDeStats().getValue(), sqlDeCompras().getValue())) {
            for (String linea : sql.split("\n")) {
                if (linea.contains("estado_pedido IN (")) {
                    assertThat(linea).contains("es_prueba = false");
                }
            }
        }
    }

    @Test
    void onceProductosMuestraDiezYAvisaQueHayMas() {
        List<Map<String, Object>> compras = new ArrayList<>();
        for (int i = 1; i <= 11; i++) compras.add(fila("Producto " + i, i));

        when(jdbc.queryForList(anyString(), anyLong(), anyLong())).thenReturn(compras);
        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        String mensaje = mensaje();
        assertThat(mensaje.split("(?<=\n)• ", -1).length - 1).isEqualTo(10);
        assertThat(mensaje).contains("Producto 1").contains("Producto 10").doesNotContain("Producto 11");
        assertThat(mensaje).contains("y más productos");
    }

    @Test
    void sinComprasMuestraElAviso() {
        when(jdbc.queryForList(anyString(), anyLong(), anyLong())).thenReturn(List.of());
        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        assertThat(mensaje()).contains("Todavía no tiene compras registradas.");
    }

    @Test
    void clienteDeOtroNegocioNoConsultaDatos() {
        when(support.clientePerteneceAEmpresa(CLIENTE, EMPRESA)).thenReturn(false);
        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), texto.capture());
        assertThat(texto.getValue()).isEqualTo("Ese cliente no pertenece a tu negocio.");
        verifyNoInteractions(jdbc, usuarioRepository);
    }

    @Test
    void clienteBorradoRespondeElMismoMensaje() {
        when(usuarioRepository.findById(CLIENTE)).thenReturn(Optional.empty());
        builder.mostrarDetalle(v, EMPRESA, CLIENTE);

        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), texto.capture());
        assertThat(texto.getValue()).isEqualTo("Ese cliente no pertenece a tu negocio.");
        verifyNoInteractions(jdbc);
    }
}
