package com.hotclick.security;

import com.hotclick.utils.IpEnmascarada;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

/**
 * Rechaza bodies no-multipart (JSON, form) por encima de un tope. Los uploads
 * multipart ya tienen su propio límite en spring.servlet.multipart.max-file-size —
 * este filtro cubre el resto de los endpoints, que antes no tenían ningún tope
 * y aceptaban un JSON de cualquier tamaño.
 */
public class MaxRequestBodySizeFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(MaxRequestBodySizeFilter.class);
    private static final long MAX_BODY_BYTES = 2L * 1024 * 1024; // 2MB

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String contentType = request.getContentType();
        boolean isMultipart = contentType != null
            && contentType.toLowerCase(Locale.ROOT).startsWith(MediaType.MULTIPART_FORM_DATA_VALUE);

        HttpServletRequest efectiva = request;
        boolean demasiadoGrande = !isMultipart && request.getContentLengthLong() > MAX_BODY_BYTES;
        long longitud = request.getContentLengthLong();
        if (!isMultipart && !demasiadoGrande && request.getContentLengthLong() < 0 && esChunked(request)) {
            // Sin Content-Length: lectura acotada del cuerpo (máximo tope + 1 byte) y se entrega en memoria.
            byte[] cuerpo = request.getInputStream().readNBytes((int) MAX_BODY_BYTES + 1);
            if (cuerpo.length > MAX_BODY_BYTES) {
                demasiadoGrande = true;
                longitud = cuerpo.length;
            } else {
                efectiva = new CuerpoEnMemoria(request, cuerpo);
            }
        }

        if (demasiadoGrande) {
            log.warn("[BODY-TOO-LARGE] ip={} path={} length={}",
                IpEnmascarada.enmascarar(request.getRemoteAddr()),
                RutaLogSegura.enmascarar(request.getRequestURI()), longitud);
            response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(
                "{\"success\":false,\"message\":\"El cuerpo de la solicitud excede el tamaño permitido\"}");
            return;
        }

        chain.doFilter(efectiva, response);
    }

    private static boolean esChunked(HttpServletRequest request) {
        String te = request.getHeader("Transfer-Encoding");
        return te != null && te.toLowerCase(Locale.ROOT).contains("chunked");
    }

    /** Petición cuyo cuerpo ya se leyó (acotado) y se vuelve a servir desde memoria. */
    private static final class CuerpoEnMemoria extends HttpServletRequestWrapper {
        private final byte[] cuerpo;

        CuerpoEnMemoria(HttpServletRequest request, byte[] cuerpo) {
            super(request);
            this.cuerpo = cuerpo;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(cuerpo);
            return new ServletInputStream() {
                @Override public int read() { return in.read(); }
                @Override public int read(byte[] b, int off, int len) { return in.read(b, off, len); }
                @Override public boolean isFinished() { return in.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener l) { /* lectura síncrona */ }
            };
        }

        @Override
        public BufferedReader getReader() {
            String enc = getCharacterEncoding();
            Charset cs = enc != null ? Charset.forName(enc) : StandardCharsets.UTF_8;
            return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(cuerpo), cs));
        }
    }
}
