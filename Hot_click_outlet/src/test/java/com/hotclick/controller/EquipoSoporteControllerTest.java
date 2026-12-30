package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EquipoService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.auth.AdminDosPasosPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** D216: invitar al equipo como soporte (admin real, sesión de soporte en escritura, 2FA fresco, solo LECTOR). */
@DisplayName("EquipoSoporteController")
class EquipoSoporteControllerTest {

    private static final long EMPRESA = 7L;
    private static final String MOTIVO = "Cliente no pudo agregar a su empleado";

    private final CompanyScope scope = mock(CompanyScope.class);
    private final EquipoService equipo = mock(EquipoService.class);
    private final TwoFactorService dosPasos = mock(TwoFactorService.class);
    private final AdminDosPasosPolicy politica = mock(AdminDosPasosPolicy.class);
    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
    private final MiembroEmpresaRepository miembros = mock(MiembroEmpresaRepository.class);
    private final EmpresaRepository empresas = mock(EmpresaRepository.class);
    private final NotificacionEmailService correo = mock(NotificacionEmailService.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final Usuario admin = mock(Usuario.class);
    private final EquipoSoporteController controller = new EquipoSoporteController();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "equipoService", equipo);
        ReflectionTestUtils.setField(controller, "twoFactorService", dosPasos);
        ReflectionTestUtils.setField(controller, "adminDosPasosPolicy", politica);
        ReflectionTestUtils.setField(controller, "auditoria", auditoria);
        ReflectionTestUtils.setField(controller, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(controller, "empresaRepository", empresas);
        ReflectionTestUtils.setField(controller, "notificacionEmailService", correo);
        ReflectionTestUtils.setField(controller, "usuarioRepository", usuarios);
        when(usuarios.findByCorreo(anyString())).thenReturn(Optional.empty());
        when(admin.getCorreo()).thenReturn("Admin@Hotclick.lat ");
        when(equipo.invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any())).thenReturn(true);

        Rol rolAdmin = mock(Rol.class);
        when(rolAdmin.getNombreRol()).thenReturn("ADMIN");
        when(admin.getRoles()).thenReturn(List.of(rolAdmin));
        when(admin.getId()).thenReturn(1L);
        when(admin.hasTotpEnabled()).thenReturn(true);
        when(scope.isImpersonating()).thenReturn(true);
        when(scope.isImpersonationWriteMode()).thenReturn(true);
        when(scope.getCurrentUser()).thenReturn(admin);
        when(scope.getCurrentEmpresaId()).thenReturn(EMPRESA);
        when(scope.motivoEscrituraSoporte()).thenReturn(MOTIVO);
        when(scope.sesionSoporteActual()).thenReturn("ses-1");
        when(dosPasos.verifyCodeWithReplayProtection(admin, "123456")).thenReturn(true);

