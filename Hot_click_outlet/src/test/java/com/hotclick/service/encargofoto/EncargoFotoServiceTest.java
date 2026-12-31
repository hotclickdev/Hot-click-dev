package com.hotclick.service.encargofoto;

import com.hotclick.model.SolicitudServicio;
import com.hotclick.model.Usuario;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("[NEGOCIO] Encargos desde /buscar/foto: interruptor, moderación, cupo y guardado")
class EncargoFotoServiceTest {

    private EncargoFotoConfig config;
    private EncargoFotoAlmacen almacen;
    private EncargoFotoNegocios negocios;
    private EncargoFotoCorreo correo;
    private SolicitudServicioRepository solicitudes;
    private UsuarioRepository usuarios;
    private SolicitudServicioFotos fotos;
    private TextModerationService moderacion;
    private RateLimiter limiter;
    private EncargoFotoAvisoAdmin avisoAdmin;
    private EncargoFotoService servicio;

    @BeforeEach
    void setUp() {
        config = mock(EncargoFotoConfig.class);
        almacen = mock(EncargoFotoAlmacen.class);
        negocios = mock(EncargoFotoNegocios.class);
        correo = mock(EncargoFotoCorreo.class);
        solicitudes = mock(SolicitudServicioRepository.class);
        usuarios = mock(UsuarioRepository.class);
        fotos = mock(SolicitudServicioFotos.class);
        moderacion = mock(TextModerationService.class);
        limiter = mock(RateLimiter.class);
        avisoAdmin = mock(EncargoFotoAvisoAdmin.class);
        servicio = new EncargoFotoService(config, almacen, negocios, correo, solicitudes, usuarios, fotos,
            moderacion, limiter, avisoAdmin);
        when(config.habilitado()).thenReturn(true);
    }

    @Test
    @DisplayName("Sin el interruptor encendido, todo responde 404")
    void exigirHabilitado_apagado_lanza404() {
        when(config.habilitado()).thenReturn(false);
        assertThatThrownBy(() -> servicio.exigirHabilitado())
            .isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("Texto rechazado por moderación: no se guarda nada")
    void crear_descripcionInsegura_lanzaIllegalArgument_yNoPersiste() {
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(false, "inseguro"));

        assertThatThrownBy(() -> servicio.crear(peticion(), null, "1.2.3.4"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Revisá el texto del encargo");

        verify(almacen, never()).crear(any(), any());
    }

    @Test
    @DisplayName("Cuenta sin cupo diario: 429 y no persiste")
    void crear_cuentaSinCupo_lanza429_yNoPersiste() {
        Usuario usuario = new Usuario();
        usuario.setId(7L);
        when(usuarios.findByCorreo("comprador@example.com")).thenReturn(Optional.of(usuario));
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(true, "ok"));
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> servicio.crear(peticion(), "comprador@example.com", "1.2.3.4"))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        verify(almacen, never()).crear(any(), any());
    }

    @Test
    @DisplayName("Invitado sin cupo por IP: 429 y no persiste")
    void crear_invitadoSinCupo_lanza429_yNoPersiste() {
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(true, "ok"));
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> servicio.crear(peticion(), null, "1.2.3.4"))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        verify(almacen, never()).crear(any(), any());
    }

    @Test
    @DisplayName("Camino feliz: resuelve negocios, guarda, avisa al admin y devuelve el id")
    void crear_caminoFeliz_guardaYAvisa() {
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(true, "ok"));
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(negocios.resolver(Set.of())).thenReturn(List.of());
        SolicitudServicio guardada = new SolicitudServicio();
        guardada.setId(42L);
        when(almacen.crear(any(SolicitudServicio.class), any())).thenReturn(guardada);

        Long id = servicio.crear(peticion(), null, "1.2.3.4");

        assertThat(id).isEqualTo(42L);
        ArgumentCaptor<SolicitudServicio> captor = ArgumentCaptor.forClass(SolicitudServicio.class);
        verify(almacen).crear(captor.capture(), any());
        assertThat(captor.getValue().getOrigen()).isEqualTo(SolicitudServicio.ORIGEN_FOTO);
        verify(avisoAdmin).nuevo(42L);
    }

    private EncargoFotoEntrada.Peticion peticion() {
        return new EncargoFotoEntrada.Peticion("Busco una taza azul de cerámica", 1, 5000, null,
            "comprador@example.com", null, null, null, true, false, null, null);
    }
}
