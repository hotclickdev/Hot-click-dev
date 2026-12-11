package com.hotclick.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RegistroEmpresaDTO: plan elegido (lista cerrada)")
class RegistroEmpresaPlanValidacionTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private boolean planInvalido(String plan) {
        RegistroEmpresaDTO dto = new RegistroEmpresaDTO();
        dto.setPlan(plan);
        return validator.validateProperty(dto, "plan").size() > 0;
    }

    @ParameterizedTest(name = "{0} es válido")
    @ValueSource(strings = {"", "EMPRENDEDOR", "PYME", "NEGOCIO_PLUS"})
    @DisplayName("Acepta los tres planes y vacío")
    void aceptaPlanesConocidos(String plan) {
        assertThat(planInvalido(plan)).isFalse();
    }

    @ParameterizedTest(name = "{0} se rechaza")
    @ValueSource(strings = {"pyme", "ENTERPRISE", "PYME;DROP", "ADMIN", "NEGOCIO_PLUS "})
    @DisplayName("Rechaza cualquier valor fuera de la lista")
    void rechazaPlanesDesconocidos(String plan) {
        assertThat(planInvalido(plan)).isTrue();
    }
}
