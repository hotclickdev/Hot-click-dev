package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.TicketSoporteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@DisplayName("Asesor: escalar a soporte (etiqueta, enmascarado, tope de 3 casos al día)")
class AsesorSoporteServiceTest {

    private TicketSoporteService tickets;
    private AsesorSoporteService servicio;

    @BeforeEach
    void setUp() {
        tickets = mock(TicketSoporteService.class);
        when(tickets.crear(anyString(), anyString(), any())).thenReturn(Map.of("id", 1284L, "estado", "ABIERTO"));
        EmpresaRepository empresas = mock(EmpresaRepository.class);
        Empresa e = new Empresa();
        e.setNombreEmpresa("Café Marta");
        when(empresas.findById(anyLong())).thenReturn(Optional.of(e));
        servicio = new AsesorSoporteService();
        ReflectionTestUtils.setField(servicio, "ticketService", tickets);
        ReflectionTestUtils.setField(servicio, "empresaRepository", empresas);
        ReflectionTestUtils.setField(servicio, "rateLimiter", new RateLimiterEnMemoria());
    }

    private static AsesorAcceso usuario(long id) {
        return new AsesorAcceso(7L, id, "PROPIETARIO", Set.of("pos"));
    }

    @Test
    void creaElTicketConEtiquetaContextoYTextoEnmascarado() {
        var r = servicio.enviar(usuario(1), "Error en factura",
            "No logro activar la factura. Mi clave: Secreto99 y mi correo marta@cafe.cr", "Opciones > Factura", "2026-12-27");
        assertThat(r.http()).isEqualTo(200);
        ArgumentCaptor<String> titulo = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> desc = ArgumentCaptor.forClass(String.class);
        verify(tickets).crear(titulo.capture(), desc.capture(), isNull());
        assertThat(titulo.getValue()).startsWith("[ASESOR] ");
        assertThat(desc.getValue()).contains("Origen: Asesor", "Rol: PROPIETARIO", "Pantalla: Opciones > Factura", "Versión: 2026-12-27")
            .doesNotContain("Secreto99").doesNotContain("marta@cafe.cr").contains(AsesorEnmascarado.OCULTO);
    }

    @Test
    void pantallaConCaracteresRarosNoEntraAlContexto() {
        servicio.enviar(usuario(1), "t", "r", "<script>x</script>", "1.0");
        ArgumentCaptor<String> desc = ArgumentCaptor.forClass(String.class);
        verify(tickets).crear(anyString(), desc.capture(), any());
        assertThat(desc.getValue()).contains("Pantalla: -").doesNotContain("<script>");
    }

    @Test
    void maximoTresCasosAlDiaPorNegocio() {
        for (long u = 1; u <= 3; u++) assertThat(servicio.enviar(usuario(u), "t", "r", null, null).http()).isEqualTo(200);
        var cuarto = servicio.enviar(usuario(4), "t", "r", null, null);
        assertThat(cuarto.http()).isEqualTo(429);
        assertThat(cuarto.mensaje()).isEqualTo(AsesorMensajes.TOPE_SOPORTE);
        verify(tickets, times(3)).crear(anyString(), anyString(), any());
    }

    @Test
    void b5_unFalloEnCrearNoGastaMinutoNiDia() {
        when(tickets.crear(anyString(), anyString(), any())).thenThrow(new IllegalArgumentException("fallo"));
        for (int i = 0; i < 4; i++) {
            try { servicio.enviar(usuario(1), "t", "r", null, null); } catch (IllegalArgumentException esperado) { /* se reintenta */ }
        }
        // Cuatro intentos fallidos del mismo usuario: ningún tope se consumió.
        doReturn(Map.of("id", 5L, "estado", "ABIERTO")).when(tickets).crear(anyString(), anyString(), any());
        assertThat(servicio.enviar(usuario(1), "t", "r", null, null).http()).isEqualTo(200);
        for (long u = 2; u <= 3; u++) assertThat(servicio.enviar(usuario(u), "t", "r", null, null).http()).isEqualTo(200);
        assertThat(servicio.enviar(usuario(4), "t", "r", null, null).http()).isEqualTo(429);
    }

    @Test
    void b5_elTopeDelDiaNoGastaElMinutoDelUsuario() {
        for (long u = 1; u <= 3; u++) servicio.enviar(usuario(u), "t", "r", null, null);
        assertThat(servicio.enviar(usuario(9), "t", "r", null, null).http()).isEqualTo(429);
        var limiter = (RateLimiterEnMemoria) ReflectionTestUtils.getField(servicio, "rateLimiter");
        assertThat(limiter.cuentas).doesNotContainKey("asesor:soporte:min:u9");
    }

    @Test
    void unCasoPorMinutoPorUsuario() {
        assertThat(servicio.enviar(usuario(1), "t", "r", null, null).http()).isEqualTo(200);
        assertThat(servicio.enviar(usuario(1), "t", "r", null, null).http()).isEqualTo(429);
    }

    @Test
    void textoVacioNoCreaNadaNiGastaTope() {
        assertThat(servicio.enviar(usuario(1), "  ", "r", null, null).http()).isEqualTo(400);
        verify(tickets, never()).crear(anyString(), anyString(), any());
    }
}
