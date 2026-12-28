package com.hotclick.service.telegram;

import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramClienteBotService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TelegramStockCheckServiceTest {

    private static final Long EMPRESA = 1L;
    private static final Long CHAT = 55L;

    @Mock private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Mock private TelegramVinculacionRepository vinculacionRepository;
    @Mock private MiembroEmpresaRepository miembroEmpresaRepository;
    @Mock private TelegramClienteBotService bot;
    @Mock private StockService stockService;
    @Mock private TelegramEmpresaContextService empresaContext;
    @Mock private TelegramDatosQueryService datosQuery;

    @InjectMocks private TelegramStockCheckService service;

    private TelegramVinculacion vinculo(String contexto) {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setChatId(CHAT);
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("qa@hotclick.lat");
        v.setUsuario(u);
        v.setContexto(contexto);
        return v;
    }

    private void permitir(String rol) {
        when(empresaContext.empresaValidada(any())).thenReturn(EMPRESA);
        MiembroEmpresa m = new MiembroEmpresa();
        m.setRolEnEmpresa(rol);
        when(miembroEmpresaRepository.findByUsuarioIdAndEmpresaIdAndEstado(7L, EMPRESA, 1))
            .thenReturn(Optional.of(m));
        when(datosQuery.esc(anyString())).thenAnswer(inv -> inv.getArgument(0));
    }

    private String mensaje() {
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(bot, atLeastOnce()).enviarMensaje(eq(CHAT), texto.capture(), anyList());
        return texto.getAllValues().get(texto.getAllValues().size() - 1);
    }

    private void mensajeContiene(String fragmento) {
        assertThat(mensaje()).contains(fragmento);
    }

    @Test
    void productoActivoIniciaElAjuste() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "stock_actual", 3, "sku", "G-1", "fk_id_estado", 1)));

        TelegramVinculacion v = vinculo(null);
        service.iniciarAjuste(v, "5");

        assertThat(v.getContexto()).isEqualTo(TelegramStockCheckService.CTX_AJUSTE + "5");
        verify(vinculacionRepository).save(v);
        mensajeContiene("¿Cuántas unidades");
    }

    @Test
    void productoInactivoNoIniciaElAjuste() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "stock_actual", 3, "sku", "G-1", "fk_id_estado", 2)));

        TelegramVinculacion v = vinculo(null);
        service.iniciarAjuste(v, "5");

        assertThat(v.getContexto()).isNull();
        verify(vinculacionRepository, never()).save(v);
        mensajeContiene("Ese producto ya no está activo.");
    }

    @Test
    void productoInactivoNoRespondeLaCantidad() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "fk_id_estado", 0)));

        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "4");

        assertThat(v.getContexto()).isNull();
        verify(vinculacionRepository).save(v);
        verifyNoInteractions(stockService);
        mensajeContiene("Ese producto ya no está activo.");
    }

    @Test
    void paginaNegativaSeTrataComoPrimera() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("id_producto", 5L, "nombre_producto", "Gorra", "stock_actual", 3, "sku", "G-1")));

        service.mostrarListaModificar(vinculo(null), -1);

        verify(jdbc, times(1)).queryForList(anyString(), eq(EMPRESA), eq(9), eq(0));
        mensajeContiene("✏️ *Modificar unidades*");
    }

    @Test
    void paginaQueQuedoVaciaVuelveALaPrimera() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        service.mostrarListaModificar(vinculo(null), 3);

        verify(jdbc, times(1)).queryForList(anyString(), eq(EMPRESA), eq(9), eq(24));
        verify(jdbc, times(1)).queryForList(anyString(), eq(EMPRESA), eq(9), eq(0));
        mensajeContiene("No tenés productos activos para modificar.");
    }

    @Test
    void contextoDanadoNoLanzaError() {
        for (String danado : new String[]{"AJUSTE:abc", "AJUSTE:", null}) {
            TelegramVinculacion v = vinculo(danado);
            service.procesarAjusteCantidad(v, "5");

            assertThat(v.getContexto()).isNull();
            verify(vinculacionRepository, atLeastOnce()).save(v);
            verifyNoInteractions(stockService);
            mensajeContiene("No se pudo aplicar el ajuste.");
        }
        verifyNoInteractions(jdbc);
    }

    @Test
    void aceptaMilesConPunto() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "fk_id_estado", 1)));

        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "1.000");

        verify(stockService).ajustarAExistencia(5L, 1000, "telegram-chequeo", "qa@hotclick.lat");
        assertThat(v.getContexto()).isNull();
    }

    @Test
    void aceptaMilesConEspacio() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "fk_id_estado", 1)));

        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "1 000");

        verify(stockService).ajustarAExistencia(5L, 1000, "telegram-chequeo", "qa@hotclick.lat");
    }

    @Test
    void decimalesSiguePidiendoNumero() {
        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "1.5");

        assertThat(v.getContexto()).isEqualTo(TelegramStockCheckService.CTX_AJUSTE + "5");
        verifyNoInteractions(stockService, jdbc);
        mensajeContiene("Esperaba un número");
    }

    @Test
    void negativoSigueFueraDeRango() {
        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "-5");

        verifyNoInteractions(stockService, jdbc);
        mensajeContiene("La cantidad debe estar entre 0 y 1 000 000.");
    }

    @Test
    void sinPermisoNoMuestraLaLista() {
        permitir("CAJERO");

        TelegramVinculacion v = vinculo(null);
        service.iniciarAjuste(v, "5");

        verifyNoInteractions(jdbc, stockService);
        mensajeContiene("Solo el propietario o un administrador del negocio");
    }

    @Test
    void ajusteCorrectoConCantidadSimple() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
            Map.of("nombre_producto", "Gorra", "fk_id_estado", 1)));

        TelegramVinculacion v = vinculo(TelegramStockCheckService.CTX_AJUSTE + "5");
        service.procesarAjusteCantidad(v, "4");

        verify(stockService).ajustarAExistencia(5L, 4, "telegram-chequeo", "qa@hotclick.lat");
        assertThat(v.getContexto()).isNull();
        verify(vinculacionRepository).save(v);
        mensajeContiene("Listo ✅");
    }

    @Test
    void ordenConIdDesempata() {
        permitir("PROPIETARIO");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        service.mostrarListaModificar(vinculo(null), 0);
        verify(jdbc, atLeastOnce()).queryForList(sql.capture(), any(Object[].class));

        assertThat(sql.getValue()).contains("ORDER BY nombre_producto ASC, id_producto ASC");
        assertThat(sql.getValue()).contains("fk_id_estado = 1");
    }
}
