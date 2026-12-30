package com.hotclick.service.pos;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Sesión QR: el clienteId debe ser de la cartera del negocio")
class PosQrSessionClienteCarteraTest {

    @Mock UsuarioRepository usuarioRepo;
    @Mock CrmAccessGuard crmAccessGuard;
    @InjectMocks PosQrSessionService service;

    @Test
    void clientePropioPasa() {
        Usuario u = new Usuario();
        u.setId(5L);
        when(usuarioRepo.findById(5L)).thenReturn(Optional.of(u));
        when(crmAccessGuard.clientePerteneceAEmpresa(u, 1L)).thenReturn(true);
        assertThatCode(() -> service.exigirClienteDeLaCartera(5L, 1L)).doesNotThrowAnyException();
    }

    @Test
    void clienteAjeno404() {
        Usuario u = new Usuario();
        u.setId(6L);
        when(usuarioRepo.findById(6L)).thenReturn(Optional.of(u));
        when(crmAccessGuard.clientePerteneceAEmpresa(u, 1L)).thenReturn(false);
        assertThatThrownBy(() -> service.exigirClienteDeLaCartera(6L, 1L))
            .isInstanceOf(RecursoNoEncontradoException.class).hasMessage("Cliente no encontrado");
    }

    @Test
    void clienteInexistente404ConElMismoTexto() {
        when(usuarioRepo.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.exigirClienteDeLaCartera(7L, 1L))
            .isInstanceOf(RecursoNoEncontradoException.class).hasMessage("Cliente no encontrado");
    }

    @Test
    void sinClientePasaSinConsultar() {
        assertThatCode(() -> service.exigirClienteDeLaCartera(null, 1L)).doesNotThrowAnyException();
        verifyNoInteractions(usuarioRepo, crmAccessGuard);
    }
}
