package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.model.TurnoCaja;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.TurnoCajaService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F2-03 / F2-13 / F2-12: apertura y cierre de caja validan la entrada en el servidor (400 con código, nunca 500). */
@DisplayName("TurnoCajaController: validación de apertura y cierre")
class TurnoCajaValidacionTest {

    private TurnoCajaService service;
    private TurnoCajaController controller;
    private HttpServletRequest request;
    private JwtUtil jwt;

    @BeforeEach
    void setUp() {
        service = mock(TurnoCajaService.class);
        jwt = mock(JwtUtil.class);
        when(jwt.extractUserId(any())).thenReturn(7L);
        when(jwt.extractEmpresaId(any())).thenReturn(24L);
        controller = new TurnoCajaController();
        ReflectionTestUtils.setField(controller, "turnoCajaService", service);
        ReflectionTestUtils.setField(controller, "jwtUtil", jwt);
        request = mock(HttpServletRequest.class);
        when(request.getHeader("Authorization")).thenReturn("Bearer tok.en.x");
        when(service.abrirTurno(any(), any(), any())).thenReturn(new TurnoCaja());
        when(service.cerrarTurno(any(), any(), any())).thenReturn(new TurnoCaja());
    }

    private Map<String, Object> body(Object monto) {
        Map<String, Object> b = new HashMap<>();
        b.put("montoInicial", monto);
        return b;
    }

    @SuppressWarnings("unchecked")
    private void assertCodigo(ResponseEntity<?> r, String codigo) {
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        ResponseDTO dto = (ResponseDTO) r.getBody();
        assertThat(dto).isNotNull();
        assertThat(dto.isSuccess()).isFalse();
        assertThat(((Map<String, Object>) dto.getData())).containsEntry("codigo", codigo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "abc", "zz", "9999999999", "2147483647", "10000001", "1.5"})
    @DisplayName("abrir: monto negativo, enorme, decimal o texto → 400 POS_MONTO_INICIAL_INVALIDO, sin abrir turno")
    void abrirInvalido(String monto) {
        assertCodigo(controller.abrir(body(monto), request), "POS_MONTO_INICIAL_INVALIDO");
        verify(service, never()).abrirTurno(any(), any(), any());
    }

    @Test
    @DisplayName("abrir: número JSON negativo y tipos raros también son 400")
    void abrirNumeroNegativoYListas() {
        assertCodigo(controller.abrir(body(-500), request), "POS_MONTO_INICIAL_INVALIDO");
        assertCodigo(controller.abrir(body(java.util.List.of(1)), request), "POS_MONTO_INICIAL_INVALIDO");
        assertCodigo(controller.abrir(body(Long.MAX_VALUE), request), "POS_MONTO_INICIAL_INVALIDO");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "10000", "10000000"})
    @DisplayName("abrir: 0, un monto normal y el tope exacto se aceptan")
    void abrirValido(String monto) {
        assertThat(controller.abrir(body(monto), request).getStatusCode().value()).isEqualTo(200);
        verify(service).abrirTurno(eq(7L), eq(24L), eq(Integer.parseInt(monto)));
    }

    @Test
    @DisplayName("abrir sin montoInicial = fondo ₡0")
    void abrirSinMonto() {
        assertThat(controller.abrir(new HashMap<>(), request).getStatusCode().value()).isEqualTo(200);
        verify(service).abrirTurno(7L, 24L, 0);
    }

    @Test
    @DisplayName("activo: sin empresa en el token se propaga EmpresaRequeridaException (403 EMPRESA_REQUERIDA, no 500)")
    void activoSinEmpresaPropaga403() {
        when(jwt.extractEmpresaId("tok.en.x")).thenReturn(null);

        assertThatThrownBy(() -> controller.getActivo(request))
            .isInstanceOf(EmpresaRequeridaException.class);
        verify(service, never()).getTurnoActivo(any(), any());
    }

    @Test
    @DisplayName("cerrar con ₡0 contados es válido (F2-12)")
    void cerrarConCero() {
        Map<String, Object> b = new HashMap<>();
        b.put("montoDeclarado", 0);
        assertThat(controller.cerrar(5L, b).getStatusCode().value()).isEqualTo(200);
        verify(service).cerrarTurno(5L, 0, null);
    }

    @Test
    @DisplayName("cerrar: monto negativo, texto o notas no textuales → 400 con código")
    void cerrarInvalido() {
        Map<String, Object> neg = new HashMap<>();
        neg.put("montoDeclarado", -1);
        assertCodigo(controller.cerrar(5L, neg), "POS_MONTO_DECLARADO_INVALIDO");
        Map<String, Object> txt = new HashMap<>();
        txt.put("montoDeclarado", "abc");
        assertCodigo(controller.cerrar(5L, txt), "POS_MONTO_DECLARADO_INVALIDO");
        Map<String, Object> notas = new HashMap<>();
        notas.put("montoDeclarado", 100);
        notas.put("notas", 123);
        assertCodigo(controller.cerrar(5L, notas), "POS_NOTAS_INVALIDAS");
        verify(service, never()).cerrarTurno(any(), any(), any());
    }
}
