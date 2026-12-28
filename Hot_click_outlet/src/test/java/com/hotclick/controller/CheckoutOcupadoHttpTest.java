package com.hotclick.controller;

import com.hotclick.config.GlobalExceptionHandler;
import com.hotclick.exception.CheckoutOcupadoException;
import com.hotclick.exception.CheckoutOcupadoException.Causa;
import com.hotclick.service.PaymentService;
import com.hotclick.service.SinpeService;
import com.hotclick.service.payment.GuestCheckoutGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CONC-01: la contención del checkout se responde como 503 «ocupado, reintentá» (sin cupo con la pasarela) o 409
 * «probá de nuevo» (lock de productos vencido), con el mismo cuerpo del resto del checkout, nunca como 500.
 */
@DisplayName("CONC-01 | checkout con contención responde 503 / 409 limpios (no 500)")
class CheckoutOcupadoHttpTest {

    private static final String BODY = """
        {"metodoEnvio":"ENVIO_NORMAL_GAM","provider":"ONVO","guestEmail":"comprador@test.cr",
         "direccionEntrega":"San José","provincia":"San José","canton":"San José",
         "items":[{"productoId":10,"cantidad":1}]}
        """;

    private MockMvc mvc(Causa causa) {
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        when(guard.ejecutar(any(), any(), any())).thenAnswer(inv ->
            ((java.util.function.Supplier<?>) inv.getArgument(2)).get());
        PaymentService paymentService = mock(PaymentService.class);
        when(paymentService.checkout(any(), any())).thenThrow(new CheckoutOcupadoException(causa, null));
        PaymentController pc = new PaymentController();
        ReflectionTestUtils.setField(pc, "paymentService", paymentService);
        ReflectionTestUtils.setField(pc, "productoRepository", mock(com.hotclick.repository.ProductoRepository.class));
        ReflectionTestUtils.setField(pc, "guestCheckoutGuard", guard);
        SinpeService sinpeService = mock(SinpeService.class, inv -> {
            if (inv.getMethod().getName().toLowerCase().contains("checkout")) throw new CheckoutOcupadoException(causa, null);
            return org.mockito.Mockito.RETURNS_DEFAULTS.answer(inv);
        });
        SinpeController sc = new SinpeController();
        ReflectionTestUtils.setField(sc, "sinpeService", sinpeService);
        ReflectionTestUtils.setField(sc, "guestCheckoutGuard", guard);
        return MockMvcBuilders.standaloneSetup(pc, sc).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @ParameterizedTest
    @CsvSource({"/api/payments/guest-checkout", "/api/sinpe/guest-checkout"})
    @DisplayName("sin cupo con la pasarela: 503, Retry-After y mensaje fijo en el cuerpo de siempre")
    void sinCupo503(String url) throws Exception {
        mvc(Causa.PROVEEDOR_OCUPADO).perform(post(url).contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isServiceUnavailable())
            .andExpect(header().string("Retry-After", String.valueOf(CheckoutOcupadoException.RETRY_AFTER_SEGUNDOS)))
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(CheckoutOcupadoException.MENSAJE_PROVEEDOR))
            .andExpect(jsonPath("$.data.codigo").value(CheckoutOcupadoException.CODIGO_PROVEEDOR));
    }

    @ParameterizedTest
    @CsvSource({"/api/payments/guest-checkout", "/api/sinpe/guest-checkout"})
    @DisplayName("lock de productos vencido o deadlock: 409 con mensaje fijo, sin Retry-After")
    void lockVencido409(String url) throws Exception {
        mvc(Causa.PRODUCTO_EN_USO).perform(post(url).contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isConflict())
            .andExpect(header().doesNotExist("Retry-After"))
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(CheckoutOcupadoException.MENSAJE_PRODUCTO))
            .andExpect(jsonPath("$.data.codigo").value(CheckoutOcupadoException.CODIGO_PRODUCTO));
    }

    @ParameterizedTest
    @CsvSource({
        "/api/payments/checkout,PROVEEDOR_OCUPADO,503", "/api/sinpe/checkout,PROVEEDOR_OCUPADO,503",
        "/api/payments/checkout,PRODUCTO_EN_USO,409", "/api/sinpe/checkout,PRODUCTO_EN_USO,409"})
    @DisplayName("checkout con sesión: mismo 503 / 409 (no el 500 genérico)")
    void checkoutConSesion(String url, Causa causa, int esperado) throws Exception {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "comprador@test.cr", null, java.util.List.of()));
        try {
            mvc(causa).perform(post(url).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().is(esperado))
                .andExpect(jsonPath("$.success").value(false));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }
}
