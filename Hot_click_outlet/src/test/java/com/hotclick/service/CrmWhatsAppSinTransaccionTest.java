package com.hotclick.service;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El envío de WhatsApp desde Clientes no retiene la conexión a la base: envío fuera de transacción. */
class CrmWhatsAppSinTransaccionTest {

    /** Transaction manager real de Spring (sin BD) para saber si hay transacción activa. */
    static class TxManagerDePrueba extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object t, TransactionDefinition d) {}
        @Override protected void doCommit(DefaultTransactionStatus s) {}
        @Override protected void doRollback(DefaultTransactionStatus s) {}
    }

    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final WhatsAppService whatsApp = mock(WhatsAppService.class);
    private final CrmAccessGuard guard = mock(CrmAccessGuard.class);
    private final List<Boolean> txEnGuardia = new ArrayList<>();
    private final List<Boolean> txAlEnviar = new ArrayList<>();

    private CrmClientesService servicioCon(Usuario cliente) {
        when(usuarios.findById(anyLong())).thenReturn(Optional.of(cliente));
        when(guard.clientePerteneceAEmpresa(any(), anyLong())).thenAnswer(inv -> {
            txEnGuardia.add(TransactionSynchronizationManager.isActualTransactionActive());
            return true;
        });
        when(whatsApp.enviarDesdecrm(any(), anyLong(), any(), any())).thenAnswer(inv -> {
            txAlEnviar.add(TransactionSynchronizationManager.isActualTransactionActive());
            return "Hola, mensaje enviado";
        });
        CrmClientesService svc = new CrmClientesService();
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "usuarioRepository", usuarios);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "whatsAppService", whatsApp);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "crmAccessGuard", guard);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "transactionManager", new TxManagerDePrueba());
        return svc;
    }

    private static Usuario clientePropio() {
        Empresa negocio = new Empresa();
        negocio.setId(5L);
        Usuario u = new Usuario();
        u.setId(7L);
        u.setNombre("Ana");
        u.setTelefono("88881234");
        u.setEmpresaRegistro(negocio);
        return u;
    }

    @Test
    @DisplayName("el envío ocurre sin transacción activa y el cliente propio ve su teléfono")
    void envioSinTransaccionActiva() {
        CrmClientesService svc = servicioCon(clientePropio());

        Map<String, String> res = svc.enviarWhatsApp(7L, 5L, "REACTIVACION", Map.of());

        assertThat(res).containsEntry("texto", "Hola, mensaje enviado").containsEntry("telefono", "88881234");
        assertThat(txEnGuardia).containsExactly(true);   // la búsqueda y el permiso sí corren en transacción
        assertThat(txAlEnviar).containsExactly(false);   // el envío ya no retiene la conexión
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    @DisplayName("cliente compartido: teléfono enmascarado y envío sin transacción activa")
    void clienteCompartido_telefonoEnmascarado() {
        Usuario compartido = clientePropio();
        Empresa otro = new Empresa();
        otro.setId(9L);
        compartido.setEmpresaRegistro(otro);
        CrmClientesService svc = servicioCon(compartido);

        Map<String, String> res = svc.enviarWhatsApp(7L, 5L, "CARRITO_ABANDONADO", Map.of());

        assertThat(res).containsEntry("telefono", "****1234");
        assertThat(txAlEnviar).containsExactly(false);
    }

    @Test
    @DisplayName("cliente de otro negocio: rechazado sin enviar nada")
    void clienteAjeno_rechazadoSinEnviar() {
        when(usuarios.findById(7L)).thenReturn(Optional.of(clientePropio()));
        when(guard.clientePerteneceAEmpresa(any(), eq(9L))).thenReturn(false);
        CrmClientesService svc = new CrmClientesService();
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "usuarioRepository", usuarios);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "whatsAppService", whatsApp);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "crmAccessGuard", guard);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "transactionManager", new TxManagerDePrueba());

        assertThatThrownBy(() -> svc.enviarWhatsApp(7L, 9L, "REACTIVACION", Map.of()))
            .isInstanceOf(TenantAccessDeniedException.class);
        verify(whatsApp, never()).enviarDesdecrm(any(), anyLong(), any(), any());
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }
}
