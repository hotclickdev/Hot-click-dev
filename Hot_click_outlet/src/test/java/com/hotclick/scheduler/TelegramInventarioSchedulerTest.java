package com.hotclick.scheduler;

import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Chequeo semanal de inventario: llega solo a miembros activos de la empresa activa
 * y los botones de ajuste (chk:) solo para PROPIETARIO/ADMIN. Datos ficticios.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Chequeo semanal por Telegram: destinatarios y botones según el rol")
class TelegramInventarioSchedulerTest {

    private static final long CHAT = 555123456L;
    private static final long EMPRESA = 9L;
    private static final long USUARIO = 1L;

    @Mock TelegramVinculacionRepository vinculacionRepository;
    @Mock MiembroEmpresaRepository miembros;
    @Mock TelegramClienteBotService bot;
    @Mock JdbcTemplate jdbc;

    @Mock com.hotclick.service.telegram.TelegramFlujoSupport flujoSupport;

    private TelegramInventarioScheduler scheduler() {
        return new TelegramInventarioScheduler(vinculacionRepository, miembros, bot, jdbc, flujoSupport);
    }

    @org.junit.jupiter.api.BeforeEach
    void estadoActivoPorDefecto() {
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("hot_click_usuario_tb"),
                eq(Integer.class), eq(USUARIO)))
            .thenReturn(Constants.ESTADO_ACTIVO);
    }

    private TelegramVinculacion vinculacion() {
        return vinculacion(EMPRESA);
    }

    private TelegramVinculacion vinculacion(long empresaId) {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setChatId(CHAT);
        v.setEmpresaActivaId(empresaId);
        Usuario u = new Usuario();
        u.setId(USUARIO);
        u.setEstado(Constants.ESTADO_ACTIVO);
        v.setUsuario(u);
        return v;
    }

    private void miembroDeRol(String rol) {
        MiembroEmpresa m = new MiembroEmpresa();
        m.setRolEnEmpresa(rol);
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(USUARIO, EMPRESA, 1)).thenReturn(Optional.of(m));
    }

    private void hayProductos() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("id_producto", 100L, "nombre_producto", "Torta ficticia", "stock_actual", 2, "sku", "T-1")));
    }

    @SuppressWarnings("unchecked")
    private List<List<Map<String, Object>>> tecladoEnviado() {
        ArgumentCaptor<List<List<Map<String, Object>>>> cap =
            ArgumentCaptor.forClass((Class) List.class);
        verify(bot).enviarMensaje(eq(CHAT), anyString(), cap.capture());
        return cap.getValue();
    }

    @Test
    @DisplayName("propietario: recibe la lista con los botones de ajuste y la frase de invitación")
    void propietarioConBotones() {
        miembroDeRol("PROPIETARIO");
        hayProductos();

        assertThat(scheduler().enviarChequeoA(vinculacion())).isTrue();

        String texto = capturaTexto();
        assertThat(texto).contains("¿Coincide con lo que tenés físicamente?");
        assertThat(tecladoEnviado().stream().flatMap(List::stream))
            .anySatisfy(b -> assertThat(String.valueOf(b.get("callback_data"))).isEqualTo("chk:100"));
    }

    @Test
    @DisplayName("admin: recibe la lista con los botones de ajuste y la frase de invitación")
    void adminConBotones() {
        miembroDeRol("ADMIN");
        hayProductos();

        assertThat(scheduler().enviarChequeoA(vinculacion())).isTrue();

        assertThat(capturaTexto()).contains("¿Coincide con lo que tenés físicamente?");
        assertThat(tecladoEnviado().stream().flatMap(List::stream))
            .anySatisfy(b -> assertThat(String.valueOf(b.get("callback_data"))).isEqualTo("chk:100"));
    }

    @Test
    @DisplayName("otro rol: recibe la lista sin botones de ajuste ni la frase que invita a tocar el producto")
    void otroRolSinBotonesDeAjuste() {
        miembroDeRol("VENDEDOR");
        hayProductos();

        assertThat(scheduler().enviarChequeoA(vinculacion())).isTrue();

        assertThat(capturaTexto()).doesNotContain("¿Coincide con lo que tenés físicamente?");
        assertThat(tecladoEnviado().stream().flatMap(List::stream))
            .noneSatisfy(b -> assertThat(String.valueOf(b.get("callback_data"))).startsWith("chk:"))
            .anySatisfy(b -> assertThat(String.valueOf(b.get("callback_data"))).isEqualTo("chkok"));
    }

    @Test
    @DisplayName("sin membresía activa en ese negocio: no recibe nada")
    void sinMembresiaNoRecibe() {
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(USUARIO, EMPRESA, 1)).thenReturn(Optional.empty());

        assertThat(scheduler().enviarChequeoA(vinculacion())).isFalse();

        verifyNoInteractions(bot);
    }

    @Test
    @DisplayName("usuario bloqueado en el bot de esa empresa: no recibe nada")
    void bloqueadoNoRecibe() {
        miembroDeRol("PROPIETARIO");
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);

        assertThat(scheduler().enviarChequeoA(vinculacion())).isFalse();

        verifyNoInteractions(bot);
    }

    @Test
    @DisplayName("vinculación en pausa: no recibe nada")
    void enPausaNoRecibe() {
        miembroDeRol("PROPIETARIO");
        TelegramVinculacion v = vinculacion();
        v.setPausadoHasta(LocalDateTime.now(ZoneId.of("America/Costa_Rica")).plusHours(1));

        assertThat(scheduler().enviarChequeoA(v)).isFalse();

        verifyNoInteractions(bot);
    }

    @Test
    @DisplayName("pausa vencida: sí recibe el chequeo")
    void pausaVencidaRecibe() {
        miembroDeRol("PROPIETARIO");
        hayProductos();
        TelegramVinculacion v = vinculacion();
        v.setPausadoHasta(LocalDateTime.now(ZoneId.of("America/Costa_Rica")).minusMinutes(1));

        assertThat(scheduler().enviarChequeoA(v)).isTrue();

        verify(bot).enviarMensaje(eq(CHAT), anyString(), any());
    }

    @Test
    @DisplayName("dos vinculaciones del mismo chat: si la primera no recibe, la segunda sí")
    void segundaVinculacionDelChatNoSeSalta() {
        when(bot.isConfigured()).thenReturn(true);
        hayProductos();
        TelegramVinculacion sinMembresia = vinculacion(9L);
        TelegramVinculacion activa = vinculacion(10L);
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(USUARIO, 9L, 1)).thenReturn(Optional.empty());
        MiembroEmpresa m = new MiembroEmpresa();
        m.setRolEnEmpresa("PROPIETARIO");
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(USUARIO, 10L, 1)).thenReturn(Optional.of(m));
        when(vinculacionRepository.findByEstadoAndChatIdIsNotNull(TelegramVinculacion.ACTIVA))
            .thenReturn(List.of(sinMembresia, activa));

        scheduler().enviarChequeoSemanal();

        verify(bot, times(1)).enviarMensaje(eq(CHAT), anyString(), any());
    }

    @Test
    @DisplayName("usuario inactivo: no recibe nada aunque la vinculación siga activa")
    void usuarioInactivoNoRecibe() {
        miembroDeRol("PROPIETARIO");
        hayProductos();
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("hot_click_usuario_tb"),
                eq(Integer.class), eq(USUARIO)))
            .thenReturn(Constants.ESTADO_INACTIVO);
        TelegramVinculacion v = vinculacion();

        assertThat(scheduler().enviarChequeoA(v)).isFalse();

        verifyNoInteractions(bot);
    }

    @Test
    @DisplayName("negocio con solo productos personalizados: no se envía el chequeo")
    void soloPersonalizadosNoEnvia() {
        miembroDeRol("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThat(scheduler().enviarChequeoA(vinculacion())).isFalse();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), any(Object[].class));
        assertThat(sql.getValue()).contains("es_personalizado");
        verifyNoInteractions(bot);
    }

    private String capturaTexto() {
        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(eq(CHAT), cap.capture(), any());
        return cap.getValue();
    }
}
