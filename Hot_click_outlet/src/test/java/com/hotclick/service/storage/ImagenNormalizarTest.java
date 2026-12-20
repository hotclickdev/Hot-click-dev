package com.hotclick.service.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Hallazgos 3 y 9 de la auditoría de imágenes: todo formato aceptado se re-codifica (sin EXIF/GPS/XMP), GIF y WebP
 * animados salen estáticos y AVIF se rechaza (no se guarda crudo).
 */
@DisplayName("Re-codificación de todos los formatos")
class ImagenNormalizarTest {

    static final String MARCA_GPS = "GPS-CASA-DEL-VENDEDOR-9.93N-84.08W";
    private final StorageImageValidator validator = new StorageImageValidator();

    @Test
    @DisplayName("una foto JPEG con GPS en EXIF sale sin EXIF ni GPS")
    void jpegConGpsSaleSinGps() throws Exception {
        byte[] original = conExifGps(ImagenesDePrueba.fotoNormal("jpg"));
        assertThat(contiene(original, "Exif")).isTrue();
        assertThat(contiene(original, MARCA_GPS)).isTrue();

        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(original, "jpg");

        assertThat(limpia.extension()).isEqualTo("jpg");
        assertThat(contiene(limpia.bytes(), "Exif")).isFalse();
        assertThat(contiene(limpia.bytes(), MARCA_GPS)).isFalse();
        assertThat(tieneApp1(limpia.bytes())).isFalse();
        assertThat(ImageIO.read(new ByteArrayInputStream(limpia.bytes())).getWidth()).isEqualTo(300);
    }

