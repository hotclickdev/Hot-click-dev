package com.hotclick.controller;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Proxy /api/img: origen, tipos, anchos y caché")
class ImageProxyControllerTest {

    private static final String BUCKET_OCI =
        "https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns-prueba/b/hotclick-media/o";

    /** Controller con el fetch reemplazado: registra las URIs pedidas y devuelve lo configurado. */
    static class ProxyFalso extends ImageProxyController {
        final List<URI> pedidas = new ArrayList<>();
        Origen respuesta;
        boolean fallar;

        @Override
        Origen descargar(URI uri) throws IOException {
            pedidas.add(uri);
            if (fallar) throw new IOException("fallo de red");
            return respuesta;
        }
    }

    private ProxyFalso proxy;

    @BeforeEach
    void setUp() {
        proxy = new ProxyFalso();
        ReflectionTestUtils.setField(proxy, "s3PublicUrl", BUCKET_OCI + "/");
    }

    private static byte[] jpeg(int ancho, int alto) throws IOException {
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    @Test
    @DisplayName("Pide el objeto dentro del bucket OCI configurado")
    void pideDentroDelBucket() throws IOException {
        proxy.respuesta = new ImageProxyController.Origen(200, "image/jpeg", jpeg(50, 50));

        ResponseEntity<byte[]> r = proxy.proxy("productos/abc.jpg", null, null, 82);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(proxy.pedidas).containsExactly(URI.create(BUCKET_OCI + "/productos/abc.jpg"));
        assertThat(r.getHeaders().getCacheControl()).isEqualTo("public, max-age=31536000, immutable");
        assertThat(r.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("Sin cupo de descarga: 503 con Retry-After y sin hacer el fetch")
    void sinCupoDeDescarga() {
        proxy.descargas = new Semaphore(1);
        proxy.esperaDescargaMs = 10;
        proxy.descargas.acquireUninterruptibly();
        proxy.respuesta = new ImageProxyController.Origen(200, "image/jpeg", new byte[0]);

        ResponseEntity<byte[]> r = proxy.proxy("productos/a.jpg", null, null, 82);

        assertThat(r.getStatusCode().value()).isEqualTo(503);
        assertThat(r.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(r.getHeaders().getCacheControl()).isNull();
        assertThat(proxy.pedidas).isEmpty();
        proxy.descargas.release();
    }

    @Test
    @DisplayName("Si la descarga falla, el cupo se devuelve para la siguiente petición")
    void cupoSeDevuelveTrasFallo() throws IOException {
        proxy.descargas = new Semaphore(1);
        proxy.esperaDescargaMs = 10;
        proxy.fallar = true;
        assertThat(proxy.proxy("productos/a.jpg", null, null, 82).getStatusCode().value()).isEqualTo(502);

        proxy.fallar = false;
        proxy.respuesta = new ImageProxyController.Origen(200, "image/jpeg", jpeg(20, 20));
        ResponseEntity<byte[]> r = proxy.proxy("productos/a.jpg", null, null, 82);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(proxy.descargas.availablePermits()).isEqualTo(1);
    }

    @Test
    @Timeout(10)
    @DisplayName("Un cuerpo que se queda a medias se corta al vencer el plazo y devuelve el cupo")
    void cuerpoColgadoVenceElPlazo() throws IOException {
        CountDownLatch soltar = new CountDownLatch(1);
        HttpServer bucket = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        bucket.createContext("/", intercambio -> {
            intercambio.getResponseHeaders().add("Content-Type", "image/jpeg");
            intercambio.sendResponseHeaders(200, 1000);
            intercambio.getResponseBody().write(new byte[10]);
            intercambio.getResponseBody().flush();
            try {
                soltar.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            intercambio.close();
        });
        bucket.start();
        try {
            ImageProxyController real = new ImageProxyController();
            real.plazoCuerpoMs = 300;
            real.descargas = new Semaphore(1);
            ReflectionTestUtils.setField(real, "s3PublicUrl",
                "http://127.0.0.1:" + bucket.getAddress().getPort() + "/b");

            ResponseEntity<byte[]> r = real.proxy("productos/a.jpg", null, null, 82);

            assertThat(r.getStatusCode().value()).isEqualTo(502);
            assertThat(r.getHeaders().getCacheControl()).isNull();
            assertThat(real.descargas.availablePermits()).isEqualTo(1);
        } finally {
            soltar.countDown();
            bucket.stop(0);
        }
    }

    @Test
    @DisplayName("Traversal codificado y paths hostiles: 400 sin hacer el fetch")
    void pathsHostilesNoHacenFetch() {
        for (String p : List.of("x/%2e%2e/%2e%2e/n/otro/b/otro/o/a.jpg", "../a.jpg",
                "https://evil.example/a.jpg", "a b.jpg", "a\nb.jpg", "x".repeat(400))) {
            assertThat(proxy.proxy(p, null, null, 82).getStatusCode().value()).as(p).isEqualTo(400);
        }
        assertThat(proxy.pedidas).isEmpty();
    }

    @Test
    @DisplayName("Si el bucket no responde imagen (HTML, SVG), 502 y nunca se reenvía")
    void noReenviaNoImagenes() {
        proxy.respuesta = new ImageProxyController.Origen(200, "text/html",
            "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        assertThat(proxy.proxy("productos/a.jpg", null, null, 82).getStatusCode().value()).isEqualTo(502);

        proxy.respuesta = new ImageProxyController.Origen(200, "image/svg+xml",
            "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8));
        assertThat(proxy.proxy("productos/a.svg", null, null, 82).getStatusCode().value()).isEqualTo(502);
    }

    @Test
    @DisplayName("octet-stream con magic bytes de JPEG se sirve como image/jpeg")
    void octetStreamConJpeg() throws IOException {
        proxy.respuesta = new ImageProxyController.Origen(200, "application/octet-stream", jpeg(20, 20));
        ResponseEntity<byte[]> r = proxy.proxy("productos/a.jpg", null, null, 82);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getHeaders().getFirst("Content-Type")).isEqualTo("image/jpeg");
    }

    @Test
    @DisplayName("404 del bucket se propaga; 403 u otros errores son 502, sin caché")
    void erroresDelBucket() {
        proxy.respuesta = new ImageProxyController.Origen(404, null, new byte[0]);
        ResponseEntity<byte[]> r = proxy.proxy("productos/a.jpg", 320, null, 82);
        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getHeaders().getCacheControl()).isNull();

        proxy.respuesta = new ImageProxyController.Origen(403, null, new byte[0]);
        assertThat(proxy.proxy("productos/a.jpg", 320, null, 82).getStatusCode().value()).isEqualTo(502);
    }

    @Test
    @DisplayName("Redimensiona al ancho permitido siguiente (300 → 320) y nunca agranda")
    void anchoRedondeadoYSinAgrandar() throws IOException {
        proxy.respuesta = new ImageProxyController.Origen(200, "image/jpeg", jpeg(2000, 1000));
        ResponseEntity<byte[]> r = proxy.proxy("productos/a.jpg", 300, null, 82);
        BufferedImage salida = ImageIO.read(new ByteArrayInputStream(r.getBody()));
        assertThat(salida.getWidth()).isEqualTo(320);
        assertThat(salida.getHeight()).isEqualTo(160);

        proxy.respuesta = new ImageProxyController.Origen(200, "image/jpeg", jpeg(200, 100));
        r = proxy.proxy("productos/b.jpg", 800, null, 82);
        salida = ImageIO.read(new ByteArrayInputStream(r.getBody()));
        assertThat(salida.getWidth()).isEqualTo(200);
    }

    @Test
    @DisplayName("Anchos pedidos se redondean hacia arriba y se topan en 1200")
    void anchosPermitidos() {
        assertThat(ImageProxyPaths.anchoPermitido(null)).isZero();
        assertThat(ImageProxyPaths.anchoPermitido(0)).isZero();
        assertThat(ImageProxyPaths.anchoPermitido(1)).isEqualTo(80);
        assertThat(ImageProxyPaths.anchoPermitido(144)).isEqualTo(160);
        assertThat(ImageProxyPaths.anchoPermitido(481)).isEqualTo(640);
        assertThat(ImageProxyPaths.anchoPermitido(99_999)).isEqualTo(1200);
    }

    @Test
    @DisplayName("La calidad se redondea hacia abajo a la lista fija: no hay una variante por cada q")
    void calidadesPermitidas() {
        assertThat(ImageProxyPaths.calidadPermitida(1)).isEqualTo(60);
        assertThat(ImageProxyPaths.calidadPermitida(69)).isEqualTo(60);
        assertThat(ImageProxyPaths.calidadPermitida(82)).isEqualTo(80);
        assertThat(ImageProxyPaths.calidadPermitida(85)).isEqualTo(85);
        assertThat(ImageProxyPaths.calidadPermitida(100)).isEqualTo(90);
    }

    @Test
    @DisplayName("Un cuerpo vacío o nulo nunca se sirve como imagen")
    void cuerpoVacioNoEsImagen() {
        assertThat(ImageProxyController.tipoImagen(null, null)).isNull();
        assertThat(ImageProxyController.tipoImagen("image/jpeg", new byte[0])).isNull();
        assertThat(ImageProxyController.tipoImagen("application/octet-stream", new byte[0])).isNull();
        assertThat(new ImageProxyController.Origen(404, null, null).cuerpo()).isEmpty();
    }

    @Test
    @DisplayName("En OCI el host es compartido: la URL tiene que quedar bajo el prefijo del bucket")
    void prefijoDelBucket() {
        assertThat(ImageProxyPaths.dentroDelBucket(BUCKET_OCI + "/productos/a.jpg", BUCKET_OCI)).isTrue();
        assertThat(ImageProxyPaths.dentroDelBucket(
            "https://objectstorage.us-ashburn-1.oraclecloud.com/n/otro/b/otro/o/a.jpg", BUCKET_OCI)).isFalse();
        assertThat(ImageProxyPaths.dentroDelBucket(BUCKET_OCI + "x/a.jpg", BUCKET_OCI)).isFalse();
        assertThat(ImageProxyPaths.dentroDelBucket(BUCKET_OCI + "/a.jpg", "")).isFalse();
    }
}
