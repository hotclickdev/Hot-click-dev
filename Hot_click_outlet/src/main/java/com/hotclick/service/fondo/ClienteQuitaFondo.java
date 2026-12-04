package com.hotclick.service.fondo;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Cliente HTTP del servicio interno que quita el fondo (contenedor {@code hotclick-fondo}, rembg).
 *
 * <p>La URL sale solo de la configuración ({@code FONDO_BLANCO_URL}); nunca de lo que manda el usuario. El
 * servicio no tiene puerto publicado: solo se alcanza por la red interna de Docker. Se pide el modelo explícito
 * y se exige que la respuesta diga el mismo modelo (así nunca se usa por error el modelo por defecto de rembg).
 */
public class ClienteQuitaFondo {

    /** Tope de lo que se acepta del servicio (un PNG de 1024 px con alfa ronda 1–3 MB). */
    static final int MAX_BYTES_RESPUESTA = 20 * 1024 * 1024;
    static final String CABECERA_MODELO = "X-Modelo";

    /** El servicio no respondió, respondió mal o tardó demasiado. */
    public static class ServicioNoDisponibleException extends RuntimeException {
        public ServicioNoDisponibleException(String mensaje) {
            super(mensaje);
        }

        public ServicioNoDisponibleException(String mensaje, Throwable causa) {
            super(mensaje, causa);
        }
    }

    private final HttpClient http;
    private final URI uriQuitar;
    private final URI uriSalud;
    private final String modelo;
    private final Duration timeout;

    public ClienteQuitaFondo(String urlBase, String modelo, Duration timeout) {
        this(HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(3))
                .version(HttpClient.Version.HTTP_1_1)
                .build(),
            urlBase, modelo, timeout);
    }

    ClienteQuitaFondo(HttpClient http, String urlBase, String modelo, Duration timeout) {
        String m = ModelosFondoPermitidos.normalizar(modelo);
        if (m == null) throw new IllegalArgumentException("Modelo de fondo no permitido: " + modelo);
        URI base = validarBase(urlBase);
        this.http = http;
        this.uriQuitar = base.resolve("/quitar-fondo");
        this.uriSalud = base.resolve("/salud");
        this.modelo = m;
        this.timeout = timeout;
    }

    /** Solo http(s), con host, sin usuario, ruta, query ni fragmento. */
    static URI validarBase(String urlBase) {
        if (urlBase == null || urlBase.isBlank()) throw new IllegalArgumentException("Falta FONDO_BLANCO_URL");
        URI u = URI.create(urlBase.trim());
        String esquema = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        boolean rutaVacia = u.getRawPath() == null || u.getRawPath().isEmpty() || "/".equals(u.getRawPath());
        if (!("http".equals(esquema) || "https".equals(esquema)) || u.getHost() == null
            || u.getRawUserInfo() != null || !rutaVacia || u.getRawQuery() != null || u.getRawFragment() != null) {
            throw new IllegalArgumentException("FONDO_BLANCO_URL inválida");
        }
        return u;
    }

    public String modelo() {
        return modelo;
    }

    /** Manda la foto y devuelve el recorte en PNG con transparencia. */
    public byte[] quitarFondo(byte[] imagen) {
        HttpRequest req = HttpRequest.newBuilder(uriQuitar)
            .timeout(timeout)
            .header("Content-Type", "application/octet-stream")
            .header(CABECERA_MODELO, modelo)
            .POST(HttpRequest.BodyPublishers.ofByteArray(imagen))
            .build();
        HttpResponse<InputStream> resp;
        try {
            resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new ServicioNoDisponibleException("Servicio de fondo sin respuesta", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServicioNoDisponibleException("Interrumpido", e);
        }
        try (InputStream body = resp.body()) {
            if (resp.statusCode() != 200) {
                throw new ServicioNoDisponibleException("Servicio de fondo respondió " + resp.statusCode());
            }
            String modeloResp = resp.headers().firstValue(CABECERA_MODELO).orElse("");
            if (!modelo.equals(ModelosFondoPermitidos.normalizar(modeloResp))) {
                throw new ServicioNoDisponibleException("El servicio de fondo usó otro modelo");
            }
            String tipo = resp.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
            if (!tipo.startsWith("image/png")) {
                throw new ServicioNoDisponibleException("El servicio de fondo no devolvió PNG");
            }
            byte[] datos = body.readNBytes(MAX_BYTES_RESPUESTA + 1);
            if (datos.length == 0 || datos.length > MAX_BYTES_RESPUESTA) {
                throw new ServicioNoDisponibleException("Respuesta del servicio de fondo vacía o muy grande");
            }
            return datos;
        } catch (IOException e) {
            throw new ServicioNoDisponibleException("Error leyendo la respuesta del servicio de fondo", e);
        }
    }

    /** true si el servicio responde a /salud con el modelo esperado. Nunca lanza. */
    public boolean disponible() {
        try {
            HttpRequest req = HttpRequest.newBuilder(uriSalud).timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<Void> resp = http.send(req, HttpResponse.BodyHandlers.discarding());
            String modeloResp = resp.headers().firstValue(CABECERA_MODELO).orElse("");
            return resp.statusCode() == 200 && modelo.equals(ModelosFondoPermitidos.normalizar(modeloResp));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
