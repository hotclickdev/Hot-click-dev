package com.hotclick.service.telegram;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.AiCopilotService;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.TelegramFlujoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Sugerencias por Telegram: solo compras pagadas (estados de CrmAdminService.ESTADOS_PAGADOS,
 * es_prueba = false), NOT EXISTS en vez de NOT IN, precio con oferta vigente y «a cotizar»
 * en personalizados; y paginación de la lista de clientes que cae a la última página existente.
 * Datos ficticios.
 */
class TelegramClientesSugerenciasTest {

    static final long CHAT = 555000111L;
    static final long EMPRESA = 9L;

    private TelegramFlujoClientesHandler h;
    private TelegramFlujoSupport support;
    private TelegramFlujoService flujo;
    private TelegramClienteBotService bot;
    private UsuarioRepository usuarios;
    private AiCopilotService ia;
    private JdbcTemplate jdbc;
    private TelegramClienteDetalleBuilder detalle;

    private static void set(Object target, String campo, Object valor) {
        ReflectionTestUtils.setField(target, campo, valor);
    }

    private static TelegramVinculacion vinculacion() {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setChatId(CHAT);
        return v;
    }

    private static Map<String, Object> fila(Object venta, Object oferta, Object enOferta,
                                            Object esPersonalizado, Object modo) {
        Map<String, Object> f = new HashMap<>();
        f.put("nombre_producto", "Producto Fict");
        f.put("precio_venta", venta);
        f.put("precio_oferta", oferta);
        f.put("en_oferta", enOferta);
        f.put("es_personalizado", esPersonalizado);
        f.put("modo_precio_personalizado", modo);
        return f;
    }

    private static String colones(Object monto) {
        long valor = monto instanceof Number n ? n.longValue() : 0;
        return String.format("₡%,d", valor);
    }

    @BeforeEach
    void preparar() {
        h = new TelegramFlujoClientesHandler();
        support = mock(TelegramFlujoSupport.class);
        flujo = mock(TelegramFlujoService.class);
        bot = mock(TelegramClienteBotService.class);
        usuarios = mock(UsuarioRepository.class);
        ia = mock(AiCopilotService.class);
        jdbc = mock(JdbcTemplate.class);
        detalle = mock(TelegramClienteDetalleBuilder.class);
        set(h, "support", support);
        set(h, "flujo", flujo);
        set(h, "bot", bot);
        set(h, "usuarioRepository", usuarios);
        set(h, "aiCopilotService", ia);
        set(h, "jdbc", jdbc);
        set(h, "detalleBuilder", detalle);
        when(support.denegarSiNoGestiona(any(), anyLong())).thenReturn(false);
        when(support.clientePerteneceAEmpresa(anyLong(), anyLong())).thenReturn(true);
    }

    private String mensajeFallback() {
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(bot, atLeastOnce()).enviarMensaje(eq(CHAT), texto.capture());
        return texto.getAllValues().stream().reduce("", (a, b) -> a + "\n" + b);
    }

    // ═══ texto de la consulta ════════════════════════════════════════════════════════

