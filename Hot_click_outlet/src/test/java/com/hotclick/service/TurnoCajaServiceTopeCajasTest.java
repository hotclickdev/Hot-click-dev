package com.hotclick.service;

import com.hotclick.controller.TurnoCajaController;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.tenant.TenantLimitChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * H-36: el tope de cajas del plan (max_cajas 1 / 2 / -1) se aplica en el servidor al abrir turno.
 * Una «caja» = un turno ABIERTO a la vez en el negocio.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TurnoCajaService — tope de cajas del plan (H-36)")
class TurnoCajaServiceTopeCajasTest {

    private static final Long EMPRESA_ID = 10L;
    private static final Long USUARIO_ID = 5L;

    @Mock private TurnoCajaRepository turnoCajaRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private EmpresaRepository empresaRepository;
    @Mock private CompanyScope companyScope;

    @InjectMocks private TurnoCajaService service;

    private Empresa empresa;

    @BeforeEach
    void setUp() {
        // Verificador real (lee el plan del negocio por el repositorio simulado).
        ReflectionTestUtils.setField(service, "limitChecker", new TenantLimitChecker(empresaRepository));
        empresa = new Empresa();
        empresa.setId(EMPRESA_ID);
        Usuario usuario = new Usuario();
        usuario.setId(USUARIO_ID);
        lenient().when(turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO")).thenReturn(Optional.empty());
        lenient().when(usuarioRepository.findById(USUARIO_ID)).thenReturn(Optional.of(usuario));
        lenient().when(empresaRepository.findByIdForUpdate(EMPRESA_ID)).thenReturn(Optional.of(empresa));
        lenient().when(empresaRepository.findById(EMPRESA_ID)).thenReturn(Optional.of(empresa));
        lenient().when(turnoCajaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private void planConCajas(int maxCajas) {
        Plan plan = new Plan();
        plan.setNombre("PRUEBA");
        plan.setMaxCajas(maxCajas);
        empresa.setPlan(plan);
    }

    private void cajasAbiertas(long n) {
        when(turnoCajaRepository.countByEmpresa_IdAndEstado(EMPRESA_ID, "ABIERTO")).thenReturn(n);
    }

    @Test
    @DisplayName("plan de 1 caja con un turno ya abierto (de otra persona) → rechaza y no guarda")
    void planUnaCaja_yaOcupada_rechaza() {
        planConCajas(1);
        cajasAbiertas(1);

        assertThatThrownBy(() -> service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0))
            .isInstanceOf(PlanLimitException.class)
            .hasMessageContaining("1 caja abierta")
            .hasMessageContaining("Tu plan");
        verify(turnoCajaRepository, never()).save(any());
    }

    @Test
    @DisplayName("plan de 1 caja sin turnos abiertos → abre")
    void planUnaCaja_libre_abre() {
        planConCajas(1);
        cajasAbiertas(0);

        TurnoCaja t = service.abrirTurno(USUARIO_ID, EMPRESA_ID, 500);

        assertThat(t.getEstado()).isEqualTo("ABIERTO");
        assertThat(t.getMontoInicial()).isEqualTo(500);
    }

    @Test
    @DisplayName("plan de 2 cajas: la segunda abre, la tercera no")
    void planDosCajas() {
        planConCajas(2);
        cajasAbiertas(1);
        assertThat(service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0).getEstado()).isEqualTo("ABIERTO");

        cajasAbiertas(2);
        assertThatThrownBy(() -> service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0))
            .isInstanceOf(PlanLimitException.class)
            .hasMessageContaining("2 cajas abiertas");
    }

