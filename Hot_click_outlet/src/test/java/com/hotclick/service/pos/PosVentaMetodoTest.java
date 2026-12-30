package com.hotclick.service.pos;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La venta directa de caja nace ENTREGADO: solo EFECTIVO (#221; SINPE por G1 va por QR). */
@DisplayName("[POS] venta directa solo con cobro en mano")
class PosVentaMetodoTest {

    @ParameterizedTest
    @ValueSource(strings = {"TARJETA", "onvo", "STRIPE", "OTRA_PASARELA", "DESCONOCIDO", " ", "SINPE", " sinpe "})
    void pasarelaSeRechaza(String metodo) {
        assertThatThrownBy(() -> PosVentaService.exigirMetodoSinPasarela(metodo))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EFECTIVO", "efectivo", " Efectivo "})
    void enManoSePermite(String metodo) {
        assertThatCode(() -> PosVentaService.exigirMetodoSinPasarela(metodo)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("N-057: sin método de pago la venta se rechaza (400), no se registra como efectivo")
    void sinMetodoSeRechaza(String metodo) {
        assertThatThrownBy(() -> PosVentaService.exigirMetodoPagoPresente(metodo))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PosVentaService.MSG_METODO_REQUERIDO);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("N-057: método nulo también se rechaza")
    void metodoNuloSeRechaza() {
        assertThatThrownBy(() -> PosVentaService.exigirMetodoPagoPresente(null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("N-057: crearVenta con DTO sin método falla con IllegalArgumentException antes de leer la base")
    void crearVentaSinMetodoFallaTemprano() {
        var dto = new com.hotclick.dto.PosVentaDTO();
        var linea = new com.hotclick.dto.PosVentaDTO.Item();
        linea.setProductoId(1L);
        linea.setCantidad(1);
        dto.setItems(java.util.List.of(linea));
        assertThatThrownBy(() -> new PosVentaService().crearVenta(dto, 1L, 2L, "a@b.c"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PosVentaService.MSG_METODO_REQUERIDO);
    }
}
