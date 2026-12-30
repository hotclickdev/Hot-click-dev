package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Crear una categoria valida el padre igual que actualizar")
class CategoriaPadreValidacionTest {

    private final CategoriaRepository repo = mock(CategoriaRepository.class);
    private final EmpresaRepository empresas = mock(EmpresaRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final InputSanitizer sanitizer = mock(InputSanitizer.class);
    private final UserDetails ud = mock(UserDetails.class);
    private final CategoriaController controller = new CategoriaController();

    CategoriaPadreValidacionTest() {
        ReflectionTestUtils.setField(controller, "categoriaRepository", repo);
        ReflectionTestUtils.setField(controller, "empresaRepository", empresas);
        ReflectionTestUtils.setField(controller, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "sanitizer", sanitizer);
        when(sanitizer.cleanWithLimit(anyString(), anyInt())).thenAnswer(i -> i.getArgument(0));
        when(ud.getUsername()).thenReturn("a@b.c");
        when(usuarios.findByCorreo("a@b.c")).thenReturn(Optional.of(new Usuario()));
        when(scope.getCurrentEmpresaId()).thenReturn(1L);
        Empresa propia = new Empresa();
        propia.setId(1L);
        when(empresas.getReferenceById(1L)).thenReturn(propia);
        when(repo.findBySlug(anyString())).thenReturn(Optional.empty());
        when(repo.save(any(Categoria.class))).thenAnswer(i -> i.getArgument(0));
    }

    private Categoria padreDeEmpresa(Long id, Long empresaId) {
        Categoria padre = new Categoria();
        padre.setId(id);
        if (empresaId != null) {
            Empresa e = new Empresa();
            e.setId(empresaId);
            padre.setEmpresa(e);
        }
        when(repo.findById(id)).thenReturn(Optional.of(padre));
        return padre;
    }

    private ResponseEntity<ResponseDTO> crear(String padreId) {
        return controller.crear(Map.of("nombreCategoria", "Hija", "padreId", padreId), ud);
    }

    @Test
    void padreDeOtroNegocioSeRechazaYNoSeGuarda() {
        padreDeEmpresa(50L, 2L);

        ResponseEntity<ResponseDTO> resp = crear("50");

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        verify(repo, never()).save(any(Categoria.class));
    }

    @Test
    void padreInexistenteDaElMismoErrorQueUnoDeOtroNegocio() {
        padreDeEmpresa(50L, 2L);
        when(repo.findById(99L)).thenReturn(Optional.empty());

        ResponseEntity<ResponseDTO> ajeno = crear("50");
        ResponseEntity<ResponseDTO> inexistente = crear("99");

        assertThat(inexistente.getStatusCode().value()).isEqualTo(400);
        assertThat(inexistente.getBody().getMessage()).isEqualTo(ajeno.getBody().getMessage());
        verify(repo, never()).save(any(Categoria.class));
    }

    @Test
    void padreGlobalOPropioSeAcepta() {
        Categoria global = padreDeEmpresa(10L, null);
        Categoria propia = padreDeEmpresa(11L, 1L);

        assertThat(crear("10").getStatusCode().value()).isEqualTo(200);
        assertThat(crear("11").getStatusCode().value()).isEqualTo(200);
        verify(repo, org.mockito.Mockito.times(2)).save(any(Categoria.class));
        assertThat(global).isNotNull();
        assertThat(propia).isNotNull();
    }
}
