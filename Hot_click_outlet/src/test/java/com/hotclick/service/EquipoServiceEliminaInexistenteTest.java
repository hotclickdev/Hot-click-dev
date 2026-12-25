package com.hotclick.service;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** N-058: quitar a alguien que no es miembro de tu negocio responde 404, igual exista o no en otro negocio. */
@DisplayName("EquipoService.eliminar de un miembro inexistente da 404 (no 403)")
class EquipoServiceEliminaInexistenteTest {

    @Test
    @DisplayName("Sin membresía activa en este negocio: RecursoNoEncontradoException con texto fijo")
    void inexistenteDa404() {
        MiembroEmpresaRepository mr = mock(MiembroEmpresaRepository.class);
        EmpresaRepository er = mock(EmpresaRepository.class);
        Empresa e = new Empresa();
        e.setId(13L);
        when(er.findByIdForUpdate(13L)).thenReturn(Optional.of(e));
        when(mr.findByUsuarioIdAndEmpresaIdAndEstado(anyLong(), anyLong(), anyInt())).thenReturn(Optional.empty());
        EquipoService equipo = new EquipoService();
        ReflectionTestUtils.setField(equipo, "miembroEmpresaRepository", mr);
        ReflectionTestUtils.setField(equipo, "empresaRepository", er);

        assertThatThrownBy(() -> equipo.eliminar(777L, 13L, 99L))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Miembro no encontrado en tu equipo");
        // La búsqueda va filtrada por el negocio de la sesión: un id de otro negocio recorre el mismo camino.
        org.mockito.Mockito.verify(mr).findByUsuarioIdAndEmpresaIdAndEstado(777L, 13L, 1);
    }
}
