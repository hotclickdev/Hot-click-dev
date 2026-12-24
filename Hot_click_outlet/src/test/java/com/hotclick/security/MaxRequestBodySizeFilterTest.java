package com.hotclick.security;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MaxRequestBodySizeFilter: tope de cuerpo con y sin Content-Length")
class MaxRequestBodySizeFilterTest {

    private static final int TOPE = 2 * 1024 * 1024;

    /** MockHttpServletRequest siempre informa el largo real: se simula la ausencia de Content-Length. */
    private static MockHttpServletRequest chunked(byte[] cuerpo, String contentType) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/algo") {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        req.setContent(cuerpo);
        req.setContentType(contentType);
        req.addHeader("Transfer-Encoding", "chunked");
        return req;
    }

    @Test
    @DisplayName("cuerpo chunked por encima del tope → 413 y no llega a la cadena")
    void chunkedGrande_413() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new MaxRequestBodySizeFilter().doFilter(chunked(new byte[TOPE + 10], "application/json"), res, chain);
        assertThat(res.getStatus()).isEqualTo(413);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    @DisplayName("cuerpo chunked pequeño pasa y se puede leer completo")
    void chunkedPequeno_pasa() throws Exception {
        byte[] cuerpo = "{\"a\":1}".getBytes();
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<byte[]> leido = new AtomicReference<>();
        new MaxRequestBodySizeFilter().doFilter(chunked(cuerpo, "application/json"), res, (rq, rs) ->
            leido.set(((HttpServletRequest) rq).getInputStream().readAllBytes()));
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(leido.get()).isEqualTo(cuerpo);
    }

    @Test
    @DisplayName("multipart chunked grande no se toca: lo limita el límite propio de subidas")
    void multipartChunked_noSeToca() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new MaxRequestBodySizeFilter().doFilter(
            chunked(new byte[TOPE + 10], "multipart/form-data; boundary=x"), res, chain);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("con Content-Length por encima del tope → 413 (comportamiento previo)")
    void contentLengthGrande_413() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/algo");
        req.setContent(new byte[TOPE + 1]);
        req.setContentType("application/json");
        MockHttpServletResponse res = new MockHttpServletResponse();
        new MaxRequestBodySizeFilter().doFilter(req, res, new MockFilterChain());
        assertThat(res.getStatus()).isEqualTo(413);
    }
}
