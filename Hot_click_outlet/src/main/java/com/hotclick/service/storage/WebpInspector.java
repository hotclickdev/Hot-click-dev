package com.hotclick.service.storage;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Lectura y limpieza de WebP a nivel de contenedor RIFF, sin decodificar píxeles ni usar librerías nativas.
 *
 * <p>El navegador convierte las fotos a WebP; el servidor no puede escribir WebP con ImageIO, así que lo acepta tal
 * cual pero solo después de verificar la estructura (firma, tamaños de chunks, dimensiones del encabezado VP8, VP8L o
 * VP8X) y de reconstruir el archivo con una lista blanca de chunks: se descartan EXIF, XMP y cualquier chunk
 * desconocido o bytes sobrantes después del RIFF (polyglots).
 */
public final class WebpInspector {

    private static final String MSG_INVALIDO = "El archivo WebP no es válido";

    /** Chunks que se conservan: lo necesario para dibujar la imagen y su perfil de color. */
    /** Chunks con significado estructural: su presencia y orden se verifican estrictamente. */
    private static final List<String> CHUNKS_ESTRUCTURALES = List.of("VP8X", "ALPH", "VP8 ", "VP8L", "ICCP", "ANIM", "ANMF");
    /** Perfil de color: tope razonable de tamaño. */
    private static final int MAX_ICC_BYTES = 64 * 1024;

    private static final int FLAG_ICC = 0x20;
    private static final int FLAG_ALFA = 0x10;
    private static final int FLAG_EXIF = 0x08;
    private static final int FLAG_XMP = 0x04;
    private static final int FLAG_ANIMACION = 0x02;

    private WebpInspector() {}

    /** Resultado de inspeccionar un WebP. {@code ancho}/{@code alto} son los del lienzo. */
    public record Info(int ancho, int alto, boolean alfa, boolean animado, boolean conMetadatos) {}

    private record Chunk(String id, int inicio, int largo) {}

    /**
     * Verifica que {@code b} sea un WebP bien formado y devuelve sus datos.
     *
     * @throws IllegalArgumentException si la firma, la estructura o las dimensiones no son válidas, o si la imagen
     *                                  supera los topes de {@link StorageImageValidator}.
     */
    public static Info inspeccionar(byte[] b) {
        return analizar(b).info;
    }

    /**
     * WebP estático sin EXIF, XMP ni chunks desconocidos. Si el archivo ya estaba limpio devuelve los mismos bytes.
     *
     * @throws IllegalArgumentException si no es válido o si es animado (los animados se tratan aparte).
     */
    public static byte[] limpiar(byte[] b) {
        Analisis a = analizar(b);
        if (a.info.animado()) throw new IllegalArgumentException("El WebP animado no se puede limpiar sin re-codificarlo");
        ByteArrayOutputStream cuerpo = new ByteArrayOutputStream(b.length);
        cuerpo.writeBytes(new byte[] {'W', 'E', 'B', 'P'});
        if (a.vp8x != null) {
            byte[] payload = java.util.Arrays.copyOfRange(b, a.vp8x.inicio, a.vp8x.inicio + a.vp8x.largo);
            int flags = payload[0] & ~(FLAG_EXIF | FLAG_XMP);
            if (a.iccp == null) flags &= ~FLAG_ICC;
            payload[0] = (byte) flags;
            escribirChunk(cuerpo, "VP8X", payload);
        }
        if (a.iccp != null) escribirChunk(cuerpo, "ICCP", java.util.Arrays.copyOfRange(b, a.iccp.inicio, a.iccp.inicio + a.iccp.largo));
        if (a.alph != null) escribirChunk(cuerpo, "ALPH", java.util.Arrays.copyOfRange(b, a.alph.inicio, a.alph.inicio + a.alph.largo));
        escribirChunk(cuerpo, a.imagen.id, java.util.Arrays.copyOfRange(b, a.imagen.inicio, a.imagen.inicio + a.imagen.largo));
        byte[] c = cuerpo.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(c.length + 8);
        out.writeBytes(new byte[] {'R', 'I', 'F', 'F'});
        escribirLe32(out, c.length);
        out.writeBytes(c);
        byte[] limpio = out.toByteArray();
        return java.util.Arrays.equals(limpio, b) ? b : limpio;
    }

