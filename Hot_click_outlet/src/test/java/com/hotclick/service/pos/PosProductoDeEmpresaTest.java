package com.hotclick.service.pos;

import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("POS solo vende productos del negocio")
class PosProductoDeEmpresaTest {

    @Test
    @DisplayName("Rechaza un producto de otro tenant")
    void rechazaOtroNegocio() {
        assertThatThrownBy(() -> PosProductoDeEmpresa.exigirMismoNegocio(2L, 1L))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("no pertenece");
    }

    @Test
    @DisplayName("Rechaza un producto sin empresa")
    void rechazaSinEmpresa() {
        assertThatThrownBy(() -> PosProductoDeEmpresa.exigirMismoNegocio(null, 1L))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Acepta un producto del mismo negocio")
    void aceptaMismoNegocio() {
        assertThatCode(() -> PosProductoDeEmpresa.exigirMismoNegocio(7L, 7L))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Toma los candados del carrito una sola vez, en orden de id, sin repetidos ni nulos")
    void bloqueaEnOrdenDeId() {
        ProductoRepository repo = mock(ProductoRepository.class);

        PosProductoDeEmpresa.bloquearEnOrdenDeId(repo, Arrays.asList(9L, null, 3L, 9L), 7L);

        verify(repo).findAllByIdsAndEmpresaForUpdate(List.of(3L, 9L), 7L);
    }

    @Test
    @DisplayName("Carrito sin ids: no consulta")
    void sinIdsNoConsulta() {
        ProductoRepository repo = mock(ProductoRepository.class);

        PosProductoDeEmpresa.bloquearEnOrdenDeId(repo, Arrays.asList((Long) null), 7L);

        verifyNoInteractions(repo);
    }
}
