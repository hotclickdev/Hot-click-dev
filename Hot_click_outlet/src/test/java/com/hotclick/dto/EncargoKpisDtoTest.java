package com.hotclick.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * QA H-69: el tablero de encargos del vendedor mostraba «Por pagar 0» con una cotización de ₡15.000 esperando el pago,
 * porque solo contaba PENDIENTE_PAGO (pago ya iniciado) y dejaba fuera APROBADO (cotización enviada, el cliente aún no
 * paga). {@code pendientePago} y {@code aprobados} se conservan tal cual (el cálculo de conversión del frontend suma
 * ambos: si {@code pendientePago} absorbiera a APROBADO, esa cuenta lo contaría dos veces); lo que se muestra como
 * «Por pagar» es el campo nuevo {@code porPagar}.
 */
@DisplayName("EncargoKpisDto — «Por pagar» incluye la cotización enviada sin pagar (H-69)")
class EncargoKpisDtoTest {

    @Test
    @DisplayName("Una cotización APROBADA sin pagar cuenta como «por pagar» (el caso del QA: ₡15.000 esperando pago)")
    void cotizacionAprobadaCuentaComoPorPagar() {
        EncargoKpisDto dto = EncargoKpisDto.desdeConteos(Map.of("APROBADO", 1L), 0, 0);

        assertThat(dto.toMap().get("porPagar")).isEqualTo(1L);
    }

    @Test
    @DisplayName("Por pagar = APROBADO + PENDIENTE_PAGO")
    void porPagarSumaAprobadoYPendientePago() {
        EncargoKpisDto dto = EncargoKpisDto.desdeConteos(Map.of("APROBADO", 2L, "PENDIENTE_PAGO", 3L), 0, 0);

        assertThat(dto.toMap().get("porPagar")).isEqualTo(5L);
    }

    @Test
    @DisplayName("Pagados, vencidos, rechazados y pendientes de cotizar no entran en «por pagar»")
    void otrosEstadosNoSuman() {
        EncargoKpisDto dto = EncargoKpisDto.desdeConteos(
            Map.of("PENDIENTE", 4L, "PAGADO", 5L, "RECHAZADO", 6L, "VENCIDO", 7L), 0, 0);

        assertThat(dto.toMap().get("porPagar")).isEqualTo(0L);
    }

    @Test
    @DisplayName("Los demás KPIs y los nombres que usa el frontend no cambian")
    void losDemasKpisNoCambian() {
        EncargoKpisDto dto = EncargoKpisDto.desdeConteos(Map.of(
            "PENDIENTE", 1L, "APROBADO", 2L, "PENDIENTE_PAGO", 3L, "PAGADO", 4L, "RECHAZADO", 5L, "VENCIDO", 6L), 30000, 2);

        Map<String, Object> m = dto.toMap();
        assertThat(m).containsEntry("pendientes", 1L)
            .containsEntry("aprobados", 2L)
            .containsEntry("pendientePago", 3L)
            .containsEntry("pagados", 4L)
            .containsEntry("rechazados", 5L)
            .containsEntry("vencidos", 6L)
            .containsEntry("ticketPromedioCotizado", 15000L);
    }
}