    @Test
    @DisplayName("plan sin tope (-1) → abre aunque haya muchas")
    void planIlimitado_abre() {
        planConCajas(-1);
        cajasAbiertas(50);

        assertThat(service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0).getEstado()).isEqualTo("ABIERTO");
    }

    @Test
    @DisplayName("orden de bloqueo: la empresa se bloquea ANTES de comprobar el turno del usuario")
    void bloqueaEmpresaAntesDeComprobarTurno() {
        planConCajas(2);
        cajasAbiertas(0);

        service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0);

        org.mockito.InOrder orden = org.mockito.Mockito.inOrder(empresaRepository, turnoCajaRepository);
        orden.verify(empresaRepository).findByIdForUpdate(EMPRESA_ID);
        orden.verify(turnoCajaRepository).findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO");
        orden.verify(turnoCajaRepository).save(any());
    }

    @Test
    @DisplayName("si el usuario ya tiene turno abierto se devuelve ese (idempotente) y no se crea otro")
    void turnoExistente_devuelveElMismo() {
        planConCajas(2);
        TurnoCaja abierto = new TurnoCaja();
        abierto.setEstado("ABIERTO");
        when(turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO")).thenReturn(Optional.of(abierto));

        TurnoCaja t = service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0);

        assertThat(t).isSameAs(abierto);
        verify(turnoCajaRepository, never()).save(any());
    }

    @Test
    @DisplayName("getTurnoActivo busca el turno en la empresa del contexto, no en otro negocio")
    void getTurnoActivo_filtraPorEmpresaDelContexto() {
        TurnoCaja abierto = new TurnoCaja();
        when(companyScope.getCurrentEmpresaIdOrOwn()).thenReturn(EMPRESA_ID);
        when(turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO"))
            .thenReturn(Optional.of(abierto));

        assertThat(service.getTurnoActivo(USUARIO_ID)).containsSame(abierto);
        verify(turnoCajaRepository).findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO");
    }

    @Test
    @DisplayName("turno ABIERTO en otra empresa no bloquea ni se reutiliza al abrir en esta empresa")
    void turnoAbiertoEnOtraEmpresa_noReutiliza() {
        planConCajas(1);
        cajasAbiertas(0);
        Long EMPRESA_A = 11L;
        // Turno ABIERTO del mismo usuario en el otro negocio: no debe afectar esta apertura.
        TurnoCaja turnoAjeno = new TurnoCaja();
        turnoAjeno.setEstado("ABIERTO");
        lenient().when(turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_A, "ABIERTO"))
            .thenReturn(Optional.of(turnoAjeno));

        TurnoCaja t = service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0);

        assertThat(t.getEstado()).isEqualTo("ABIERTO");
        verify(turnoCajaRepository, never()).findByUsuario_IdAndEstado(anyLong(), any());
        // Nunca consulta el turno del otro negocio (empresa A) ni consulta sin empresa.
        verify(turnoCajaRepository, never())
            .findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_A, "ABIERTO");
    }

    @Test
    @DisplayName("getTurnoActivo(usuarioId, empresaId) consulta el turno solo de esa empresa")
    void getTurnoActivoConEmpresa_filtraPorEmpresa() {
        TurnoCaja abierto = new TurnoCaja();
        when(turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO"))
            .thenReturn(Optional.of(abierto));

        assertThat(service.getTurnoActivo(USUARIO_ID, EMPRESA_ID)).containsSame(abierto);
        verify(turnoCajaRepository).findByUsuario_IdAndEmpresa_IdAndEstado(USUARIO_ID, EMPRESA_ID, "ABIERTO");
    }

    @Test
    @DisplayName("la apertura bloquea la fila del negocio (dos aperturas a la vez no pasan el tope)")
    void bloqueaEmpresa() {
        planConCajas(1);
        cajasAbiertas(0);

        service.abrirTurno(USUARIO_ID, EMPRESA_ID, 0);

        verify(empresaRepository).findByIdForUpdate(EMPRESA_ID);
    }

    @Test
    @DisplayName("controlador: el tope no se convierte en 500 (sube al manejador global → 403 LIMIT_REACHED)")
    void controlador_noDa500() {
        TurnoCajaService mockService = mock(TurnoCajaService.class);
        when(mockService.abrirTurno(anyLong(), anyLong(), anyInt()))
            .thenThrow(new PlanLimitException("tope", "cajas", "plan"));
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.extractUserId("tk")).thenReturn(USUARIO_ID);
        when(jwt.extractEmpresaId("tk")).thenReturn(EMPRESA_ID);
        TurnoCajaController controller = new TurnoCajaController();
        ReflectionTestUtils.setField(controller, "turnoCajaService", mockService);
        ReflectionTestUtils.setField(controller, "jwtUtil", jwt);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer tk");

        Map<String, Object> body = Map.of("montoInicial", 0);
        assertThatThrownBy(() -> controller.abrir(body, req)).isInstanceOf(PlanLimitException.class);
    }
}
