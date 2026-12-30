package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.FeatureFlagService;
import com.hotclick.service.contacto.ContactoPublicoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("[NEGOCIO] /api/public/branding: WhatsApp del vendedor solo con plan PYME o NEGOCIO_PLUS")
class BrandingControllerContactoTest {

    @ParameterizedTest(name = "plan {0} → whatsapp visible {1}")
    @CsvSource({"EMPRENDEDOR, false", "PYME, true", "NEGOCIO_PLUS, true"})
    @SuppressWarnings("unchecked")
    void publico_segunPlan(String plan, boolean conContacto) {
        BrandingController controller = controller(plan);

        ResponseEntity<?> resp = controller.publicBranding("casa-luna-506", new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest()));
        Map<String, Object> body = (Map<String, Object>) resp.getBody();

        assertThat(body).isNotNull();
        assertThat(body.get("contactoDirecto")).isEqualTo(conContacto);
        assertThat(body.get("whatsapp")).isEqualTo(conContacto ? "50600000007" : null);
        assertThat(body.get("nombreComercial")).isEqualTo("Casa Luna 506");
    }

    @Test
    @DisplayName("El mapa del panel de ADMIN no se toca: sigue trayendo el WhatsApp")
    void mapaAdmin_sinCambios() {
        assertThat(BrandingController.toBrandingMap(empresa()).get("whatsapp")).isEqualTo("50600000007");
    }

    @ParameterizedTest(name = "slug «{0}»")
    @NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("Sin slug responde la marca HotClick, nunca la del primer negocio activo (F4-007)")
    void sinSlug_marcaHotClick(String slug) {
        EmpresaRepository repo = repoConNegocioActivo();

        Map<String, Object> body = brandingPublico(controller(repo), slug);

        assertThat(body)
            .containsEntry("nombreComercial", "HotClick")
            .containsEntry("slug", "hotclick")
            .containsEntry("empresaId", null)
            .containsEntry("faviconUrl", null)
            .containsEntry("logoUrl", null)
            .containsEntry("whatsapp", null)
            .containsEntry("colorAcento", new Empresa().getColorAcento());
    }

    @ParameterizedTest(name = "empresa de plataforma {0} → nombre {1}")
    @CsvSource({"ACTIVO, Marca Plataforma", "INACTIVO, HotClick"})
    @DisplayName("Sin slug usa la empresa de plataforma solo si está activa")
    void sinSlug_empresaPlataforma(String estado, String esperado) {
        Empresa plataforma = new Empresa();
        plataforma.setId(Constants.EMPRESA_PLATAFORMA_ID);
        plataforma.setNombreComercial("Marca Plataforma");
        plataforma.setEstadoEmpresa(estado);
        EmpresaRepository repo = repoConNegocioActivo();
        when(repo.findById(Constants.EMPRESA_PLATAFORMA_ID)).thenReturn(Optional.of(plataforma));

        assertThat(brandingPublico(controller(repo), null)).containsEntry("nombreComercial", esperado);
    }

    /** El primer negocio activo tiene marca propia: no debe salir en el sitio principal. */
    private static EmpresaRepository repoConNegocioActivo() {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        Empresa negocio = empresa();
        negocio.setColorAcento("#AA0000");
        negocio.setFaviconUrl("https://example.com/favicon.png");
        when(repo.findFirstByEstadoEmpresaOrderByIdAsc("ACTIVO")).thenReturn(Optional.of(negocio));
        return repo;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> brandingPublico(BrandingController c, String slug) {
        ResponseEntity<?> resp = c.publicBranding(slug, new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest()));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return (Map<String, Object>) resp.getBody();
    }

    @ParameterizedTest(name = "color «{0}» rechazado")
    @ValueSource(strings = {"red", "#12", "#GGGGGG", "#1747A8;x", "javascript:"})
    @DisplayName("PUT admin/branding rechaza un color inválido y no guarda nada")
    void colorInvalido_noGuarda(String malo) {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        Empresa e = empresa();
        e.setColorPrimario("#E73B33");
        when(repo.findById(77L)).thenReturn(Optional.of(e));
        BrandingController c = controller(repo);
        com.hotclick.security.TenantContext.set(77L);
        try {
            assertThatThrownBy(() -> c.updateBranding(Map.of("nombreComercial", "Otro", "colorPrimario", malo)))
                .isInstanceOf(IllegalArgumentException.class);
        } finally {
            com.hotclick.security.TenantContext.clear();
        }
        assertThat(e.getColorPrimario()).isEqualTo("#E73B33");
        assertThat(e.getNombreComercial()).isEqualTo("Casa Luna 506");
        org.mockito.Mockito.verify(repo, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any(Empresa.class));
    }

    @Test
    @DisplayName("PUT admin/branding acepta #RRGGBB en mayúsculas o minúsculas y vacío")
    void colorValido_guarda() {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        Empresa e = empresa();
        when(repo.findById(77L)).thenReturn(Optional.of(e));
        when(repo.save(org.mockito.ArgumentMatchers.any(Empresa.class))).thenAnswer(i -> i.getArgument(0));
        BrandingController c = controller(repo);
        com.hotclick.security.TenantContext.set(77L);
        try {
            c.updateBranding(Map.of("colorPrimario", "#1747a8", "colorAcento", "#1747A8", "colorSecundario", ""));
        } finally {
            com.hotclick.security.TenantContext.clear();
        }
        assertThat(e.getColorPrimario()).isEqualTo("#1747a8");
        assertThat(e.getColorAcento()).isEqualTo("#1747A8");
        assertThat(e.getColorSecundario()).isEmpty();
    }

    private static BrandingController controller(String plan) {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        when(repo.findBySlug("casa-luna-506")).thenReturn(Optional.of(empresa()));
        when(repo.findNombrePlanEfectivo(77L)).thenReturn(Optional.of(plan));
        return controller(repo);
    }

    private static BrandingController controller(EmpresaRepository repo) {
        BrandingController c = new BrandingController();
        ReflectionTestUtils.setField(c, "empresaRepository", repo);
        ReflectionTestUtils.setField(c, "flagService", mock(FeatureFlagService.class));
        ReflectionTestUtils.setField(c, "contactoPublico", new ContactoPublicoService(repo));
        return c;
    }

    private static Empresa empresa() {
        Empresa e = new Empresa();
        e.setId(77L);
        e.setSlug("casa-luna-506");
        e.setNombreComercial("Casa Luna 506");
        e.setNumeroWhatsapp("50600000007");
        return e;
    }
}
