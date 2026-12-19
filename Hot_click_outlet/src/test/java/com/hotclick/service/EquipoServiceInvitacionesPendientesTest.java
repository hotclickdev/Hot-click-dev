package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.InvitacionEquipo;
import com.hotclick.repository.InvitacionEquipoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** R-019 (QA de roles de negocio): el dueño ve las invitaciones pendientes en «Mi Equipo», sin token ni hash. */
@DisplayName("EquipoService.listarInvitacionesPendientes")
class EquipoServiceInvitacionesPendientesTest {

    private static final long EMPRESA = 7L;

    private final InvitacionEquipoRepository repo = mock(InvitacionEquipoRepository.class);
    private final EquipoService equipo = new EquipoService();

    @Test
    @DisplayName("devuelve nombre, correo, rol y vencimiento de la empresa pedida, y nunca el token")
    void devuelveCamposSinToken() {
        ReflectionTestUtils.setField(equipo, "invitacionRepository", repo);
        InvitacionEquipo i = new InvitacionEquipo();
        i.setEmpresa(new Empresa());
        i.setNombre("Ana Pérez");
        i.setCorreo("ana@ejemplo.cr");
        i.setRolEnEmpresa("EDITOR");
        i.setTokenHash("a".repeat(64));
        i.setVenceEn(LocalDateTime.now().plusDays(3));
        i.setFechaCreacion(LocalDateTime.now());
        when(repo.listarPendientes(eq(EMPRESA), any(LocalDateTime.class))).thenReturn(List.of(i));

        List<Map<String, Object>> filas = equipo.listarInvitacionesPendientes(EMPRESA);

        assertThat(filas).hasSize(1);
        Map<String, Object> fila = filas.get(0);
        assertThat(fila).containsEntry("nombre", "Ana Pérez")
            .containsEntry("correo", "ana@ejemplo.cr")
            .containsEntry("rolEnEmpresa", "EDITOR")
            .containsKey("venceEn");
        assertThat(fila).doesNotContainKeys("token", "tokenHash");
        assertThat(fila.values()).doesNotContain("a".repeat(64));
        verify(repo).listarPendientes(eq(EMPRESA), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("sin invitaciones vivas devuelve una lista vacía")
    void sinInvitaciones() {
        ReflectionTestUtils.setField(equipo, "invitacionRepository", repo);
        when(repo.listarPendientes(eq(EMPRESA), any(LocalDateTime.class))).thenReturn(List.of());
        assertThat(equipo.listarInvitacionesPendientes(EMPRESA)).isEmpty();
    }
}
