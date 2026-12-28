package com.hotclick.controller;

import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.FinanzasReporteService;
import com.hotclick.service.TenantService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Reporte IVA CSV: celdas maliciosas")
class FinanzasReporteCsvTest {

    @Test
    void neutralizaFormulasYEntrecomillaCliente() throws Exception {
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(scope.isAdminIT()).thenReturn(true);
        PedidoRepository repo = mock(PedidoRepository.class);
        List<Object[]> filas = Collections.singletonList(new Object[]{
            "2026-01-01", "T-1", "=HYPERLINK(\"http://x\",\"a\")", new BigDecimal("-5.5"),
            "⁠+1", "a;b\rc", "Ana, \"Pepe\"", "POS"});
        when(repo.reporteIvaDetalle(eq(7L), any(), any())).thenReturn(filas);

        FinanzasReporteController c = new FinanzasReporteController();
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "tenantService", mock(TenantService.class));
        ReflectionTestUtils.setField(c, "pedidoRepository", repo);
        ReflectionTestUtils.setField(c, "finanzasReporteService", mock(FinanzasReporteService.class));

        MockHttpServletResponse resp = new MockHttpServletResponse();
        c.reporteIva(null, null, true, resp);

        String csv = resp.getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("\"'=HYPERLINK(\"\"http://x\"\",\"\"a\"\")\"");
        assertThat(csv).contains(",-5.5,");
        assertThat(csv).contains("'⁠+1");
        assertThat(csv).contains("\"a;b\rc\"");
        assertThat(csv).contains("\"Ana, \"\"Pepe\"\"\"");
    }

    @Test
    void filenameConFechasInvalidasQuedaSanizado() throws Exception {
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(scope.isAdminIT()).thenReturn(true);
        PedidoRepository repo = mock(PedidoRepository.class);
        when(repo.reporteIvaDetalle(eq(7L), any(), any())).thenReturn(Collections.emptyList());

        FinanzasReporteController c = new FinanzasReporteController();
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "tenantService", mock(TenantService.class));
        ReflectionTestUtils.setField(c, "pedidoRepository", repo);
        ReflectionTestUtils.setField(c, "finanzasReporteService", mock(FinanzasReporteService.class));

        // fechaInicio inyectada + fechaFin válida: conserva la fecha válida
        MockHttpServletResponse resp1 = new MockHttpServletResponse();
        c.reporteIva("x\"y", "2026-01-01", true, resp1);
        String cd1 = resp1.getHeader("Content-Disposition");
        assertThat(cd1).contains("reporte_contador_inicio_a_2026-01-01.csv");
        assertThat(cd1.substring(cd1.indexOf("filename=") + 10, cd1.length() - 1))
            .matches("[A-Za-z0-9._-]+");

        // fechaFin vacía: usa el literal por defecto
        MockHttpServletResponse resp2 = new MockHttpServletResponse();
        c.reporteIva("x\"y", "", true, resp2);
        assertThat(resp2.getHeader("Content-Disposition"))
            .contains("reporte_contador_inicio_a_hoy.csv");

        // ambas válidas: filename sin cambios
        MockHttpServletResponse resp3 = new MockHttpServletResponse();
        c.reporteIva("2025-12-01", "2026-01-01", true, resp3);
        assertThat(resp3.getHeader("Content-Disposition"))
            .contains("reporte_contador_2025-12-01_a_2026-01-01.csv");
    }
}
