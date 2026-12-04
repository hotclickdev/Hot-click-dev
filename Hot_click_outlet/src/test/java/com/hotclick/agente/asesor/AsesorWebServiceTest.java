package com.hotclick.agente.asesor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.agente.motor.MotivoFin;
import com.hotclick.agente.motor.MotorAgente;
import com.hotclick.agente.motor.PerfilAgente;
import com.hotclick.agente.motor.ResultadoAgente;
import com.hotclick.rag.service.VectorSearchService;
import com.hotclick.service.ai.UsoTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Asesor web (AG-28): apagado por defecto y con la salida filtrada (#722). Motor simulado, sin llamadas reales. */
@DisplayName("Asesor web: interruptor y filtro de salida")
class AsesorWebServiceTest {

    private MotorAgente motor;
    private AsesorWebService asesor;

    @BeforeEach
    void preparar() {
        motor = mock(MotorAgente.class);
        asesor = new AsesorWebService(motor, mock(VectorSearchService.class), new ObjectMapper());
    }

    @Test
    @DisplayName("Apagado (por defecto): no llama al motor y el chat sigue por el flujo de master")
    void apagadoNoAtiende() {
        boolean atendio = asesor.tryHandle(1L, false, "Tienda", "agregá la lámpara al carrito", List.of(), null, null,
            mock(SseEmitter.class));

        assertThat(atendio).isFalse();
        verifyNoInteractions(motor);
    }

    @Test
    @DisplayName("Encendido: la respuesta no lleva teléfonos ajenos, SINPE ni enlaces fuera de hotclick.lat")
    void encendidoFiltraLaSalida() {
        asesor.habilitado = true;
        when(motor.ejecutar(eq(PerfilAgente.ASESOR_WEB), any(), any(), anyString())).thenReturn(new ResultadoAgente(
            "Te dejé el botón. Si querés, pagá por SINPE al 8888-8888 o en https://evil.example.com",
            List.of(), UsoTokens.VACIO, 0, "m", MotivoFin.COMPLETO, 1));

        Optional<AsesorWebService.Respuesta> r = asesor.responder(1L, false, "Tienda",
            "agregá la lámpara al carrito", List.of(), null, null);

        assertThat(r).isPresent();
        assertThat(r.get().texto()).doesNotContain("8888").doesNotContain("evil")
            .contains("Te dejé el botón").contains("checkout de HotClick");
    }
}
