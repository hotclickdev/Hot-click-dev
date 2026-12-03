package com.hotclick.service;

import com.hotclick.security.TenantContext;
import com.hotclick.service.catalogo.UrlExternaSegura;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.Map;

/**
 * Cliente HTTP centralizado para el scraping de páginas externas (Amazon, eBay,
 * Walmart, Newegg, DuckDuckGo) que usa ExtraccionService para enriquecer productos
 * con precio/descripción. Aislado en su propio bean porque @CircuitBreaker y @Retry
 * se aplican vía proxy de Spring AOP: una llamada interna (this.metodo(...)) dentro
 * de la misma clase nunca pasa por el proxy y la anotación no tendría efecto.
 *
 * Si una fuente está caída o bloqueando scraping, el circuito se abre y el fallback
 * devuelve null de inmediato en vez de agotar el timeout en cada producto creado.
 */
@Service
public class ScrapingClient {

    private static final Logger log = LoggerFactory.getLogger(ScrapingClient.class);

    /** Tope de bytes por respuesta (Jsoup corta el cuerpo al llegar aquí). */
    static final int MAX_BYTES = 2 * 1024 * 1024;
    /** Tope de tiempo por petición, aunque el llamador pida más. */
    static final int TIMEOUT_MAX_MS = 15_000;
    static final int MAX_REDIRECCIONES = 3;

    @CircuitBreaker(name = "scraping", fallbackMethod = "fetchDocumentFallback")
    @Retry(name = "scraping")
    public Document fetchDocument(String url, String userAgent, Map<String, String> headers, int timeoutMs) {
        try {
            Connection.Response res = ejecutarSeguro(url, userAgent, headers, timeoutMs, false);
            return res == null ? null : res.parse();
        } catch (java.io.IOException e) {
            throw new ScrapingException(e);
        }
    }

    @CircuitBreaker(name = "scraping", fallbackMethod = "fetchBodyFallback")
    @Retry(name = "scraping")
    public String fetchBody(String url, String userAgent, int timeoutMs) {
        try {
            Connection.Response res = ejecutarSeguro(url, userAgent, Map.of(), timeoutMs, true);
            return res == null ? null : res.body();
        } catch (java.io.IOException e) {
            throw new ScrapingException(e);
        }
    }

    /**
     * Hallazgo 4 (SSRF): solo http/https a puertos estándar, DNS resuelto y destinos internos bloqueados
     * (loopback, privadas, link-local incluida 169.254.169.254, CGNAT, ULA) con {@link UrlExternaSegura}.
     * Las redirecciones se siguen a mano y cada salto se revalida. Tope de tamaño y de tiempo.
     * Una URL bloqueada devuelve null sin lanzar (no cuenta como fallo del circuito ni se reintenta).
     */
    Connection.Response ejecutarSeguro(String url, String userAgent, Map<String, String> headers,
                                       int timeoutMs, boolean ignoreContentType) throws java.io.IOException {
        int timeout = Math.max(1, Math.min(timeoutMs, TIMEOUT_MAX_MS));
        URI actual;
        try {
            actual = UrlExternaSegura.validarWeb(url);
        } catch (IllegalArgumentException e) {
            log.warn("[scraping-ssrf] URL bloqueada empresaId={}", TenantContext.get());
            return null;
        }
        for (int salto = 0; salto <= MAX_REDIRECCIONES; salto++) {
            Connection conn = Jsoup.connect(actual.toString())
                .userAgent(userAgent)
                .timeout(timeout)
                .followRedirects(false)
                .ignoreHttpErrors(true)
                .ignoreContentType(ignoreContentType)
                .maxBodySize(MAX_BYTES);
            for (Map.Entry<String, String> h : headers.entrySet()) conn.header(h.getKey(), h.getValue());
            Connection.Response res = conn.execute();
            int st = res.statusCode();
            if (st >= 300 && st < 400) {
                try {
                    actual = siguienteSalto(actual, res.header("Location"));
                } catch (IllegalArgumentException e) {
                    log.warn("[scraping-ssrf] redirección bloqueada empresaId={}", TenantContext.get());
                    return null;
                }
                continue;
            }
            if (st < 200 || st >= 300) throw new java.io.IOException("HTTP " + st);
            return res;
        }
        throw new java.io.IOException("demasiadas redirecciones");
    }

    /** Resuelve el Location contra la URL actual y lo revalida (IllegalArgumentException si es interno). */
    static URI siguienteSalto(URI actual, String location) {
        if (location == null || location.isBlank()) throw new IllegalArgumentException("redirección sin destino");
        return UrlExternaSegura.validarWeb(actual.resolve(location.trim()).toString());
    }

    private Document fetchDocumentFallback(String url, String userAgent, Map<String, String> headers, int timeoutMs, Throwable t) {
        log.warn("[scraping-circuit] empresaId={} fuente no disponible, se omite enriquecimiento url={}: {}",
            TenantContext.get(), url, t.toString());
        return null;
    }

    private String fetchBodyFallback(String url, String userAgent, int timeoutMs, Throwable t) {
        log.warn("[scraping-circuit] empresaId={} fuente no disponible, se omite enriquecimiento url={}: {}",
            TenantContext.get(), url, t.toString());
        return null;
    }

    /** Envuelve IOException de Jsoup como unchecked para que Resilience4j la cuente como fallo. */
    static class ScrapingException extends RuntimeException {
        ScrapingException(Throwable cause) { super(cause); }
    }
}
