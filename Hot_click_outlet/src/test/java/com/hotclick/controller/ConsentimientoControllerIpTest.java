package com.hotclick.controller;

import com.hotclick.model.ConsentimientoLog;
import com.hotclick.repository.ConsentimientoLogRepository;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * ConsentimientoController: la IP del log debe provenir de ClientIpResolver,
 * no de una lectura manual de X-Forwarded-For. Peer no confiable → el header
 * falsificado se descarta y queda la IP del peer TCP.
 */
@DisplayName("[SEC] ConsentimientoController — IP vía ClientIpResolver")
class ConsentimientoControllerIpTest {

    private ConsentimientoLogRepository repo;
    private ConsentimientoController controller;

    @BeforeEach
    void setUp() {
        repo = mock(ConsentimientoLogRepository.class);
        controller = new ConsentimientoController(repo, new JwtUtil(), new ClientIpResolver("private"));
    }

    @Test
    @DisplayName("Peer no confiable: X-Forwarded-For falsificado no llega al log")
    void registrar_untrustedPeer_spoofedXForwardedForIgnored() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/consentimiento");
        request.setRemoteAddr("203.0.113.9");
        request.addHeader("X-Forwarded-For", "198.51.100.7");
        request.addHeader("User-Agent", "Mozilla/5.0");

        controller.registrar(Map.of("tipo", "REGISTRO"), null, request);

        ArgumentCaptor<ConsentimientoLog> captor = ArgumentCaptor.forClass(ConsentimientoLog.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getIpAddress()).isEqualTo("203.0.113.9");
    }
}
