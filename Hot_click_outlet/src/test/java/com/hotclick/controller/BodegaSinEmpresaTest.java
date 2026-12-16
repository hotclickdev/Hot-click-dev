package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.exception.EmpresaRequeridaException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** S-055: sin empresa en la sesión (aunque sea IT Admin sin «Ver como») no se crea ninguna bodega. */
@ExtendWith(MockitoExtension.class)
@DisplayName("BodegaController — crear sin empresa en la sesión")
class BodegaSinEmpresaTest {

    @Mock private BodegaRepository bodegaRepository;
    @Mock private CompanyScope companyScope;
    @InjectMocks private BodegaController controller;

    private static final Map<String, String> BODY = Map.of(
        "nombreBodega", "Central", "direccionExacta", "Calle 1", "telefono", "88887777");

    @Test
    @DisplayName("crear: admin sin impersonar recibe 403 EMPRESA_REQUERIDA y no se guarda nada")
    void crearSinEmpresaDevuelve403() {
        when(companyScope.getCurrentEmpresaIdOrOwn()).thenReturn(null);

        ResponseEntity<ResponseDTO> r = controller.crear(BODY, mock(UserDetails.class));

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(r.getBody().getData()).isEqualTo(Map.of("codigo", EmpresaRequeridaException.CODIGO));
        assertThat(r.getBody().getMessage()).isEqualTo(BodegaController.MENSAJE_SIN_EMPRESA);
        verify(bodegaRepository, never()).save(any());
    }

    @Test
    @DisplayName("importarBulk: sin empresa responde 403 y no guarda nada")
    void bulkSinEmpresaDevuelve403() {
        when(companyScope.getCurrentEmpresaIdOrOwn()).thenReturn(null);

        ResponseEntity<ResponseDTO> r = controller.importarBulk(List.of(BODY), mock(UserDetails.class));

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(bodegaRepository, never()).save(any());
    }
}
