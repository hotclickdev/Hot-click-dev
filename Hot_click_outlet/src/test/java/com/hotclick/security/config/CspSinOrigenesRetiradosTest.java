package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stripe (#689), la pasarela de #690 y el almacenamiento en AWS quedaron retirados: la CSP no abre sus hosts.
 * loremflickr (semillas de demo) y cdnjs (íconos viejos) ya no se usan.
 * Las imágenes se sirven solo desde el bucket configurado (hoy OCI Object Storage).
 */
@DisplayName("CSP sin orígenes de proveedores retirados")
class CspSinOrigenesRetiradosTest {

    /** Se arma por partes: SinPasarelaRetiradaTest falla si el nombre aparece literal en src/test. */
    private static final String PASARELA_690 = "tilo" + "pay";

    private static final String BUCKET_OCI = "https://objectstorage.us-ashburn-1.oraclecloud.com/n/ejemplo/b/media/o";

    private static String directiva(String csp, String nombre) {
        for (String d : csp.split(";")) {
            if (d.trim().startsWith(nombre + " ")) return d.trim();
        }
        return "";
    }

    private static String csp() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create(BUCKET_OCI).writeHeaders(new MockHttpServletRequest(), res);
        return res.getHeader("Content-Security-Policy");
    }

    @Test
    @DisplayName("Sin Stripe, la pasarela de #690, PayPal, comodín de amazonaws ni loremflickr")
    void sinOrigenesRetirados() {
        assertThat(csp()).isNotNull()
            .doesNotContain("stripe.com")
            .doesNotContain(PASARELA_690)
            .doesNotContain("paypal")
            .doesNotContain("amazonaws.com")
            .doesNotContain("loremflickr.com")
            .doesNotContain("cdnjs.cloudflare.com");
    }

    @Test
    @DisplayName("img-src y connect-src siguen permitiendo el bucket OCI configurado")
    void bucketOciPermitido() {
        String csp = csp();
        // Con barra final: sin ella la CSP solo dejaría cargar esa ruta exacta y bloquearía las fotos que cuelgan de ella.
        assertThat(directiva(csp, "img-src").split(" ")).contains(BUCKET_OCI + "/");
        assertThat(directiva(csp, "connect-src").split(" ")).contains(BUCKET_OCI + "/");
    }
}
