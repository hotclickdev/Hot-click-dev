package com.hotclick.service.telegram;

import com.hotclick.dto.TelegramFlujoEstado;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.scheduler.TelegramInventarioScheduler;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.security.RateLimiter;
import com.hotclick.security.VisibilidadEmpleado;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.TelegramFlujoService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.sse.StockCambioEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/** El ajuste «qué ve el equipo» vale también en el bot: existencias y utilidad. */
@DisplayName("Telegram: respeta lo que el dueño ocultó al equipo")
class TelegramVisibilidadEmpleadoTest {

    private static final long EMPRESA = 3L, DUENO = 5L, ADMIN = 6L, CHAT_DUENO = 50L, CHAT_ADMIN = 60L;

    private final MiembroEmpresaRepository miembros = mock(MiembroEmpresaRepository.class);
    private final TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
    private final TelegramEmpresaContextService contexto = mock(TelegramEmpresaContextService.class);
    private final TelegramVinculacionRepository vinculaciones = mock(TelegramVinculacionRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EmpresaRepository empresas = mock(EmpresaRepository.class);
    private final Empresa empresa = new Empresa();
    private final TelegramFlujoSupport soporte = new TelegramFlujoSupport();
    private final TelegramDatosQueryService datos = new TelegramDatosQueryService();

    @BeforeEach
    void setUp() {
        empresa.setId(EMPRESA);
        empresa.setPlanSaas("PYME");
        when(empresas.findByIdWithPlan(EMPRESA)).thenReturn(Optional.of(empresa));
        rol(DUENO, "PROPIETARIO");
        rol(ADMIN, "ADMIN");
        when(contexto.empresaValidada(any())).thenReturn(EMPRESA);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
            "id_producto", 9L, "nombre_producto", "Gorra", "stock_actual", 7, "minimo", 10)));

        ReflectionTestUtils.setField(soporte, "bot", bot);
        ReflectionTestUtils.setField(soporte, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(soporte, "vinculacionRepository", vinculaciones);
        ReflectionTestUtils.setField(soporte, "visibilidadEmpleado", new VisibilidadEmpleado(
            mock(CompanyScope.class), mock(PropietarioGuard.class), empresas));
        ReflectionTestUtils.setField(datos, "jdbc", jdbc);
        ReflectionTestUtils.setField(datos, "bot", bot);
        ReflectionTestUtils.setField(datos, "empresaContext", contexto);
        ReflectionTestUtils.setField(datos, "flujoSupport", soporte);
    }

    private void rol(long usuarioId, String rol) {
        MiembroEmpresa m = new MiembroEmpresa();
        m.setRolEnEmpresa(rol);
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(usuarioId, EMPRESA, 1)).thenReturn(Optional.of(m));
    }

    private TelegramVinculacion chat(long usuarioId, long chatId) {
        Usuario u = new Usuario();
        u.setId(usuarioId);
        TelegramVinculacion v = new TelegramVinculacion();
        v.setUsuario(u);
        v.setChatId(chatId);
        v.setEmpresaActivaId(EMPRESA);
        return v;
    }

    private String enviado() {
        return mockingDetails(bot).getInvocations().stream()
            .map(i -> Arrays.deepToString(i.getArguments()))
            .collect(Collectors.joining("\n"));
    }

    private TelegramStockCheckService chequeo() {
        TelegramStockCheckService s = new TelegramStockCheckService();
        ReflectionTestUtils.setField(s, "jdbc", jdbc);
        ReflectionTestUtils.setField(s, "bot", bot);
        ReflectionTestUtils.setField(s, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(s, "vinculacionRepository", vinculaciones);
        ReflectionTestUtils.setField(s, "empresaContext", contexto);
        ReflectionTestUtils.setField(s, "datosQuery", datos);
        ReflectionTestUtils.setField(s, "flujoSupport", soporte);
        return s;
    }

    @Test
    @DisplayName("inventario: con existencias ocultas el equipo no ve cantidades ni puede modificarlas")
    void inventarioOculto() {
        empresa.setEmpleadoVeExistencias(false);

        datos.mostrarInventario(chat(ADMIN, CHAT_ADMIN));

        assertThat(enviado()).contains(TelegramFlujoSupport.SIN_PERMISO_EXISTENCIAS)
            .doesNotContain("Gorra", "Agotados", "inv:mod");
    }

    @Test
    @DisplayName("inventario: el dueño lo sigue viendo, y el equipo también si no se ocultó")
    void inventarioVisible() {
        datos.mostrarInventario(chat(ADMIN, CHAT_ADMIN));
        empresa.setEmpleadoVeExistencias(false);
        datos.mostrarInventario(chat(DUENO, CHAT_DUENO));

        assertThat(enviado()).contains("Gorra", "inv:mod")
            .doesNotContain(TelegramFlujoSupport.SIN_PERMISO_EXISTENCIAS);
    }

    @Test
    @DisplayName("ajuste de unidades: un ADMIN de equipo con existencias ocultas no ve el stock ni entra")
    void ajusteOculto() {
        empresa.setEmpleadoVeExistencias(false);
        TelegramVinculacion v = chat(ADMIN, CHAT_ADMIN);

        chequeo().iniciarAjuste(v, "9");
        chequeo().mostrarListaModificar(v, 0);

        assertThat(v.getContexto()).isNull();
        assertThat(enviado()).contains(TelegramFlujoSupport.SIN_PERMISO_EXISTENCIAS)
            .doesNotContain("Gorra", "el sistema dice");
    }

    private String confirmarVenta(TelegramVinculacion v) {
        TelegramFlujoService flujo = mock(TelegramFlujoService.class);
        when(flujo.crearVentaTx(any(), any(), any())).thenReturn(mock(Pedido.class));
        TelegramFlujoVentaConfirmHelper confirmacion = new TelegramFlujoVentaConfirmHelper();
        ReflectionTestUtils.setField(confirmacion, "support", soporte);
        ReflectionTestUtils.setField(confirmacion, "flujo", flujo);
        ReflectionTestUtils.setField(confirmacion, "bot", bot);
        ReflectionTestUtils.setField(confirmacion, "usuarioRepository", mock(UsuarioRepository.class));
        ReflectionTestUtils.setField(confirmacion, "catalog", mock(TelegramFlujoVentaCatalogHelper.class));
        TelegramFlujoEstado venta = TelegramFlujoEstado.nuevaVenta(LocalDateTime.now());
        venta.getItemsSeguro().add(new TelegramFlujoEstado.ItemBorrador(9L, 1));
        confirmacion.confirmarVenta(v, EMPRESA, venta);
        return enviado();
    }

    @Test
    @DisplayName("venta: con costos ocultos el equipo no ve la utilidad")
    void ventaSinUtilidad() {
        empresa.setEmpleadoVeCostos(false);

        assertThat(confirmarVenta(chat(ADMIN, CHAT_ADMIN))).contains("registrada").doesNotContain("Utilidad");
    }

    @Test
    @DisplayName("venta: el dueño sigue viendo la utilidad")
    void ventaDuenoVeUtilidad() {
        empresa.setEmpleadoVeCostos(false);

        assertThat(confirmarVenta(chat(DUENO, CHAT_DUENO))).contains("Utilidad");
    }

    @Test
    @DisplayName("chequeo semanal: no le llega a quien no puede ver existencias")
    void chequeoSemanal() {
        empresa.setEmpleadoVeExistencias(false);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("hot_click_usuario_tb"),
                org.mockito.ArgumentMatchers.eq(Integer.class), any(Object[].class)))
            .thenReturn(com.hotclick.utils.Constants.ESTADO_ACTIVO);
        TelegramInventarioScheduler scheduler =
            new TelegramInventarioScheduler(vinculaciones, miembros, bot, jdbc, soporte);

        assertThat(scheduler.enviarChequeoA(chat(ADMIN, CHAT_ADMIN))).isFalse();
        assertThat(scheduler.enviarChequeoA(chat(DUENO, CHAT_DUENO))).isTrue();
    }

    @Test
    @DisplayName("aviso de stock bajo: solo a quien puede ver existencias")
    void avisoStockBajo() {
        empresa.setEmpleadoVeExistencias(false);
        when(bot.isConfigured()).thenReturn(true);
        when(vinculaciones.findActivasPorEmpresa(EMPRESA))
            .thenReturn(List.of(chat(DUENO, CHAT_DUENO), chat(ADMIN, CHAT_ADMIN)));
        RateLimiter limite = mock(RateLimiter.class);
        when(limite.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        TelegramNotificacionClienteService avisos = new TelegramNotificacionClienteService();
        ReflectionTestUtils.setField(avisos, "vinculacionRepository", vinculaciones);
        ReflectionTestUtils.setField(avisos, "bot", bot);
        ReflectionTestUtils.setField(avisos, "rateLimiter", limite);
        ReflectionTestUtils.setField(avisos, "jdbc", jdbc);
        ReflectionTestUtils.setField(avisos, "flujoSupport", soporte);
        StockCambioEvent evento = mock(StockCambioEvent.class);
        when(evento.getEmpresaId()).thenReturn(EMPRESA);
        when(evento.getProductoId()).thenReturn(9L);
        when(evento.getStockActual()).thenReturn(2);

        avisos.onStockCambio(evento);

        assertThat(enviado()).contains("[" + CHAT_DUENO + ", ").doesNotContain("[" + CHAT_ADMIN + ", ");
    }
}