    private static void escribirChunk(ByteArrayOutputStream out, String id, byte[] payload) {
        out.writeBytes(id.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        escribirLe32(out, payload.length);
        out.writeBytes(payload);
        if ((payload.length & 1) == 1) out.write(0);
    }

    // ── análisis ────────────────────────────────────────────────────────────

    private static final class Analisis {
        final Info info;
        final Chunk vp8x;
        final Chunk iccp;
        final Chunk alph;
        final Chunk imagen;

        Analisis(Info info, Chunk vp8x, Chunk iccp, Chunk alph, Chunk imagen) {
            this.info = info;
            this.vp8x = vp8x;
            this.iccp = iccp;
            this.alph = alph;
            this.imagen = imagen;
        }
    }

    private static Analisis analizar(byte[] b) {
        if (b == null || b.length < 20) throw new IllegalArgumentException(MSG_INVALIDO);
        if (!(b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')) {
            throw new IllegalArgumentException(MSG_INVALIDO);
        }
        long riff = le32(b, 4);
        // El tamaño declarado debe caber en el archivo (un WebP truncado se rechaza); lo que sobre se descarta.
        if (riff < 12 || riff + 8 > b.length) throw new IllegalArgumentException(MSG_INVALIDO);
        int fin = (int) riff + 8;

        List<Chunk> chunks = new ArrayList<>();
        int pos = 12;
        while (pos < fin) {
            if (pos + 8 > fin) throw new IllegalArgumentException(MSG_INVALIDO);
            String id = new String(b, pos, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            long largo = le32(b, pos + 4);
            long finPayload = pos + 8 + largo;
            if (largo < 0 || finPayload > fin) throw new IllegalArgumentException(MSG_INVALIDO);
            chunks.add(new Chunk(id, pos + 8, (int) largo));
            pos = (int) (finPayload + (largo & 1));
            if (pos > fin + 1) throw new IllegalArgumentException(MSG_INVALIDO);
        }
        if (chunks.isEmpty()) throw new IllegalArgumentException(MSG_INVALIDO);

        Chunk primero = chunks.get(0);
        int ancho;
        int alto;
        boolean alfa;
        boolean animado = false;
        boolean conMetadatos = false;
        Chunk iccp = null;
        Chunk alph = null;
        Chunk imagen = null;
        Chunk vp8x = null;
        if ("VP8X".equals(primero.id)) {
            vp8x = primero;
            if (primero.largo < 10) throw new IllegalArgumentException(MSG_INVALIDO);
            int flags = b[primero.inicio] & 0xFF;
            animado = (flags & FLAG_ANIMACION) != 0;
            alfa = (flags & FLAG_ALFA) != 0;
            ancho = 1 + le24(b, primero.inicio + 4);
            alto = 1 + le24(b, primero.inicio + 7);
            for (Chunk c : chunks) {
                if ("EXIF".equals(c.id) || "XMP ".equals(c.id)) conMetadatos = true;
            }
            if ((flags & (FLAG_EXIF | FLAG_XMP)) != 0) conMetadatos = true;
            if (animado) {
                if (chunks.stream().noneMatch(c -> "ANMF".equals(c.id))) throw new IllegalArgumentException(MSG_INVALIDO);
            } else {
                // Orden estricto: VP8X, ICCP?, ALPH?, imagen. Después solo chunks ignorables (se descartan).
                int i = 1;
                if (i < chunks.size() && "ICCP".equals(chunks.get(i).id)) {
                    Chunk c = chunks.get(i++);
                    // Solo con el flag ICC y un perfil con cabecera válida; si no, se descarta.
                    if ((flags & FLAG_ICC) != 0 && perfilIccValido(b, c)) iccp = c;
                }
                if (i < chunks.size() && "ALPH".equals(chunks.get(i).id)) {
                    if (!alfa) throw new IllegalArgumentException(MSG_INVALIDO);
                    alph = chunks.get(i++);
                }
                if (i >= chunks.size()) throw new IllegalArgumentException(MSG_INVALIDO);
                imagen = chunks.get(i++);
                if (!"VP8 ".equals(imagen.id) && !"VP8L".equals(imagen.id)) throw new IllegalArgumentException(MSG_INVALIDO);
                if (alph != null && !"VP8 ".equals(imagen.id)) throw new IllegalArgumentException(MSG_INVALIDO);
                for (; i < chunks.size(); i++) {
                    if (CHUNKS_ESTRUCTURALES.contains(chunks.get(i).id)) throw new IllegalArgumentException(MSG_INVALIDO);
                }
                int[] dim = dimensionesDeImagen(b, imagen);
                if (dim[0] != ancho || dim[1] != alto) throw new IllegalArgumentException(MSG_INVALIDO);
                alfa = alfa || dim[2] == 1;
            }
        } else if ("VP8 ".equals(primero.id) || "VP8L".equals(primero.id)) {
            // Formato simple: exactamente un chunk de imagen; lo que venga después solo puede ser ignorable.
            imagen = primero;
            for (int i = 1; i < chunks.size(); i++) {
                if (CHUNKS_ESTRUCTURALES.contains(chunks.get(i).id)) throw new IllegalArgumentException(MSG_INVALIDO);
            }
            int[] dim = dimensionesDeImagen(b, imagen);
            ancho = dim[0];
            alto = dim[1];
            alfa = dim[2] == 1;
        } else {
            throw new IllegalArgumentException(MSG_INVALIDO);
        }
        verificarTopes(ancho, alto);
        return new Analisis(new Info(ancho, alto, alfa, animado, conMetadatos), vp8x, iccp, alph, imagen);
    }

    /** Perfil ICC: ≤ 64 KB, cabecera de 128 bytes con firma «acsp» y tamaño declarado igual al del chunk. */
    private static boolean perfilIccValido(byte[] b, Chunk c) {
        if (c.largo < 128 || c.largo > MAX_ICC_BYTES) return false;
        long declarado = ((b[c.inicio] & 0xFFL) << 24) | ((b[c.inicio + 1] & 0xFFL) << 16)
            | ((b[c.inicio + 2] & 0xFFL) << 8) | (b[c.inicio + 3] & 0xFFL);
        return declarado == c.largo && b[c.inicio + 36] == 'a' && b[c.inicio + 37] == 'c'
            && b[c.inicio + 38] == 's' && b[c.inicio + 39] == 'p';
    }

    /** {ancho, alto, alfa(0/1)} leídos del encabezado del bitstream. */
    private static int[] dimensionesDeImagen(byte[] b, Chunk c) {
        int o = c.inicio;
        if ("VP8 ".equals(c.id)) {
            // Cabecera de fotograma clave: 3 bytes de tag, firma 9D 01 2A y 14 bits de ancho y de alto.
            if (c.largo < 10) throw new IllegalArgumentException(MSG_INVALIDO);
            if ((b[o] & 1) != 0) throw new IllegalArgumentException(MSG_INVALIDO); // no es fotograma clave
            if ((b[o + 3] & 0xFF) != 0x9D || (b[o + 4] & 0xFF) != 0x01 || (b[o + 5] & 0xFF) != 0x2A) {
                throw new IllegalArgumentException(MSG_INVALIDO);
            }
            // first_part_size (19 bits del tag) debe caber en el chunk, después de los 10 bytes de cabecera.
            long tag = (b[o] & 0xFFL) | ((b[o + 1] & 0xFFL) << 8) | ((b[o + 2] & 0xFFL) << 16);
            long primeraParte = (tag >> 5) & 0x7FFFF;
            int version = (int) ((tag >> 1) & 0x7);
            if (version > 3 || primeraParte == 0 || primeraParte > c.largo - 10) throw new IllegalArgumentException(MSG_INVALIDO);
            int ancho = ((b[o + 6] & 0xFF) | ((b[o + 7] & 0xFF) << 8)) & 0x3FFF;
            int alto = ((b[o + 8] & 0xFF) | ((b[o + 9] & 0xFF) << 8)) & 0x3FFF;
            return new int[] {ancho, alto, 0};
        }
        // VP8L: firma 0x2F, 14 bits de ancho-1, 14 de alto-1, 1 de alfa, 3 de versión (debe ser 0).
        if (c.largo < 5 || (b[o] & 0xFF) != 0x2F) throw new IllegalArgumentException(MSG_INVALIDO);
        long bits = le32(b, o + 1);
        if (((bits >> 29) & 0x7) != 0) throw new IllegalArgumentException(MSG_INVALIDO);
        int ancho = (int) (bits & 0x3FFF) + 1;
        int alto = (int) ((bits >> 14) & 0x3FFF) + 1;
        return new int[] {ancho, alto, (int) ((bits >> 28) & 1)};
    }

    private static void verificarTopes(int ancho, int alto) {
        if (ancho <= 0 || alto <= 0) throw new IllegalArgumentException(MSG_INVALIDO);
        long px = (long) ancho * alto;
        if (ancho > StorageImageValidator.MAX_LADO_PX || alto > StorageImageValidator.MAX_LADO_PX
                || px > StorageImageValidator.MAX_PIXELES
                || px * 4 > StorageImageValidator.MAX_BYTES_DECODIFICADOS) {
            throw new IllegalArgumentException(StorageImageValidator.MSG_DEMASIADO_GRANDE);
        }
    }

    private static long le32(byte[] b, int o) {
        return (b[o] & 0xFFL) | ((b[o + 1] & 0xFFL) << 8) | ((b[o + 2] & 0xFFL) << 16) | ((b[o + 3] & 0xFFL) << 24);
    }

    private static int le24(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | ((b[o + 2] & 0xFF) << 16);
    }

    private static void escribirLe32(ByteArrayOutputStream out, long v) {
        out.write((int) (v & 0xFF));
        out.write((int) ((v >> 8) & 0xFF));
        out.write((int) ((v >> 16) & 0xFF));
        out.write((int) ((v >> 24) & 0xFF));
    }
}
