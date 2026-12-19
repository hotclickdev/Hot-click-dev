package com.hotclick.service.pedido;

import com.hotclick.exception.PedidoNoDespachableException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PedidoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** R-002 (opción B): el negocio marca «Entregado» solo en retiro en tienda o entrega propia, por el flujo existente. */
@DisplayName("PedidoEntregaNegocioService: marcar entregado desde el panel del negocio")
class PedidoEntregaNegocioServiceTest {

    private static final long EMPRESA = 7L;

    private PedidoService pedidoService;
    private CompanyScope scope;
    private PropietarioGuard guard;
    private AuditoriaAdminRegistroService auditoria;
    private PedidoEntregaNegocioService servicio;

    @BeforeEach
    void setUp() {
        pedidoService = mock(PedidoService.class);
        scope = mock(CompanyScope.class);
        guard = mock(PropietarioGuard.class);
        auditoria = mock(AuditoriaAdminRegistroService.class);
        servicio = new PedidoEntregaNegocioService(pedidoService, scope, guard, auditoria);
    }

    private Pedido pedido(String estado, String metodoEnvio) {
        Pedido p = new Pedido();
        p.setId(5L);
        Empresa e = new Empresa();
        e.setId(EMPRESA);
        p.setEmpresa(e);
        p.setEstadoPedido(estado);
        p.setMetodoEnvio(metodoEnvio);
        when(pedidoService.buscarPorId(5L)).thenReturn(p);
        when(pedidoService.cambiarEstado(anyLong(), eq(Constants.PEDIDO_ENTREGADO), any())).thenAnswer(inv -> {
            p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
            return p;
        });
        return p;
    }

    @ParameterizedTest(name = "retiro {0} desde ENVIADO: permitido")
    @ValueSource(strings = {"RETIRO", "RETIRO_EN_TIENDA", "retiro_en_tienda"})
    @DisplayName("retiro en tienda: pasa por PedidoService.cambiarEstado y queda auditado")
    void retiroPermitido(String metodo) {
        Pedido p = pedido(Constants.PEDIDO_ENVIADO, metodo);
        Pedido r = servicio.marcarEntregado(5L);
        assertThat(r.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENTREGADO);
        verify(pedidoService).cambiarEstado(5L, Constants.PEDIDO_ENTREGADO, null);
        verify(auditoria).registrar(eq(PedidoEntregaNegocioService.ACCION_AUDITORIA), eq("PEDIDO"), eq(5L), eq(EMPRESA), anyString());
        assertThat(p.getId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("entrega propia del negocio desde PAGADO: permitido")
    void entregaPropiaPermitida() {
        pedido(Constants.PEDIDO_PAGADO, Constants.ENVIO_PROPIO_NEGOCIO);
        servicio.marcarEntregado(5L);
        verify(pedidoService).cambiarEstado(5L, Constants.PEDIDO_ENTREGADO, null);
    }

    @ParameterizedTest(name = "{0}: prohibido (la guía es la prueba)")
    @ValueSource(strings = {"ENVIO_NORMAL_GAM", "ENVIO_NORMAL_FUERA_GAM", "ENVIO_RAPIDO", "ENCOMIENDA_PROPIA", "ENVIO_A_DOMICILIO", "DOMICILIO"})
    @DisplayName("Correos, encomienda o domicilio de la plataforma: 409 y no cambia nada")
    void prohibidoPorMetodoDeEnvio(String metodo) {
        pedido(Constants.PEDIDO_ENVIADO, metodo);
        assertThatThrownBy(() -> servicio.marcarEntregado(5L))
            .isInstanceOf(PedidoNoDespachableException.class)
            .hasMessage(PedidoEntregaNegocioService.MSG_METODO_ENVIO);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
        verify(auditoria, never()).registrar(anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("sin método de envío: prohibido")
    void sinMetodoDeEnvio() {
        pedido(Constants.PEDIDO_ENVIADO, null);
        assertThatThrownBy(() -> servicio.marcarEntregado(5L)).isInstanceOf(PedidoNoDespachableException.class);
    }

    @Test
    @DisplayName("LECTOR → 403")
    void lectorProhibido() {
        pedido(Constants.PEDIDO_ENVIADO, "RETIRO");
        when(guard.esLector(EMPRESA)).thenReturn(true);
        assertThatThrownBy(() -> servicio.marcarEntregado(5L)).isInstanceOf(TenantAccessDeniedException.class);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("CAJERO → 403")
    void cajeroProhibido() {
        pedido(Constants.PEDIDO_ENVIADO, "RETIRO");
        when(guard.esCajero(EMPRESA)).thenReturn(true);
        assertThatThrownBy(() -> servicio.marcarEntregado(5L)).isInstanceOf(TenantAccessDeniedException.class);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("pedido de otra empresa → 403 sin tocar nada")
    void otraEmpresa() {
        pedido(Constants.PEDIDO_ENVIADO, "RETIRO");
        doThrow(new TenantAccessDeniedException("Acceso denegado")).when(scope).assertCanAccessNullable(EMPRESA);
        assertThatThrownBy(() -> servicio.marcarEntregado(5L)).isInstanceOf(TenantAccessDeniedException.class);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
        verify(auditoria, never()).registrar(anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("pedido inexistente → RecursoNoEncontradoException (404)")
    void inexistente() {
        when(pedidoService.buscarPorId(99L)).thenThrow(new RecursoNoEncontradoException("Pedido no encontrado"));
        assertThatThrownBy(() -> servicio.marcarEntregado(99L)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @ParameterizedTest(name = "desde {0}: prohibido")
    @ValueSource(strings = {"CANCELADO", "PENDIENTE", "PENDIENTE_COMPROBANTE", "PENDIENTE_APROBACION", "REVISION_SOBREVENTA", "REEMBOLSO_PENDIENTE"})
    @DisplayName("cancelado o sin pago confirmado: 409")
    void estadoPrevioNoPermitido(String estado) {
        pedido(estado, "RETIRO");
        assertThatThrownBy(() -> servicio.marcarEntregado(5L)).isInstanceOf(PedidoNoDespachableException.class);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
    }

    @ParameterizedTest(name = "ya {0}: idempotente")
    @ValueSource(strings = {"ENTREGADO", "COMPLETADO"})
    @DisplayName("doble marcado: devuelve el pedido sin volver a cambiar ni auditar")
    void dobleMarcado(String estado) {
        Pedido p = pedido(estado, "RETIRO");
        assertThat(servicio.marcarEntregado(5L)).isSameAs(p);
        verify(pedidoService, never()).cambiarEstado(anyLong(), anyString(), any());
        verify(auditoria, never()).registrar(anyString(), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("segundo clic tras marcar: el estado ya es ENTREGADO y no se repite")
    void segundoClic() {
        pedido(Constants.PEDIDO_ENVIADO, "RETIRO");
        servicio.marcarEntregado(5L);
        servicio.marcarEntregado(5L);
        verify(pedidoService).cambiarEstado(5L, Constants.PEDIDO_ENTREGADO, null);
        verify(auditoria).registrar(anyString(), anyString(), any(), any(), any());
    }
}
