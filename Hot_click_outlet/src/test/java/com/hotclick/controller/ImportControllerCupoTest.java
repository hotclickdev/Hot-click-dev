package com.hotclick.controller;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.CatalogoImportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Importación: se cobra al negocio de la sesión y «sin cupo» no se disfraza de error de archivo. */
class ImportControllerCupoTest {

    private final CatalogoImportService servicio = mock(CatalogoImportService.class);
    private final CompanyScope scope = mock(CompanyScope.class);
    private final ImportController controller = new ImportController();
    private final MockMultipartFile archivo = new MockMultipartFile("archivo", "a.csv", "text/csv", "x".getBytes());

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "importService", servicio);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(7L);
    }

    @Test
    void pasaElNegocioDeLaSesion() throws Exception {
        when(servicio.extraerDeUrl(any(), eq(7L))).thenReturn(List.of());
        assertThat(controller.extraerDeUrl(Map.of("url", "https://example.com")).getStatusCode().value()).isEqualTo(200);
        controller.extraerDePdf(archivo);
        controller.extraerDeCsv(archivo);
        verify(servicio).extraerDeUrl("https://example.com", 7L);
        verify(servicio).extraerDePdf(archivo, 7L);
        verify(servicio).extraerDeCsv(archivo, 7L);
    }

    @Test
    void sinCupoSaleComoLimiteDePlan() throws Exception {
        PlanLimitException sinCupo = new PlanLimitException("sin cupo");
        when(servicio.extraerDeUrl(any(), any())).thenThrow(sinCupo);
        when(servicio.extraerDePdf(any(), any())).thenThrow(sinCupo);
        when(servicio.extraerDeCsv(any(), any())).thenThrow(sinCupo);
        assertThatThrownBy(() -> controller.extraerDeUrl(Map.of("url", "https://example.com"))).isSameAs(sinCupo);
        assertThatThrownBy(() -> controller.extraerDePdf(archivo)).isSameAs(sinCupo);
        assertThatThrownBy(() -> controller.extraerDeCsv(archivo)).isSameAs(sinCupo);
    }
}
