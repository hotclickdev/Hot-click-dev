package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.InvitacionEquipo;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.InvitacionEquipoRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

/** Respaldo defensivo al crear la cuenta: telefono de la invitación null/vacio ⇒ 00000000 y nunca supera 20 caracteres. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("InvitacionEquipoService.aceptarCuentaNueva: telefono del nuevo Usuario")
class InvitacionEquipoServiceTest {

    @Mock InvitacionEquipoRepository invitaciones;
    @Mock UsuarioRepository usuarioRepository;
    @Mock RolRepository rolRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock MiembroEmpresaRepository miembroEmpresaRepository;
    @Mock EmpresaRepository empresaRepository;
    @Mock TenantService tenantService;
    @Mock SesionesUsuarioService sesionesUsuarioService;
    @Mock OtpService otpService;
    @Mock com.hotclick.repository.WebAuthnCredentialRepository webAuthnCredentialRepository;
    @Mock com.hotclick.repository.TelegramVinculacionRepository telegramVinculacionRepository;
    @InjectMocks InvitacionEquipoService servicio;

    private InvitacionEquipo inv;

    @BeforeEach
    void setUp() {
        Empresa emp = new Empresa();
        emp.setId(7L);
        inv = new InvitacionEquipo();
        ReflectionTestUtils.setField(inv, "id", 1L);
        inv.setEmpresa(emp);
        inv.setCorreo("nueva@test.cr");
        inv.setNombre("Persona Nueva");
        inv.setRolEnEmpresa("EDITOR");
        inv.setVenceEn(LocalDateTime.now(Constants.ZONA_CR).plusDays(1));
        when(invitaciones.findByTokenHash(any())).thenReturn(Optional.of(inv));
        when(invitaciones.consumir(anyLong(), any())).thenReturn(1);
        when(empresaRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(emp));
        Rol rolEmp = new Rol();
        rolEmp.setNombreRol(Constants.ROL_EMPRENDEDOR);
        when(rolRepository.findByNombreRol(Constants.ROL_EMPRENDEDOR)).thenReturn(Optional.of(rolEmp));
        when(miembroEmpresaRepository.countEmpresasByUsuarioId(anyLong())).thenReturn(0L);
        when(usuarioRepository.findByCorreo("nueva@test.cr")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("hash");
    }

    @Test
    @DisplayName("telefono null de la invitación ⇒ Usuario con 00000000")
    void telefonoNull() {
        inv.setTelefono(null);
        servicio.aceptarCuentaNueva("tok", "Clave12345");
        assertThat(telefonoGuardado()).isEqualTo("00000000");
    }

    @Test
    @DisplayName("telefono en blanco de la invitación ⇒ Usuario con 00000000")
    void telefonoBlanco() {
        inv.setTelefono("   ");
        servicio.aceptarCuentaNueva("tok", "Clave12345");
        assertThat(telefonoGuardado()).isEqualTo("00000000");
    }

    @Test
    @DisplayName("telefono largo se recorta a 20 caracteres (columna usuario.telefono)")
    void telefonoLargoSeRecorta() {
        inv.setTelefono("8888-8888-8888-88889999");
        servicio.aceptarCuentaNueva("tok", "Clave12345");
        assertThat(telefonoGuardado()).isEqualTo("8888-8888-8888-88889");
    }

    @Test
    @DisplayName("telefono normal se respeta")
    void telefonoNormal() {
        inv.setTelefono(" 88887777 ");
        servicio.aceptarCuentaNueva("tok", "Clave12345");
        assertThat(telefonoGuardado()).isEqualTo("88887777");
    }

    private String telefonoGuardado() {
        Usuario[] guardado = new Usuario[1];
        org.mockito.Mockito.verify(usuarioRepository).save(org.mockito.ArgumentMatchers.argThat(u -> {
            guardado[0] = u;
            return true;
        }));
        return guardado[0].getTelefono();
    }
}
