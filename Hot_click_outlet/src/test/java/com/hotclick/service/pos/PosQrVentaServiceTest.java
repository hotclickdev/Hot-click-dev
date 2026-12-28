package com.hotclick.service.pos;

import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** POS QR: completar la venta con tarjeta por la pasarela. */
@ExtendWith(MockitoExtension.class)
@DisplayName("Pago POS QR")
class PosQrVentaServiceTest {

    @Mock PosQrSesionRepository posQrRepo;
    @Mock PosQrSessionService sessionService;
    @Mock PosQrVentaCompletionService completionService;
    @Mock AuditoriaAdminRegistroService auditoria;
    @Mock PosTarjetaOnvoService tarjetaOnvo;
    @InjectMocks PosQrVentaService service;


    @Test
    @DisplayName("Un id de pasarela desconocido no se da por pagado")
    void idDesconocidoNoPaga() {
        PosQrSesion sesion = sesionTarjeta();
        sesion.setStripeSessionId("onvo_pi_viejo");
        sesion.setFechaExpiracion(java.time.LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR).plusMinutes(10));
        when(posQrRepo.findByToken("tokentarjetaqr01")).thenReturn(Optional.of(sesion));

        assertThat(service.verificarEstado("tokentarjetaqr01")).isEqualTo("PENDIENTE");
        verify(completionService, never()).completarVentaTarjeta(any());
    }

    @Test
    @DisplayName("Pasarela completa la venta pendiente")
    void completaVentaPendiente() {
        PosQrSesion sesion = sesionTarjeta();
        when(posQrRepo.findByStripeSessionId("POSQR-X")).thenReturn(Optional.of(sesion));
        when(posQrRepo.reclamarParaCompletar(sesion.getId())).thenReturn(1);

        assertThat(service.completarSiPagoPasarela("POSQR-X")).isTrue();
        verify(completionService).completarVentaTarjeta(sesion);
    }

    @Test
    @DisplayName("Id ajeno no se trata como POS QR")
    void idAjenoNoEsPos() {
        when(posQrRepo.findByStripeSessionId("otro")).thenReturn(Optional.empty());
        assertThat(service.completarSiPagoPasarela("otro")).isFalse();
        verify(completionService, never()).completarVentaTarjeta(any());
    }

    @Test
    @DisplayName("Descripción del checkout cabe en 100 caracteres")
    void descripcionCheckoutCorta() {
        assertThat(PosQrVentaService.descripcionCheckout(List.of(Map.of("nombre", "Mouse", "cantidad", 1))))
            .isEqualTo("Mouse x1");
        assertThat(PosQrVentaService.descripcionCheckout(List.of(
            Map.of("nombre", "A".repeat(80), "cantidad", 2),
            Map.of("nombre", "B".repeat(80), "cantidad", 1)))).hasSize(100);
    }

    @Test
    @DisplayName("M1: la marca de reembolso ya puesta (UPDATE devuelve 0): sin auditoría ni log repetidos")
    void cobroFueraDePlazoYaMarcadoNoReaudita() {
        PosQrSesion sesion = sesionTarjeta();
        sesion.setId(7L);
        sesion.setEstado("CANCELADO");
        sesion.setStripeSessionId("ONVOCS:cs_1");
        when(posQrRepo.findByStripeSessionId("ONVOCS:cs_1")).thenReturn(Optional.of(sesion));
        when(posQrRepo.marcarSoloReembolsoPendiente(7L)).thenReturn(0);
        when(tarjetaOnvo.leer(sesion)).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        service.setTarjetaOnvoParaTest(tarjetaOnvo);

        assertThat(service.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);

        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("M1: dos entregas simultáneas del mismo cobro fuera de plazo: una sola marca y un solo registro en auditoría")
    void dosEntregasSimultaneasUnaSolaAuditoria() {
        PosQrSesion primera = sesionTarjeta();
        primera.setId(7L);
        primera.setEstado("CANCELADO");
        primera.setStripeSessionId("ONVOCS:cs_1");
        PosQrSesion segunda = sesionTarjeta();
        segunda.setId(7L);
        segunda.setEstado("CANCELADO");
        segunda.setStripeSessionId("ONVOCS:cs_1");
        // Dos transacciones concurrentes leen cada una su copia (sin marca) y compiten por el UPDATE condicional.
        when(posQrRepo.findByStripeSessionId("ONVOCS:cs_1")).thenReturn(Optional.of(primera), Optional.of(segunda));
        when(posQrRepo.marcarSoloReembolsoPendiente(7L)).thenReturn(1, 0);
        when(tarjetaOnvo.leer(any())).thenReturn(PosTarjetaOnvoService.Lectura.PAGADO);
        service.setTarjetaOnvoParaTest(tarjetaOnvo);

        assertThat(service.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);
        assertThat(service.confirmarTarjetaOnvoPorWebhook("cs_1")).isEqualTo(PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO);

        verify(posQrRepo, times(2)).marcarSoloReembolsoPendiente(7L);
        verify(auditoria, times(1)).registrar(eq(PosQrVentaService.AUDIT_REEMBOLSO_PENDIENTE), eq("POS_QR_SESION"), eq(7L), eq(9L), anyString());
    }

    private static PosQrSesion sesionTarjeta() {
        Empresa empresa = new Empresa();
        empresa.setId(9L);
        empresa.setCorreoEmpresa("qa@negocio.test");
        PosQrSesion sesion = new PosQrSesion();
        sesion.setToken("tokentarjetaqr01");
        sesion.setMetodoPago("TARJETA");
        sesion.setEstado("PENDIENTE");
        sesion.setTotal(5000);
        sesion.setEmpresa(empresa);
        sesion.setItemsJson("[{\"nombre\":\"Mouse\",\"cantidad\":1}]");
        return sesion;
    }
}
