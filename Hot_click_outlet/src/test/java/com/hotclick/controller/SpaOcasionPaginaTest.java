package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("/ocasion/{slug}: sigue al interruptor de ocasiones del servidor")
class SpaOcasionPaginaTest {

    private static final String INDEX = """
        <html><head>
        <!-- HC_SEO_BLOCK_START -->
        <title>HOTCLICK</title>
        <!-- HC_SEO_BLOCK_END -->
        </head><body><div id="root"></div></body></html>
        """;

    @ParameterizedTest(name = "encendido={0} -> {1}")
    @CsvSource({"true,200", "false,404"})
    void sirveLaSpaSinIndexar(boolean encendido, int estado) {
        SpaSeoSupport seo = new SpaSeoSupport(mock(TestimonioRepository.class), mock(ContactoTextoPublico.class));
        ReflectionTestUtils.setField(seo, "appUrl", "https://hotclick.lat");
        SpaController controller = new SpaController();
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", INDEX);
        ReflectionTestUtils.setField(controller, "ocasionesActivas", encendido);

        var r = controller.ocasionPage("dia-de-la-madre");

        assertThat(r.getStatusCode().value()).isEqualTo(estado);
        assertThat(r.getBody()).contains("noindex").contains("id=\"root\"");
    }
}
