package com.hotclick.service.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("WebpInspector: contenedor RIFF sin decodificar")
class WebpInspectorTest {

    static byte[] recurso(String nombre) throws IOException {
        try (InputStream in = WebpInspectorTest.class.getResourceAsStream("/imagenes/" + nombre)) {
            assertThat(in).as(nombre).isNotNull();
            return in.readAllBytes();
        }
    }

    @Test
    @DisplayName("un WebP VP8 válido da sus dimensiones y no tiene metadatos")
    void valido() throws Exception {
        WebpInspector.Info info = WebpInspector.inspeccionar(recurso("foto.webp"));
        assertThat(info.ancho()).isEqualTo(64);
        assertThat(info.alto()).isEqualTo(48);
        assertThat(info.animado()).isFalse();
        assertThat(info.conMetadatos()).isFalse();
    }

    @Test
    @DisplayName("un WebP limpio vuelve idéntico")
    void limpioNoCambia() throws Exception {
        byte[] b = recurso("foto.webp");
        assertThat(WebpInspector.limpiar(b)).isSameAs(b);
    }

    @Test
    @DisplayName("VP8L (sin pérdida) lee ancho, alto y alfa del encabezado")
    void vp8l() {
        byte[] b = vp8l(300, 200, true);
        WebpInspector.Info info = WebpInspector.inspeccionar(b);
        assertThat(info.ancho()).isEqualTo(300);
        assertThat(info.alto()).isEqualTo(200);
        assertThat(info.alfa()).isTrue();
    }

    @Test
    @DisplayName("truncado: el tamaño RIFF declarado no cabe en el archivo")
    void truncado() throws Exception {
        byte[] b = recurso("foto.webp");
        byte[] corto = Arrays.copyOf(b, b.length - 50);
        assertThatThrownBy(() -> WebpInspector.inspeccionar(corto)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("firma falsa: ni RIFF ni WEBP")
    void firmaFalsa() throws Exception {
        byte[] b = recurso("foto.webp").clone();
        b[8] = 'W'; b[9] = 'A'; b[10] = 'V'; b[11] = 'E';
        assertThatThrownBy(() -> WebpInspector.inspeccionar(b)).isInstanceOf(IllegalArgumentException.class);
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        assertThatThrownBy(() -> WebpInspector.inspeccionar(jpeg)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un chunk que se pasa del RIFF se rechaza")
    void chunkDesbordado() {
        byte[] b = vp8l(10, 10, false);
        // el largo del chunk VP8L (offset 16) apunta mucho más allá del final
        b[16] = (byte) 0xFF; b[17] = (byte) 0xFF;
        assertThatThrownBy(() -> WebpInspector.inspeccionar(b)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("enorme: más de 12000 px por lado o más de 40 megapíxeles")
    void enorme() {
        assertThatThrownBy(() -> WebpInspector.inspeccionar(vp8l(16000, 100, false)))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(StorageImageValidator.MSG_DEMASIADO_GRANDE);
        assertThatThrownBy(() -> WebpInspector.inspeccionar(vp8l(9000, 9000, false)))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(StorageImageValidator.MSG_DEMASIADO_GRANDE);
    }

    @Test
    @DisplayName("con chunk EXIF: se detecta y limpiar() lo quita junto con el flag de VP8X")
    void conExif() throws Exception {
        byte[] b = ImagenNormalizarTest.webpConExif(recurso("foto.webp"));
        assertThat(WebpInspector.inspeccionar(b).conMetadatos()).isTrue();
        byte[] limpio = WebpInspector.limpiar(b);
        assertThat(new String(limpio, StandardCharsets.ISO_8859_1)).doesNotContain("EXIF");
        WebpInspector.Info info = WebpInspector.inspeccionar(limpio);
        assertThat(info.conMetadatos()).isFalse();
        assertThat(info.ancho()).isEqualTo(64);
        assertThat(limpio[20] & 0x0C).as("flags EXIF y XMP apagados").isZero();
    }

    @Test
    @DisplayName("bytes pegados después del RIFF (polyglot) se descartan")
    void colaPegada() throws Exception {
        byte[] b = recurso("foto.webp");
        byte[] con = Arrays.copyOf(b, b.length + 12);
        System.arraycopy("<script>x()".getBytes(StandardCharsets.US_ASCII), 0, con, b.length, 11);
        assertThat(WebpInspector.limpiar(con)).isEqualTo(b);
    }

    @Test
    @DisplayName("un chunk desconocido (XMP, 'junk') se descarta")
    void chunkDesconocido() throws Exception {
        byte[] b = recurso("foto.webp");
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream();
        cuerpo.writeBytes(Arrays.copyOfRange(b, 8, b.length));
        cuerpo.writeBytes("XMP ".getBytes(StandardCharsets.US_ASCII));
        cuerpo.writeBytes(new byte[] {4, 0, 0, 0, 'a', 'b', 'c', 'd'});
        byte[] c = cuerpo.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {(byte) c.length, (byte) (c.length >> 8), 0, 0});
        out.writeBytes(c);
        byte[] conXmp = out.toByteArray();
        assertThat(WebpInspector.limpiar(conXmp)).isEqualTo(b);
    }

    @Test
    @DisplayName("un WebP animado se reconoce y no se limpia en el servidor")
    void animado() throws Exception {
        byte[] b = recurso("animada.webp");
        assertThat(WebpInspector.inspeccionar(b).animado()).isTrue();
        assertThatThrownBy(() -> WebpInspector.limpiar(b)).isInstanceOf(IllegalArgumentException.class);
    }

    /** WebP VP8L mínimo: solo el encabezado importa, el inspector no decodifica. */
    static byte[] vp8l(int ancho, int alto, boolean alfa) {
        long bits = (ancho - 1) | ((long) (alto - 1) << 14) | (alfa ? 1L << 28 : 0);
        byte[] payload = {0x2F, (byte) bits, (byte) (bits >> 8), (byte) (bits >> 16), (byte) (bits >> 24), 0, 0, 0};
        ByteArrayOutputStream c = new ByteArrayOutputStream();
        c.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
        c.writeBytes("VP8L".getBytes(StandardCharsets.US_ASCII));
        c.writeBytes(new byte[] {(byte) payload.length, 0, 0, 0});
        c.writeBytes(payload);
        byte[] cb = c.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {(byte) cb.length, (byte) (cb.length >> 8), 0, 0});
        out.writeBytes(cb);
        return out.toByteArray();
    }
}
