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

    // ── estructura estricta ─────────────────────────────────────────────────

    private static void escribir(ByteArrayOutputStream o, String id, byte[] payload) {
        o.writeBytes(id.getBytes(StandardCharsets.US_ASCII));
        o.writeBytes(new byte[] {(byte) payload.length, (byte) (payload.length >> 8), (byte) (payload.length >> 16), 0});
        o.writeBytes(payload);
        if ((payload.length & 1) == 1) o.write(0);
    }

    private static byte[] riff(byte[]... chunks) {
        ByteArrayOutputStream c = new ByteArrayOutputStream();
        c.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
        for (byte[] ch : chunks) c.writeBytes(ch);
        byte[] cb = c.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(new byte[] {(byte) cb.length, (byte) (cb.length >> 8), (byte) (cb.length >> 16), 0});
        out.writeBytes(cb);
        return out.toByteArray();
    }

    private static byte[] chunk(String id, byte[] payload) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        escribir(o, id, payload);
        return o.toByteArray();
    }

    /** Payload VP8X de 10 bytes: flags + 3 reservados + ancho-1 + alto-1 (24 bits). */
    private static byte[] vp8x(int flags, int ancho, int alto) {
        return new byte[] {(byte) flags, 0, 0, 0, (byte) (ancho - 1), (byte) ((ancho - 1) >> 8), 0,
            (byte) (alto - 1), (byte) ((alto - 1) >> 8), 0};
    }

    /** Payload VP8 (con pérdida) de 64x48 tomado de foto.webp. */
    private static byte[] vp8() throws Exception {
        byte[] b = recurso("foto.webp");
        return Arrays.copyOfRange(b, 20, 20 + (int) ((b[16] & 0xFF) | ((b[17] & 0xFF) << 8)));
    }

    private static byte[] iccValido(int largo) {
        byte[] p = new byte[largo];
        p[0] = (byte) (largo >> 24); p[1] = (byte) (largo >> 16); p[2] = (byte) (largo >> 8); p[3] = (byte) largo;
        p[36] = 'a'; p[37] = 'c'; p[38] = 's'; p[39] = 'p';
        return p;
    }

    @Test
    @DisplayName("ICCP: se conserva solo con flag ICC, cabecera válida y ≤ 64 KB; si no, se descarta")
    void iccp() throws Exception {
        byte[] ok = riff(chunk("VP8X", vp8x(0x20, 64, 48)), chunk("ICCP", iccValido(200)), chunk("VP8 ", vp8()));
        assertThat(new String(WebpInspector.limpiar(ok), StandardCharsets.ISO_8859_1)).contains("ICCP");

        byte[] sinFlag = riff(chunk("VP8X", vp8x(0x00, 64, 48)), chunk("ICCP", iccValido(200)), chunk("VP8 ", vp8()));
        assertThat(new String(WebpInspector.limpiar(sinFlag), StandardCharsets.ISO_8859_1)).doesNotContain("ICCP");

        byte[] basura = riff(chunk("VP8X", vp8x(0x20, 64, 48)), chunk("ICCP", new byte[200]), chunk("VP8 ", vp8()));
        byte[] limpio = WebpInspector.limpiar(basura);
        assertThat(new String(limpio, StandardCharsets.ISO_8859_1)).doesNotContain("ICCP");
        assertThat(limpio[20] & 0x20).as("flag ICC apagado").isZero();

        byte[] enorme = riff(chunk("VP8X", vp8x(0x20, 64, 48)), chunk("ICCP", iccValido(70 * 1024)), chunk("VP8 ", vp8()));
        assertThat(new String(WebpInspector.limpiar(enorme), StandardCharsets.ISO_8859_1)).doesNotContain("ICCP");
    }

    @Test
    @DisplayName("ALPH solo con VP8X con flag de alfa y chunk VP8 con pérdida")
    void alph() throws Exception {
        byte[] ok = riff(chunk("VP8X", vp8x(0x10, 64, 48)), chunk("ALPH", new byte[] {0, 1, 2, 3}), chunk("VP8 ", vp8()));
        assertThat(WebpInspector.inspeccionar(ok).alfa()).isTrue();

        byte[] sinFlag = riff(chunk("VP8X", vp8x(0x00, 64, 48)), chunk("ALPH", new byte[] {0, 1, 2, 3}), chunk("VP8 ", vp8()));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(sinFlag)).isInstanceOf(IllegalArgumentException.class);

        byte[] conVp8l = riff(chunk("VP8X", vp8x(0x10, 300, 200)), chunk("ALPH", new byte[] {0, 1}), vp8lChunk(300, 200));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(conVp8l)).isInstanceOf(IllegalArgumentException.class);

        byte[] simple = riff(chunk("ALPH", new byte[] {0, 1}), chunk("VP8 ", vp8()));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(simple)).isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] vp8lChunk(int ancho, int alto) {
        byte[] r = vp8l(ancho, alto, false);
        return Arrays.copyOfRange(r, 12, r.length);
    }

    @Test
    @DisplayName("orden estricto: VP8X, ICCP?, ALPH?, imagen; ni dos imágenes ni ICCP después de la imagen")
    void orden() throws Exception {
        byte[] icAntes = riff(chunk("VP8X", vp8x(0x20, 64, 48)), chunk("VP8 ", vp8()), chunk("ICCP", iccValido(200)));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(icAntes)).isInstanceOf(IllegalArgumentException.class);

        byte[] dos = riff(chunk("VP8X", vp8x(0, 64, 48)), chunk("VP8 ", vp8()), chunk("VP8 ", vp8()));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(dos)).isInstanceOf(IllegalArgumentException.class);

        byte[] simpleDos = riff(chunk("VP8 ", vp8()), chunk("VP8 ", vp8()));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(simpleDos)).isInstanceOf(IllegalArgumentException.class);

        byte[] sinImagen = riff(chunk("VP8X", vp8x(0, 64, 48)));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(sinImagen)).isInstanceOf(IllegalArgumentException.class);

        byte[] mismatch = riff(chunk("VP8X", vp8x(0, 100, 48)), chunk("VP8 ", vp8()));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(mismatch)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("VP8: first_part_size debe caber dentro del chunk")
    void firstPartSize() throws Exception {
        byte[] v = vp8().clone();
        // tag: bits 5..23 = first_part_size; se pone mucho mayor que el chunk
        long tag = (v[0] & 0xFFL) | ((v[1] & 0xFFL) << 8) | ((v[2] & 0xFFL) << 16);
        tag = (tag & 0x1F) | (70000L << 5);
        v[0] = (byte) tag; v[1] = (byte) (tag >> 8); v[2] = (byte) (tag >> 16);
        byte[] malo = riff(chunk("VP8 ", v));
        assertThatThrownBy(() -> WebpInspector.inspeccionar(malo)).isInstanceOf(IllegalArgumentException.class);
        // y en cero tampoco
        byte[] c = vp8().clone();
        c[0] = (byte) (c[0] & 0x1F); c[1] = 0; c[2] = 0;
        assertThatThrownBy(() -> WebpInspector.inspeccionar(riff(chunk("VP8 ", c)))).isInstanceOf(IllegalArgumentException.class);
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
