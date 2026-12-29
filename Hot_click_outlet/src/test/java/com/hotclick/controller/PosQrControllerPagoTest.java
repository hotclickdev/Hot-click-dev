package com.hotclick.controller;

import com.hotclick.model.TurnoCaja;
import com.hotclick.service.PosQrService;
import com.hotclick.service.TurnoCajaService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Regresión E2E-POS-01/02/03 (spec 07-pos-qr-sinpe). */
@ExtendWith(MockitoExtension.class)
@DisplayName("POS QR: turno obligatorio y SINPE manual retirado")
class PosQrControllerPagoTest {

    @Mock PosQrService posQrService;
    @Mock TurnoCajaService turnoCajaService;
    @Mock HttpServletRequest request;
    @Mock com.hotclick.security.JwtUtil jwtUtil;
    PosQrController controller;

    @BeforeEach
    void armar() {
        controller = new PosQrController();
        ReflectionTestUtils.setField(controller, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(controller, "posQrService", posQrService);
        ReflectionTestUtils.setField(controller, "turnoCajaService", turnoCajaService);
    }

    @Test
    @DisplayName("E2E-POS-01: sin turno abierto, POST /api/pos/qr → 400 y no crea sesión")
    void sinTurnoNoCreaQr() {
        when(request.getHeader("Authorization")).thenReturn("Bearer jwt-de-prueba");
        when(jwtUtil.extractUserId("jwt-de-prueba")).thenReturn(7L);
        when(jwtUtil.extractEmpresaId("jwt-de-prueba")).thenReturn(9L);
        when(turnoCajaService.getTurnoActivo(7L, 9L)).thenReturn(Optional.empty());
        ResponseEntity<?> r = controller.crearSesion(Map.of("metodoPago", "SINPE", "items", List.of()), request);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(((com.hotclick.dto.ResponseDTO) r.getBody()).getMessage()).contains("turno abierto");
        verifyNoInteractions(posQrService);
    }

    @Test
    @DisplayName("E2E-POS-01: con turno abierto se crea con ese turnoId")
    void conTurnoCrea() {
        when(request.getHeader("Authorization")).thenReturn("Bearer jwt-de-prueba");
        when(jwtUtil.extractUserId("jwt-de-prueba")).thenReturn(7L);
        when(jwtUtil.extractEmpresaId("jwt-de-prueba")).thenReturn(9L);
        TurnoCaja t = new TurnoCaja();
        t.setId(55L);
        when(turnoCajaService.getTurnoActivo(7L, 9L)).thenReturn(Optional.of(t));
        controller.crearSesion(Map.of("metodoPago", "SINPE", "items", List.of()), request);
        verify(posQrService).crearSesion(eq(7L), eq(9L), eq(55L), any(), any(), any(), any(), any(), any(), eq(false));
    }

    @Test
    @DisplayName("el turno activo se busca por la empresa del token, no el de otro negocio")
    void turnoDeOtraEmpresa_noSeUsa() {
        when(request.getHeader("Authorization")).thenReturn("Bearer jwt-de-prueba");
        when(jwtUtil.extractUserId("jwt-de-prueba")).thenReturn(7L);
        when(jwtUtil.extractEmpresaId("jwt-de-prueba")).thenReturn(9L);
        // Turno ABIERTO del usuario en la empresa 1: nunca debe llegar por la empresa 9 del token.
        TurnoCaja turnoAjeno = new TurnoCaja();
        turnoAjeno.setId(1L);
        when(turnoCajaService.getTurnoActivo(7L, 9L)).thenReturn(Optional.empty());

        ResponseEntity<?> r = controller.crearSesion(Map.of("metodoPago", "SINPE", "items", List.of()), request);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(turnoCajaService).getTurnoActivo(7L, 9L);
        verifyNoInteractions(posQrService);
    }

    @Test
    @DisplayName("US-02: con descuento, POST /api/pos/qr → 409 claro y no crea sesión")
    void conDescuentoNoCreaQr() {
        for (Object descuento : new Object[] { 1000, 0.5, -1, "1000" }) {
            ResponseEntity<?> r = controller.crearSesion(
                Map.of("metodoPago", "SINPE", "items", List.of(), "descuentoGlobal", descuento), request);
            assertThat(r.getStatusCode().value()).as("descuento %s", descuento).isEqualTo(409);
            var cuerpo = (com.hotclick.dto.ResponseDTO) r.getBody();
            assertThat(cuerpo.getMessage()).isEqualTo("Con descuento, cobrá en efectivo.");
            assertThat(cuerpo.getData()).isEqualTo(Map.of("codigo", "POS_QR_CON_DESCUENTO"));
        }
        verifyNoInteractions(posQrService);
    }

    @Test
    @DisplayName("US-02: descuento 0 no estorba el cobro QR")
    void descuentoCeroCrea() {
        conTurno();
        controller.crearSesion(Map.of("metodoPago", "SINPE", "items", List.of(), "descuentoGlobal", 0), request);
        verify(posQrService).crearSesion(eq(7L), eq(9L), eq(55L), any(), any(), any(), any(), any(), any(), eq(false));
    }

    private void conTurno() {
        when(request.getHeader("Authorization")).thenReturn("Bearer jwt-de-prueba");
        when(jwtUtil.extractUserId("jwt-de-prueba")).thenReturn(7L);
        when(jwtUtil.extractEmpresaId("jwt-de-prueba")).thenReturn(9L);
        TurnoCaja t = new TurnoCaja();
        t.setId(55L);
        when(turnoCajaService.getTurnoActivo(7L, 9L)).thenReturn(Optional.of(t));
    }

    @Test
    @DisplayName("Factura con receptor válido: viaja validado a la sesión QR")
    void receptorValidoViaja() {
        conTurno();
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("metodoPago", "SINPE");
        body.put("items", List.of());
        body.put("facturaElectronica", true);
        body.put("receptorFactura", Map.of("tipoIdentificacion", "juridica", "identificacion", "3-101-123456",
            "nombre", "Empresa de Prueba SA", "correo", "empresa@example.test"));
        controller.crearSesion(body, request);
        org.mockito.ArgumentCaptor<com.hotclick.service.pos.ReceptorFactura> c =
            org.mockito.ArgumentCaptor.forClass(com.hotclick.service.pos.ReceptorFactura.class);
        verify(posQrService).crearSesion(eq(7L), eq(9L), eq(55L), any(), any(), any(), any(), any(), any(), eq(true), c.capture());
        assertThat(c.getValue().tipo()).isEqualTo("02");
        assertThat(c.getValue().identificacion()).isEqualTo("3101123456");
    }

    @Test
    @DisplayName("Receptor inválido: 400 con el mensaje que dice qué corregir y no se crea la sesión")
    void receptorInvalidoRechaza() {
        conTurno();
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("metodoPago", "SINPE");
        body.put("items", List.of());
        body.put("facturaElectronica", true);
        body.put("receptorFactura", Map.of("tipoIdentificacion", "fisica", "identificacion", "123",
            "nombre", "Cliente de Prueba", "correo", "prueba@example.com"));
        ResponseEntity<?> r = controller.crearSesion(body, request);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(((com.hotclick.dto.ResponseDTO) r.getBody()).getMessage())
            .isEqualTo(com.hotclick.service.pos.ReceptorFactura.MSG_IDENTIFICACION);
        verifyNoInteractions(posQrService);
    }

    @Test
    @DisplayName("Receptor sin factura electrónica se ignora: llamada de siempre")
    void receptorSinFacturaSeIgnora() {
        conTurno();
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("metodoPago", "SINPE");
        body.put("items", List.of());
        body.put("receptorFactura", Map.of("tipoIdentificacion", "fisica", "identificacion", "123"));
        controller.crearSesion(body, request);
        verify(posQrService).crearSesion(eq(7L), eq(9L), eq(55L), any(), any(), any(), any(), any(), any(), eq(false));
    }

    @Test
    @DisplayName("E2E-POS-03: confirmar-sinpe manual → 410 y nunca confirma (solo webhook ONVO)")
    void sinpeManualRetirado() {
        assertThat(controller.confirmarSinpe("tokcualquiera01").getStatusCode().value()).isEqualTo(410);
        verifyNoInteractions(posQrService);
    }
}
