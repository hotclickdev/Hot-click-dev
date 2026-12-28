package com.hotclick.service.consola;

import com.hotclick.exception.EnlaceNoVigenteException;
import com.hotclick.model.Empresa;
import com.hotclick.model.TiendaRapida;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.TiendaRapidaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TiendaRapidaService.aceptar: validaciones del enlace de asignación")
class TiendaRapidaServiceAceptarTest {

    private static final String TOKEN = "tiendaRapidaTokenDePrueba1234567890";

    @Mock private TiendaRapidaRepository rapidas;
    @Mock private EmpresaRepository empresas;
    @Mock private UsuarioRepository usuarios;
    @Mock private MiembroEmpresaRepository miembros;
    @Mock private RolRepository roles;
    @Mock private PlanRepository planes;
    @Mock private PasswordEncoder claves;
    @InjectMocks private TiendaRapidaService service;

    private TiendaRapida fila;

    @BeforeEach
    void setUp() {
        Empresa empresa = new Empresa();
        empresa.setId(9L);
        empresa.setNombreComercial("Tienda Prueba");
        empresa.setCorreoEmpresa("rapida-abc@temporal.hotclick.local");

        Usuario usuario = new Usuario();
        usuario.setId(7L);
        usuario.setCorreo("rapida-abc@temporal.hotclick.local");
        usuario.setIdentificacion("TMP000000000");

        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        fila = new TiendaRapida();
        fila.setEmpresa(empresa);
        fila.setUsuario(usuario);
        fila.setPersona("Dueno Titular");
        fila.setTelefono("88887777");
        fila.setDias(30);
        fila.setVence(ahora.plusDays(30));
        fila.setEnlaceVence(ahora.plusHours(72));
        fila.setEstado(TiendaRapidaReglas.ESPERANDO);
        fila.setCreada(ahora);
    }

    private void prepararConsumo(int vecesConsumidas) {
        when(rapidas.findByTokenHash(TiendaRapidaReglas.hashToken(TOKEN))).thenReturn(Optional.of(fila));
        when(rapidas.consumir(any(), any(LocalDateTime.class))).thenReturn(vecesConsumidas);
        when(rapidas.findById(any())).thenReturn(Optional.of(fila));
    }

    @Test
    void sinAceptacionRechaza() {
        assertThatThrownBy(() -> service.aceptar(TOKEN, false, null, "ip",
                "Ana Perez", "1-1234-0567", "ana@correo.com", "88887777"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("aceptar ser el dueño o representante legal");
    }

    @Test
    void tokenConsumidoDosVecesLanzaEnlaceNoVigente() {
        when(rapidas.findByTokenHash(TiendaRapidaReglas.hashToken(TOKEN))).thenReturn(Optional.of(fila));
        when(rapidas.consumir(any(), any(LocalDateTime.class))).thenReturn(1, 0);
        when(rapidas.findById(any())).thenReturn(Optional.of(fila));
        when(usuarios.findAllByCorreoIgnoreCase("ana@correo.com")).thenReturn(List.of());
        when(empresas.existsByCorreoEmpresaIgnoreCase("ana@correo.com")).thenReturn(false);
        when(usuarios.existsByIdentificacion("112340567")).thenReturn(false);
        when(claves.encode(anyString())).thenReturn("hash");

        Map<String, Object> primera = service.aceptar(TOKEN, true, null, "ip",
            "Ana Perez", "1-1234-0567", "ana@correo.com", "88887777");
        assertThat(primera.get("siguiente")).isEqualTo("DEFINIR_CLAVE");

        fila.setEstado(TiendaRapidaReglas.ESPERANDO);
        assertThatThrownBy(() -> service.aceptar(TOKEN, true, null, "ip",
                "Ana Perez", "1-1234-0567", "ana@correo.com", "88887777"))
            .isInstanceOf(EnlaceNoVigenteException.class)
            .hasMessageContaining("ya se usó");
    }

    @Test
    void correoDeOtraCuentaRechaza() {
        prepararConsumo(1);
        when(usuarios.findAllByCorreoIgnoreCase("ana@correo.com")).thenReturn(List.of(new Usuario()));

        assertThatThrownBy(() -> service.aceptar(TOKEN, true, null, "ip",
                "Ana Perez", "1-1234-0567", "ana@correo.com", "88887777"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(TiendaRapidaService.CORREO_NO_DISPONIBLE);
    }

    @Test
    void cedulaYaRegistradaRechaza() {
        prepararConsumo(1);
        when(usuarios.findAllByCorreoIgnoreCase("ana@correo.com")).thenReturn(List.of());
        when(empresas.existsByCorreoEmpresaIgnoreCase("ana@correo.com")).thenReturn(false);
        when(usuarios.existsByIdentificacion("112340567")).thenReturn(true);

        assertThatThrownBy(() -> service.aceptar(TOKEN, true, null, "ip",
                "Ana Perez", "1-1234-0567", "ana@correo.com", "88887777"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Esa cédula ya está registrada.");
    }
}