    @Test
    @DisplayName("un GIF animado sale estático: PNG de un solo cuadro (el primero)")
    void gifAnimadoSaleEstatico() throws Exception {
        byte[] gif = gifAnimado(Color.WHITE, Color.RED, Color.BLUE);
        assertThat(cuadros(gif)).isEqualTo(3);

        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(gif, "gif");

        assertThat(limpia.extension()).isEqualTo("png");
        assertThat(limpia.contentType()).isEqualTo("image/png");
        assertThat(cuadros(limpia.bytes())).isEqualTo(1);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(limpia.bytes()));
        assertThat(new Color(img.getRGB(5, 5))).isEqualTo(Color.WHITE); // primer cuadro, el que modera el filtro
    }

    @Test
    @DisplayName("subida pública de un GIF animado: se guarda como .png estático, nunca como GIF")
    void subidaGifGuardaPng() throws Exception {
        S3Client s3 = mock(S3Client.class);
        var helper = new StorageUploadHelper(s3, validator, false);
        String url = helper.subirImagen(new MockMultipartFile("f", "a.gif", "image/gif",
            gifAnimado(Color.WHITE, Color.BLACK)), "productos", "bkt", "https://cdn.test");

        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        verify(s3).putObject(req.capture(), body.capture());
        assertThat(url).endsWith(".png");
        assertThat(req.getValue().key()).endsWith(".png");
        assertThat(req.getValue().contentType()).isEqualTo("image/png");
        try (InputStream in = body.getValue().contentStreamProvider().newStream()) {
            assertThat(cuadros(in.readAllBytes())).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("WebP estático se conserva como WebP y pierde el chunk EXIF con GPS")
    void webpConExifSaleLimpio() throws Exception {
        byte[] webp = webpConExif(recurso("foto.webp"));
        assertThat(contiene(webp, MARCA_GPS)).isTrue();

        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(webp, "webp");

        assertThat(limpia.extension()).isEqualTo("webp");
        assertThat(limpia.contentType()).isEqualTo("image/webp");
        assertThat(contiene(limpia.bytes(), MARCA_GPS)).isFalse();
        assertThat(contiene(limpia.bytes(), "EXIF")).isFalse();
        WebpInspector.Info info = WebpInspector.inspeccionar(limpia.bytes());
        assertThat(info.ancho()).isEqualTo(64);
        assertThat(info.alto()).isEqualTo(48);
        assertThat(info.conMetadatos()).isFalse();
        // El resultado sigue siendo un WebP que ImageIO (lector TwelveMonkeys) puede abrir.
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(limpia.bytes()));
        assertThat(img.getWidth()).isEqualTo(64);
    }

    @Test
    @DisplayName("WebP animado sale estático (un cuadro)")
    void webpAnimadoSaleEstatico() throws Exception {
        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(recurso("animada.webp"), "webp");
        assertThat(limpia.extension()).isIn("jpg", "png");
        assertThat(cuadros(limpia.bytes())).isEqualTo(1);
    }

    @Test
    @DisplayName("un WebP con contenedor válido pero que no se decodifica se rechaza (400), no se guarda a ciegas")
    void webpNoDecodificableSeRechaza() {
        byte[] falso = WebpInspectorTest.vp8l(300, 200, false);
        assertThatThrownBy(() -> validator.normalizar(falso, "webp"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(StorageImageValidator.MSG_NO_PROCESABLE);
    }

    @Test
    @DisplayName("convención de nombre de la miniatura")
    void convencionMiniatura() {
        String c = "productos/0a1b2c3d-1111-2222-3333-444455556666.webp";
        assertThat(StorageUrlHelper.claveMiniatura(c)).isEqualTo("productos/0a1b2c3d-1111-2222-3333-444455556666_t.webp");
        assertThat(StorageUrlHelper.claveMiniatura("productos/a_t.webp")).isNull();
        assertThat(StorageUrlHelper.claveMiniatura("productos/a.jpg")).isNull();
    }

    @Test
    @DisplayName("subirImagen acepta WebP y lo guarda como .webp con content-type image/webp")
    void subirImagenAceptaWebp() throws Exception {
        S3Client s3 = mock(S3Client.class);
        var helper = new StorageUploadHelper(s3, validator, false);
        String url = helper.subirImagen(new MockMultipartFile("f", "a.webp", "image/webp", recurso("foto.webp")),
            "productos", "bkt", "https://pub.example/");
        assertThat(url).startsWith("https://pub.example/productos/").endsWith(".webp");
        org.mockito.ArgumentCaptor<software.amazon.awssdk.services.s3.model.PutObjectRequest> req =
            org.mockito.ArgumentCaptor.forClass(software.amazon.awssdk.services.s3.model.PutObjectRequest.class);
        verify(s3).putObject(req.capture(), org.mockito.ArgumentMatchers.any(software.amazon.awssdk.core.sync.RequestBody.class));
        assertThat(req.getValue().contentType()).isEqualTo("image/webp");
    }

    @Test
    @DisplayName("subirPublicoConClave guarda la miniatura bajo la clave pedida")
    void guardaMiniatura() throws Exception {
        S3Client s3 = mock(S3Client.class);
        var helper = new StorageUploadHelper(s3, validator, false);
        helper.subirPublicoConClave(recurso("foto.webp"), "productos/x_t.webp", "image/webp", "bkt");
        org.mockito.ArgumentCaptor<software.amazon.awssdk.services.s3.model.PutObjectRequest> req =
            org.mockito.ArgumentCaptor.forClass(software.amazon.awssdk.services.s3.model.PutObjectRequest.class);
        verify(s3).putObject(req.capture(), org.mockito.ArgumentMatchers.any(software.amazon.awssdk.core.sync.RequestBody.class));
        assertThat(req.getValue().key()).isEqualTo("productos/x_t.webp");
    }

    @Test
    @DisplayName("AVIF no se guarda crudo: se rechaza con un mensaje claro")
    void avifSeRechaza() {
        byte[] avif = new byte[] {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'a', 'v', 'i', 'f', 0, 0, 0, 0,
            'm', 'i', 'f', '1', 'a', 'v', 'i', 'f'};
        assertThatThrownBy(() -> validator.normalizar(avif, "avif"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(StorageImageValidator.MSG_AVIF);
    }

    @Test
    @DisplayName("una foto privada WebP conserva la extensión .webp de la clave")
    void clavePrivadaConExtensionReal() throws Exception {
        S3Client s3 = mock(S3Client.class);
        var helper = new StorageUploadHelper(s3, validator, false);
        String clave = helper.subirImagenPrivada(
            new MockMultipartFile("f", "a.webp", "image/webp", recurso("foto.webp")), "Encargos/abc.webp", "bkt");
        assertThat(clave).isEqualTo("Encargos/abc.webp");
    }

    // ── utilidades ──────────────────────────────────────────────────────────

    static byte[] recurso(String nombre) throws IOException {
        try (InputStream in = ImagenNormalizarTest.class.getResourceAsStream("/imagenes/" + nombre)) {
            assertThat(in).as(nombre).isNotNull();
            return in.readAllBytes();
        }
    }

    /** TIFF big-endian: IFD0 con GPSInfo (0x8825) → IFD GPS con GPSLatitudeRef y un texto reconocible. */
    static byte[] tiffConGps() {
        byte[] marca = MARCA_GPS.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        escribir(t, 'M', 'M', 0, 42, 0, 0, 0, 8);
        escribir(t, 0, 1, 0x88, 0x25, 0, 4, 0, 0, 0, 1, 0, 0, 0, 26);
        escribir(t, 0, 0, 0, 0);
        escribir(t, 0, 2);
        escribir(t, 0, 1, 0, 2, 0, 0, 0, 2, 'N', 0, 0, 0);
        int offTexto = 26 + 2 + 12 * 2 + 4;
        escribir(t, 0, 0x1B, 0, 7, 0, 0, 0, marca.length, 0, 0, (offTexto >> 8) & 0xFF, offTexto & 0xFF);
        escribir(t, 0, 0, 0, 0);
        t.writeBytes(marca);
        return t.toByteArray();
    }

    /** Inserta un APP1 "Exif" con GPS justo después del SOI. */
    static byte[] conExifGps(byte[] jpeg) {
        byte[] tiff = tiffConGps();
        int largo = 2 + 6 + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        escribir(out, 0xFF, 0xE1, (largo >> 8) & 0xFF, largo & 0xFF, 'E', 'x', 'i', 'f', 0, 0);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** Pasa un WebP simple (VP8) a extendido (VP8X) con un chunk EXIF con GPS. */
    static byte[] webpConExif(byte[] simple) {
        int ancho = 64;
        int alto = 48;
        byte[] vp8 = java.util.Arrays.copyOfRange(simple, 12, simple.length);
        byte[] exif = tiffConGps();
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        cuerpo.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
        cuerpo.writeBytes("VP8X".getBytes(StandardCharsets.US_ASCII));
        escribir(cuerpo, 10, 0, 0, 0, 0x08, 0, 0, 0,
            (ancho - 1) & 0xFF, ((ancho - 1) >> 8) & 0xFF, 0, (alto - 1) & 0xFF, ((alto - 1) >> 8) & 0xFF, 0);
        cuerpo.writeBytes(vp8);
        cuerpo.writeBytes("EXIF".getBytes(StandardCharsets.US_ASCII));
        escribir(cuerpo, exif.length & 0xFF, (exif.length >> 8) & 0xFF, 0, 0);
        cuerpo.writeBytes(exif);
        if (exif.length % 2 == 1) cuerpo.write(0);
        byte[] c = cuerpo.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        escribir(out, c.length & 0xFF, (c.length >> 8) & 0xFF, (c.length >> 16) & 0xFF, 0);
        out.writeBytes(c);
        return out.toByteArray();
    }

    static byte[] gifAnimado(Color... colores) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.prepareWriteSequence(null);
            for (Color c : colores) {
                BufferedImage img = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
                var g = img.createGraphics();
                g.setColor(c);
                g.fillRect(0, 0, 40, 30);
                g.dispose();
                IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), null);
                String fmt = meta.getNativeMetadataFormatName();
                IIOMetadataNode raiz = (IIOMetadataNode) meta.getAsTree(fmt);
                IIOMetadataNode gce = new IIOMetadataNode("GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", "10");
                gce.setAttribute("transparentColorIndex", "0");
                raiz.appendChild(gce);
                meta.setFromTree(fmt, raiz);
                writer.writeToSequence(new IIOImage(img, null, meta), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    static int cuadros(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader r = ImageIO.getImageReaders(in).next();
            try {
                r.setInput(in, false, true);
                return r.getNumImages(true);
            } finally {
                r.dispose();
            }
        }
    }

    private static boolean tieneApp1(byte[] jpeg) {
        for (int i = 0; i + 1 < jpeg.length; i++) {
            if ((jpeg[i] & 0xFF) == 0xFF && (jpeg[i + 1] & 0xFF) == 0xE1) return true;
        }
        return false;
    }

    static boolean contiene(byte[] datos, String texto) {
        byte[] t = texto.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i + t.length <= datos.length; i++) {
            for (int j = 0; j < t.length; j++) {
                if (datos[i + j] != t[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    private static void escribir(ByteArrayOutputStream out, int... b) {
        for (int x : b) out.write(x);
    }
}
