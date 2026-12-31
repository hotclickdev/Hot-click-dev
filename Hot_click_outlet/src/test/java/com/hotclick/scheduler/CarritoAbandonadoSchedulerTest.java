package com.hotclick.scheduler;

import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.CarritoAbandonado;
import com.hotclick.service.CarritoAbandonadoService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@DisplayName("Scheduler de carritos abandonados")
class CarritoAbandonadoSchedulerTest {

    private CarritoAbandonadoService cartService;
    private NotificacionEmailService emailService;
    private CarritoAbandonadoScheduler scheduler;

    @BeforeEach
    void setUp() throws Exception {
        cartService = mock(CarritoAbandonadoService.class);
        emailService = mock(NotificacionEmailService.class);
        scheduler = new CarritoAbandonadoScheduler();

        Field svcField = CarritoAbandonadoScheduler.class.getDeclaredField("cartService");
        svcField.setAccessible(true);
        svcField.set(scheduler, cartService);

        Field mailField = CarritoAbandonadoScheduler.class.getDeclaredField("emailService");
        mailField.setAccessible(true);
        mailField.set(scheduler, emailService);

        Field hoursField = CarritoAbandonadoScheduler.class.getDeclaredField("hoursToWait");
        hoursField.setAccessible(true);
        hoursField.setInt(scheduler, 1);

        Field urlField = CarritoAbandonadoScheduler.class.getDeclaredField("appUrl");
        urlField.setAccessible(true);
        urlField.set(scheduler, "https://hotclick.lat");
    }

    private CarritoAbandonado carrito(Long id, String email, int hoursOld) {
        CarritoAbandonado c = new CarritoAbandonado();
        c.setId(id);
        c.setSessionId("sesion-" + id);
        c.setItems("[{\"productoId\":1,\"cantidad\":1,\"precio\":1000,\"nombre\":\"Taza\"}]");
        c.setEmail(email);
        c.setTokenRecuperacion("token-" + id);
        c.setCreatedAt(LocalDateTime.now(Constants.ZONA_CR).minusHours(hoursOld));
        return c;
    }

    private List<CarritoAbandonadoRequestDTO.CartItemDTO> itemsDtos() {
        CarritoAbandonadoRequestDTO.CartItemDTO dto = new CarritoAbandonadoRequestDTO.CartItemDTO();
        dto.setProductoId(1L);
        dto.setCantidad(1);
        dto.setPrecio(1000);
        dto.setNombre("Taza");
        return List.of(dto);
    }

    @Test
    @DisplayName("Sin pendientes: no envía correo y sale sin error")
    void sinPendientesNoHaceNada() {
        when(cartService.findPendientesAntiguos(1)).thenReturn(List.of());

        assertDoesNotThrow(() -> scheduler.procesarCarritosAbandonados());

        verifyNoInteractions(emailService);
        verify(cartService, never()).marcarEmailEnviado(any());
        verify(cartService, never()).marcarVencido(any());
    }

    @Test
    @DisplayName("Carrito con correo: envía recuperación y marca email enviado")
    void carritoConCorreoEnviaEmail() {
        CarritoAbandonado c = carrito(10L, "cliente@ejemplo.com", 5);
        List<CarritoAbandonadoRequestDTO.CartItemDTO> dtos = itemsDtos();
        when(cartService.findPendientesAntiguos(1)).thenReturn(List.of(c));
        when(cartService.itemsConDisponibilidad(anyString())).thenReturn(dtos);

        scheduler.procesarCarritosAbandonados();

        verify(emailService).enviarRecuperacionCarrito(
            eq("cliente@ejemplo.com"), eq("token-10"), eq(dtos), eq("https://hotclick.lat"));
        verify(cartService).marcarEmailEnviado(10L);
        verify(cartService, never()).marcarVencido(any());
    }

    @Test
    @DisplayName("Carrito sin correo de 25 h: se marca vencido y no envía correo")
    void carritoSinCorreoVencido() {
        CarritoAbandonado c = carrito(11L, null, 25);
        when(cartService.findPendientesAntiguos(1)).thenReturn(List.of(c));
        when(cartService.itemsConDisponibilidad(anyString())).thenReturn(itemsDtos());

        scheduler.procesarCarritosAbandonados();

        verify(cartService).marcarVencido(11L);
        verifyNoInteractions(emailService);
        verify(cartService, never()).marcarEmailEnviado(any());
    }

    @Test
    @DisplayName("Carrito sin correo de 2 h: ni correo ni vencido")
    void carritoSinCorreoRecienteNoSeMarca() {
        CarritoAbandonado c = carrito(12L, null, 2);
        when(cartService.findPendientesAntiguos(1)).thenReturn(List.of(c));
        when(cartService.itemsConDisponibilidad(anyString())).thenReturn(itemsDtos());

        scheduler.procesarCarritosAbandonados();

        verify(cartService, never()).marcarVencido(any());
        verifyNoInteractions(emailService);
        verify(cartService, never()).marcarEmailEnviado(any());
    }

    @Test
    @DisplayName("Fallo del correo del primer carrito no impide procesar el segundo")
    void falloEnPrimerCorreoNoDetieneElResto() {
        CarritoAbandonado c1 = carrito(20L, "uno@ejemplo.com", 5);
        CarritoAbandonado c2 = carrito(21L, "dos@ejemplo.com", 5);
        when(cartService.findPendientesAntiguos(1)).thenReturn(List.of(c1, c2));
        when(cartService.itemsConDisponibilidad(anyString())).thenReturn(itemsDtos());
        doThrow(new IllegalStateException("boom"))
            .when(emailService)
            .enviarRecuperacionCarrito(eq("uno@ejemplo.com"), anyString(), anyList(), anyString());

        assertDoesNotThrow(() -> scheduler.procesarCarritosAbandonados());

        verify(cartService, times(2)).itemsConDisponibilidad(anyString());
        verify(emailService, times(2)).enviarRecuperacionCarrito(
            anyString(), anyString(), anyList(), anyString());
        verify(cartService, never()).marcarEmailEnviado(20L);
        verify(cartService).marcarEmailEnviado(21L);
    }
}
