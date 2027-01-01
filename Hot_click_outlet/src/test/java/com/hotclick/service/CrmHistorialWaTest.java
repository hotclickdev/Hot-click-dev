package com.hotclick.service;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.model.Usuario;
import com.hotclick.model.WaMensajeLog;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.repository.WaMensajeLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;

/** El historial de WhatsApp es del negocio que pregunta y no revela el teléfono guardado en la cuenta. */
class CrmHistorialWaTest {

    @Test
    void soloLosMensajesDelNegocioYConTelefonoEnmascarado() {
        // Cualquier consulta de lista del repositorio de mensajes devuelve lo que pidió según sus argumentos.
        WaMensajeLogRepository logs = mock(WaMensajeLogRepository.class, i -> {
            if (!List.class.isAssignableFrom(i.getMethod().getReturnType())) return null;
            boolean filtra = i.getMethod().getName().contains("EmpresaId");
            return filtra ? List.of(mensaje(7L)) : List.of(mensaje(7L), mensaje(8L));
        });
        UsuarioRepository usuarios = mock(UsuarioRepository.class,
            i -> i.getMethod().getReturnType() == Optional.class ? Optional.of(new Usuario()) : null);
        PedidoRepository pedidos = mock(PedidoRepository.class,
            i -> i.getMethod().getReturnType() == boolean.class ? true : null);
        CrmAccessGuard guard = mock(CrmAccessGuard.class, i -> true);
        CrmClientesService service = new CrmClientesService();
        ReflectionTestUtils.setField(service, "waLogRepository", logs);
        ReflectionTestUtils.setField(service, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(service, "pedidoRepository", pedidos);
        ReflectionTestUtils.setField(service, "crmAccessGuard", guard);

        @SuppressWarnings("unchecked")
        List<WaMensajeLog> historial = (List<WaMensajeLog>) service.historialWa(5L, 7L);

        assertThat(historial).extracting(WaMensajeLog::getEmpresaId).containsExactly(7L);
        assertThat(historial.get(0).getTelefono()).doesNotContain("61111111");
    }

    private static WaMensajeLog mensaje(long empresa) {
        WaMensajeLog m = new WaMensajeLog();
        m.setEmpresaId(empresa);
        m.setTelefono("50661111111");
        return m;
    }
}