        Empresa emp = mock(Empresa.class);
        when(emp.getNombreComercial()).thenReturn("Tienda Ana");
        when(empresas.findById(EMPRESA)).thenReturn(Optional.of(emp));
        Usuario dueno = mock(Usuario.class);
        when(dueno.getCorreo()).thenReturn("dueno@ejemplo.cr");
        when(dueno.getNombre()).thenReturn("Dora");
        MiembroEmpresa m = mock(MiembroEmpresa.class);
        when(m.getRolEnEmpresa()).thenReturn("PROPIETARIO");
        when(m.getUsuario()).thenReturn(dueno);
        when(miembros.findByEmpresaIdAndEstado(EMPRESA, 1)).thenReturn(List.of(m));
    }

    private Map<String, String> cuerpo() {
        Map<String, String> b = new HashMap<>();
        b.put("nombre", "Luis Mora");
        b.put("correo", "Luis@Ejemplo.cr");
        b.put("codigo2fa", "123456");
        return b;
    }

    private static String msg(ResponseEntity<?> r) {
        return ((com.hotclick.dto.ResponseDTO) r.getBody()).getMessage();
    }

    private void sinEfectos(ResponseEntity<?> r, int status) {
        assertThat(r.getStatusCode().value()).isEqualTo(status);
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
        verify(correo, never()).enviarAvisoSoporteInvitoMiembro(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("modo lectura: 403, no invita")
    void lectura() {
        when(scope.isImpersonationWriteMode()).thenReturn(false);
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("sin sesión de soporte (usuario normal del negocio): 403")
    void noSoporte() {
        when(scope.isImpersonating()).thenReturn(false);
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("sesión de soporte pero la cuenta real no es ADMIN: 403")
    void noAdmin() {
        when(admin.getRoles()).thenReturn(List.of());
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("sin motivo de escritura en el token: 403")
    void sinMotivo() {
        when(scope.motivoEscrituraSoporte()).thenReturn(null);
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("sin código 2FA o con código malo: 403 y no se audita ni invita")
    void sinCodigo() {
        Map<String, String> b = cuerpo();
        b.remove("codigo2fa");
        sinEfectos(controller.invitar(b), 403);
        b.put("codigo2fa", "000000");
        sinEfectos(controller.invitar(b), 403);
        verify(auditoria, never()).registrar(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("admin sin app de autenticación: 403")
    void sinApp() {
        when(admin.hasTotpEnabled()).thenReturn(false);
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("política de 2FA del admin no cumplida: 403")
    void politica() {
        when(politica.exigeSegundoFactor(admin)).thenReturn(true);
        sinEfectos(controller.invitar(cuerpo()), 403);
    }

    @Test
    @DisplayName("con todos los requisitos: 200, rol LECTOR aunque el cliente pida ADMIN, auditoría y aviso al dueño")
    void exito() {
        Map<String, String> b = cuerpo();
        b.put("rolEnEmpresa", "ADMIN");

        ResponseEntity<?> r = controller.invitar(b);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(equipo).invitar(eq(EMPRESA), eq("Luis Mora"), eq("luis@ejemplo.cr"), eq("00000000"), eq("LECTOR"), eq(1L));
        ArgumentCaptor<String> detalle = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq("SOPORTE_INVITA_MIEMBRO"), eq("EMPRESA"), eq(EMPRESA), eq(EMPRESA), detalle.capture());
        assertThat(detalle.getValue()).contains(MOTIVO).contains("solo lectura")
            .doesNotContain("luis@ejemplo.cr").doesNotContain("123456");
        ArgumentCaptor<String> res = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrarAccionAdmin(eq("SOPORTE_INVITA_RESULTADO"), eq("EMPRESA"), eq(EMPRESA), eq(EMPRESA), res.capture());
        assertThat(res.getValue()).contains("EMITIDA").doesNotContain("NO_EMITIDA").doesNotContain("luis@ejemplo.cr");
        verify(correo).enviarAvisoSoporteInvitoMiembro(eq("dueno@ejemplo.cr"), eq("Dora"), eq("Tienda Ana"),
            eq("Luis Mora"), anyString());
    }

    @Test
    @DisplayName("rol CAJERO o ADMIN en el cuerpo nunca se usa")
    void rolIgnorado() {
        for (String rol : List.of("CAJERO", "EDITOR", "ADMIN", "PROPIETARIO")) {
            Map<String, String> b = cuerpo();
            b.put("rolEnEmpresa", rol);
            assertThat(controller.invitar(b).getStatusCode().value()).isEqualTo(200);
        }
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), eq("CAJERO"), any());
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), eq("ADMIN"), any());
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), eq("EDITOR"), any());
    }

    @Test
    @DisplayName("si el cupo del plan se agotó, el servicio lanza y no se avisa al dueño")
    void cupo() {
        doThrow(new IllegalStateException("cupo")).when(equipo)
            .invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
        try {
            controller.invitar(cuerpo());
        } catch (IllegalStateException esperado) {
            // el manejador global lo traduce a la respuesta de error
        }
        verify(correo, never()).enviarAvisoSoporteInvitoMiembro(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("si no se emitió invitación: no se avisa al dueño, la auditoría dice NO_EMITIDA y la respuesta es idéntica")
    void noEmitida() {
        ResponseEntity<?> emitida = controller.invitar(cuerpo());
        when(equipo.invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any())).thenReturn(false);
        org.mockito.Mockito.clearInvocations(correo, auditoria);

        ResponseEntity<?> noEmitida = controller.invitar(cuerpo());

        assertThat(noEmitida.getStatusCode()).isEqualTo(emitida.getStatusCode());
        assertThat(msg(noEmitida)).isEqualTo(msg(emitida));
        assertThat(((com.hotclick.dto.ResponseDTO) noEmitida.getBody()).isSuccess()).isEqualTo(((com.hotclick.dto.ResponseDTO) emitida.getBody()).isSuccess());
        verify(correo, never()).enviarAvisoSoporteInvitoMiembro(any(), any(), any(), any(), any());
        ArgumentCaptor<String> res = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrar(eq("SOPORTE_INVITA_MIEMBRO"), any(), any(), any(), anyString());
        verify(auditoria).registrarAccionAdmin(eq("SOPORTE_INVITA_RESULTADO"), any(), any(), any(), res.capture());
        assertThat(res.getValue()).contains("NO_EMITIDA");
    }

    @Test
    @DisplayName("si la auditoría de intento falla, no se invita")
    void auditoriaFallaNoInvita() {
        doThrow(new IllegalStateException("db")).when(auditoria).registrar(anyString(), any(), any(), any(), anyString());
        try {
            controller.invitar(cuerpo());
        } catch (IllegalStateException esperado) {
            // sin fila de auditoría no hay invitación
        }
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("rechaza invitar el correo del propio admin (sin mayúsculas ni espacios) y no deja efectos")
    void rechazaCorreoPropio() {
        Map<String, String> b = cuerpo();
        b.put("correo", "  ADMIN@hotclick.LAT ");
        sinEfectos(controller.invitar(b), 403);
        verify(auditoria, never()).registrar(anyString(), any(), any(), any(), anyString());
    }

    @Test
    @DisplayName("rechaza invitar una cuenta con rol ADMIN o de personal de plataforma, con el mismo mensaje")
    void rechazaCuentasDePlataforma() {
        for (String rolNombre : List.of("ADMIN", "SUPPORT", "FINANCE", "TRUST")) {
            Rol rol = mock(Rol.class);
            when(rol.getNombreRol()).thenReturn(rolNombre);
            Usuario otro = mock(Usuario.class);
            when(otro.getRoles()).thenReturn(List.of(rol));
            when(usuarios.findByCorreo("luis@ejemplo.cr")).thenReturn(Optional.of(otro));
            ResponseEntity<?> r = controller.invitar(cuerpo());
            assertThat(r.getStatusCode().value()).isEqualTo(403);
            assertThat(msg(r)).contains(EquipoSoporteController.MSG_NO_INVITABLE);
        }
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("una cuenta normal existente (EMPRENDEDOR) sí se puede invitar")
    void cuentaNormalSiSePuede() {
        Rol rol = mock(Rol.class);
        when(rol.getNombreRol()).thenReturn("EMPRENDEDOR");
        Usuario otro = mock(Usuario.class);
        when(otro.getRoles()).thenReturn(List.of(rol));
        when(usuarios.findByCorreo("luis@ejemplo.cr")).thenReturn(Optional.of(otro));
        assertThat(controller.invitar(cuerpo()).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("nombre con enlace o dominio se rechaza con mensaje claro")
    void nombreConEnlace() {
        for (String n : List.of("Visita http://malo.cr", "Luis www.malo", "Luis malo.com", "x://y")) {
            Map<String, String> b = cuerpo();
            b.put("nombre", n);
            ResponseEntity<?> r = controller.invitar(b);
            assertThat(r.getStatusCode().value()).isEqualTo(400);
            assertThat(msg(r)).contains("enlaces");
        }
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("el endpoint viejo de invitar SIGUE dando 403 en soporte")
    void endpointViejoSigueDenegando() {
        EquipoController viejo = new EquipoController();
        PropietarioGuard guard = mock(PropietarioGuard.class);
        ReflectionTestUtils.setField(viejo, "companyScope", scope);
        ReflectionTestUtils.setField(viejo, "equipoService", equipo);
        ReflectionTestUtils.setField(viejo, "propietarioGuard", guard);
        when(scope.isEmprendedor()).thenReturn(true);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(EMPRESA);
        when(guard.puedeEditarNegocio(EMPRESA)).thenReturn(true); // soporte con escritura: edita, pero no invita por aquí

        Map<String, String> b = cuerpo();
        b.put("rolEnEmpresa", "LECTOR");
        assertThat(viejo.invitar(b).getStatusCode().value()).isEqualTo(403);
        verify(equipo, never()).invitar(anyLong(), anyString(), anyString(), anyString(), anyString(), any());
    }
}