    @Test
    void consulta_soloPedidosPagados_conNotExists_ySinVendidos() {
        when(ia.crossSellCliente(EMPRESA, 5L)).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        h.ejecutarCrossSell(CHAT, EMPRESA, 5L);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), any(Object[].class));
        assertThat(sql.getValue())
            .contains("'PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION',"
                + "'ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO'")
            .contains("es_prueba = false")
            .contains("NOT EXISTS")
            .contains("vendido = FALSE")
            .doesNotContain("NOT IN");
    }

    // ═══ oferta encendida ═════════════════════════════════════════════════════════════

    @Test
    void ofertaEncendida_muestraPrecioVenta_yPrecioOferta() {
        when(ia.crossSellCliente(EMPRESA, 5L)).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(fila(7000, 5000, true, false, null)));

        h.ejecutarCrossSell(CHAT, EMPRESA, 5L);

        String mensaje = mensajeFallback();
        assertThat(mensaje).contains("Producto Fict").contains(colones(7000)).contains(colones(5000))
            .contains("antes").contains("podrías ofrecerle");
    }

    // ═══ oferta apagada ═══════════════════════════════════════════════════════════════

    @Test
    void ofertaApagada_oNoMenorQueVenta_soloPrecioVenta() {
        when(ia.crossSellCliente(EMPRESA, 5L)).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            fila(7000, 5000, false, false, null),
            fila(7000, 8000, true, false, null),
            fila(7000, null, true, false, null)));

        h.ejecutarCrossSell(CHAT, EMPRESA, 5L);

        assertThat(mensajeFallback()).contains(colones(7000)).doesNotContain("antes")
            .doesNotContain(colones(5000)).doesNotContain(colones(8000));
    }

    // ═══ a cotizar ════════════════════════════════════════════════════════════════════

    @Test
    void personalizadoCotizacion_diceACotizar_yNoElRelleno() {
        when(ia.crossSellCliente(EMPRESA, 5L)).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(fila(1, null, false, true, "COTIZACION")));

        h.ejecutarCrossSell(CHAT, EMPRESA, 5L);

        assertThat(mensajeFallback()).contains("Producto Fict — a cotizar").doesNotContain("₡1");
    }

    // ═══ sin resultados ═══════════════════════════════════════════════════════════════

    @Test
    void sinResultados_avisaQueNoHayProductosRelacionados() {
        when(ia.crossSellCliente(EMPRESA, 5L)).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        h.ejecutarCrossSell(CHAT, EMPRESA, 5L);

        assertThat(mensajeFallback()).contains("no encontré productos relacionados");
    }

    // ═══ página fuera de rango ════════════════════════════════════════════════════════

    @SuppressWarnings("unchecked")
    @Test
    void paginaFueraDeRango_muestraLaUltimaPaginaQueExiste() {
        List<Usuario> clientes = new ArrayList<>();
        for (long id = 1; id <= 9; id++) {
            Usuario u = new Usuario();
            u.setId(id);
            u.setNombre("Cliente Fict " + id);
            clientes.add(u);
        }
        when(usuarios.findClientesByEmpresa(EMPRESA)).thenReturn(clientes);
        when(support.nombreCompleto(any())).thenAnswer(inv -> ((Usuario) inv.getArgument(0)).getNombre());

        h.callback(vinculacion(), EMPRESA, "pg:50");

        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<List<List<Map<String, Object>>>> teclado = ArgumentCaptor.forClass((Class) List.class);
        verify(bot).enviarMensaje(eq(CHAT), texto.capture(), teclado.capture());
        assertThat(texto.getValue()).contains("(9)");

        List<String> botones = teclado.getValue().stream().flatMap(List::stream)
            .map(b -> String.valueOf(b.get("callback_data"))).toList();
        assertThat(botones).as("segunda página real: 1 cliente + Anterior + Menú").hasSize(3)
            .containsExactlyInAnyOrder("cli:v:9", "cli:pg:0", "menu").doesNotContain("cli:pg:51");
    }

    // ═══ permiso negado y número inválido ═════════════════════════════════════════════

    @Test
    void permisoNegado_noConsultaNada() {
        when(support.denegarSiNoGestiona(any(), anyLong())).thenReturn(true);
        TelegramVinculacion v = vinculacion();

        h.callback(v, EMPRESA, "pg:0");
        h.callback(v, EMPRESA, "v:5");
        h.callback(v, EMPRESA, "ia:5");

        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
        verify(usuarios, never()).findClientesByEmpresa(anyLong());
        verify(detalle, never()).mostrarDetalle(any(), anyLong(), any());
        verify(flujo, never()).sugerirCrossSellAsync(anyLong(), anyLong(), anyLong());
        verify(bot, never()).enviarMensaje(anyLong(), anyString());
    }

    @Test
    void clienteSinNumeroValido_noConsultaNada() {
        TelegramVinculacion v = vinculacion();

        h.callback(v, EMPRESA, "v:abc");
        h.callback(v, EMPRESA, "v:");
        h.callback(v, EMPRESA, "ia:abc");
        h.callback(v, EMPRESA, "ia:");

        verify(detalle, never()).mostrarDetalle(any(), anyLong(), any());
        verify(flujo, never()).sugerirCrossSellAsync(anyLong(), anyLong(), anyLong());
        verify(support, never()).clientePerteneceAEmpresa(anyLong(), anyLong());
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
        verify(usuarios, never()).findClientesByEmpresa(anyLong());
        verify(bot, never()).enviarMensaje(anyLong(), anyString());
    }
}
