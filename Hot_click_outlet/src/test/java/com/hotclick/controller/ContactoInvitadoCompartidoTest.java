package com.hotclick.controller;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** La cuenta de invitado la comparten los negocios: cada uno ve el teléfono escrito en sus pedidos. */
class ContactoInvitadoCompartidoTest {

    @Test
    void buscarClienteNoMuestraElTelefonoGuardadoEnLaCuentaDeInvitado() {
        Usuario invitado = new Usuario();
        invitado.setIdentificacion("GUEST-1");
        invitado.setNombre("Invitado");
        invitado.setTelefono("61111111");
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        when(usuarios.buscarClientesByEmpresa(any(), any(), any())).thenReturn(List.of(invitado));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        // Toda consulta de lista sobre pedidos devuelve el teléfono escrito en el pedido de ese negocio.
        Answer<Object> pedidosDelNegocio = i -> i.getMethod().isDefault() ? i.callRealMethod()
            : List.class.isAssignableFrom(i.getMethod().getReturnType()) ? List.of("70000000")
            : Mockito.RETURNS_DEFAULTS.answer(i);
        AdminAsignarController controller = new AdminAsignarController();
        ReflectionTestUtils.setField(controller, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        if (org.springframework.util.ReflectionUtils.findField(AdminAsignarController.class, "pedidoRepository") != null) {
            ReflectionTestUtils.setField(controller, "pedidoRepository", mock(PedidoRepository.class, pedidosDelNegocio));
        }

        String datos = String.valueOf(controller.buscarCliente("invitado").getBody().getData());

        assertThat(datos).contains("70000000").doesNotContain("61111111");
    }
}
