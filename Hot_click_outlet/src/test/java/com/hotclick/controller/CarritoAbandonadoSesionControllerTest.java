package com.hotclick.controller;

import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.CarritoAbandonado;
import com.hotclick.service.CarritoAbandonadoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA C-12: tras cada login el navegador consulta si la sesión dejó un carrito. No tenerlo es lo normal,
 * así que la respuesta es 200 con {@code data: null} (antes 404, error rojo en consola). El recuperador
 * por token del correo sigue respondiendo 404 a un token inválido.
 */
@DisplayName("CarritoAbandonadoController — carrito por sesión sin 404 (QA C-12)")
class CarritoAbandonadoSesionControllerTest {

    private final CarritoAbandonadoService service = mock(CarritoAbandonadoService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        CarritoAbandonadoController controller = new CarritoAbandonadoController();
        ReflectionTestUtils.setField(controller, "service", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("sesión sin carrito → 200 con data null")
    void sesionSinCarrito_devuelve200ConDataNull() throws Exception {
        when(service.findPendienteBySession("sesion-sin-carrito")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/cart/abandoned/session/sesion-sin-carrito"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").value(nullValue()))
            .andExpect(content().string(containsString("\"data\":null")));
    }

    @Test
    @DisplayName("sesión con carrito → 200 con id e items (sin cambios)")
    void sesionConCarrito_devuelveItems() throws Exception {
        CarritoAbandonado c = new CarritoAbandonado();
        c.setId(7L);
        c.setSessionId("sesion-con-carrito");
        c.setItems("[]");
        CarritoAbandonadoRequestDTO.CartItemDTO item = new CarritoAbandonadoRequestDTO.CartItemDTO();
        item.setProductoId(84L);
        item.setCantidad(2);
        when(service.findPendienteBySession("sesion-con-carrito")).thenReturn(Optional.of(c));
        when(service.deserializarItems(anyString())).thenReturn(List.of(item));

        mockMvc.perform(get("/api/cart/abandoned/session/sesion-con-carrito"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(7))
            .andExpect(jsonPath("$.data.items[0].productoId").value(84))
            .andExpect(jsonPath("$.data.items[0].cantidad").value(2));
    }

    @Test
    @DisplayName("recuperar con token inválido sigue dando 404")
    void recuperarTokenInvalido_sigue404() throws Exception {
        when(service.findByTokenRecuperacion("token-que-no-existe")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/cart/abandoned/recover/token-que-no-existe"))
            .andExpect(status().isNotFound());
    }
}
