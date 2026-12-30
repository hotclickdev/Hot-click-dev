package com.hotclick.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Secretos de firma/cifrado que NO se pueden usar en producción: valores de tutorial o de ejemplo (el repo es
 * público y esas cadenas están publicadas en cientos de guías) y valores con muy poca variedad de caracteres.
 *
 * <p>La lista guarda solo huellas SHA-256 (hex) del valor normalizado, nunca las cadenas en claro, y ningún mensaje
 * ni log de esta clase incluye el valor evaluado.
 *
 * <p>Normalización antes de calcular la huella: minúsculas y solo letras ASCII y dígitos (se quitan guiones,
 * guiones bajos, espacios y símbolos), de modo que {@code My-Secret-Key} y {@code my_secret_key} caen en la misma
 * huella. Para comprobar un valor sin la app (solo lectura):
 * {@code printf %s "$VALOR" | tr 'A-Z' 'a-z' | tr -cd 'a-z0-9' | sha256sum}.
 */
final class SecretosConocidos {

    /** Por qué se rechaza un secreto. Ninguna variante lleva el valor. */
    enum Problema { CONOCIDO, BAJA_ENTROPIA }

    /** Menos caracteres distintos que esto (sobre el valor sin espacios en los extremos) = baja entropía. */
    static final int DISTINTOS_MINIMOS = 12;

    /**
     * Huellas SHA-256 (hex, minúsculas) del valor normalizado. Se agrupan por origen; no se añade el valor en
     * claro ni en comentarios.
     */
    private static final Set<String> HUELLAS = Set.of(
        // Valor por defecto antiguo de JWT_SECRET (historial del repo)
        "2b1fa627178e3424e20ffd0e18b7440c322ad538d3c96aef1e3f60d99951c23c",
        // application-dev.properties (perfil dev)
        "4de29140f153477f71592dd89ac0795c35e6ec1db055813d7104091e31ab5301",
        // application-test.properties (perfil test)
        "7f0c093fb3e7b43553fc02d89bb90e4d52fefee4bc34eb2de30f67556a61e6ff",
        // workflows CI y commit-gate
        "9f9659bb8bc206e556fa363b15188e7b7cdb4cac1e37699ba7697403e21ec4d4",
        // dev.ps1 (historial)
        "a1c705346b05e00b50d64e471e01c47a84fa63e399eedd418fff44d2d1069ce9",
        // pruebas unitarias del repo
        "02929af418cf8fc14639a9f81feffd9e3d918c1c412effaf1ad45e09b9ad1e15",
        "4ce2f7cbbcd044cfdf4d2dcc5615cf5d61120dca38a0756561d46a3fd0eec9e0",
        // Tutoriales Spring/JJWT (hex 256 bits)
        "4c0bf08221f3d71e4ed7b093b627cc8d4cb32250d5d70abdffa457a3afbc04f2",
        "214ae3c57d6845d119cf1d4a02fe9b7e9b423236fe08af1e78d7ce11c1627a6d",
        "fb209da43e882690956c9e99481cb1e0b971bf63d0e4dc879b688669744c415f",
        "c334a0468f7d3753285f9b1212bda0a3ee9f0df17315642b58d4b0c37dd27b02",
        "b69836de2ba58ec532af7236640426f87c4b4c73e303cac4a5c76d3dc53f8a4d",
        "138e3c21f8c5581ec97cca6b029c0b232b5bc4bfe6d573ace3be91f80784e2b4",
        "83234de5a1a1073e86f9dd98b1d9c948855ff27a39c9a7872a91d4f2601e67ac",
        // Frases de ejemplo y documentación
        "2bb80d537b1da3e38bd30361aa855686bde0eacd7162fef6a25fe97bf527a25b",
        "ad165b11320bc91501ab08613cc3a48a62a6caca4d5c8b14ca82cc313b3b96cd",
        "652c7dc687d98c9889304ed2e408c74b611e86a40caa51c4b43f1dd5913c5cd0",
        "2afe16a6d630d94cd07c68d5e35568655bf5f60bef29c4f1321fc857816afec9",
        "96d509fb90816e5cb9e8f1a744c30019fb61dc4b41c31c3e2e83ac0d7d496352",
        "3fc385cecae0693e0482dc9698d4d66896e7090a5bcdbe00ce63e89abbfc80ff",
        "f44ef9e360834c4e49dc3cc321d8fa6f9750212362e90166e0c4bcd99d87e81a",
        "e5e2d0cf02bde03f260b9b6e4df97f4b41d38829c2b62b59f0c9625b8f90345c",
        "3a13b4d5575db7d6da215940841d4b7fb8679aefe51ca3aeda8514d2588a4bf7",
        "f75778f7425be4db0369d09af37a6c2b9a83dea0e53e7bd57412e4b060e607f7",
        "e706386a58190ee13247ffc85c07f5fee617aed1e339cd935e64bab32bfe8fc8",
        "53336a676c64c1396553b2b7c92f38126768827c93b64d9142069c10eda7a721",
        "057ba03d6c44104863dc7361fe4578965d1887360f90a0895882e58a6248fc86",
        "62f196fe59c6f78d7f332ae80f55e6e869d8e7fbc589855b5a1a21b9249408ca",
        "9b0a3628bf3d2508a8aa4f43fdffc0049658ba35791f6b6601843a36aad74596",
        "00810cf8b94d6fcb9c5de484d3bec4187620b3e2876e59aab90d852fe0f18fb6",
        "e9cfcc4980e32ec6f3e8fca563f4de3c5f53766a8f0cc37accffc8ce1d99ff98",
        "de371965cbb10e980f11762db81252eac15b80417daf8190fb191ff76a94d409",
        "37a8eec1ce19687d132fe29051dca629d164e2c4958ba141d5f4133a33f0688f",
        "fc83cfbfe5b67c15dfc24d35e3313ff3209a70d3c5ec7d52953538980ed84b98",
        "50d858e0985ecc7f60418aaf0cc5ab587f42c2570a884095a9e8ccacd0f6545c",
        "9e8c44052a778c1295a5872c00233e6e359025ba1a0aaf401d620d324010eb4a",
        "af2bdbe1aa9b6ec1e2ade1d694f41fc71a831d0268e9891562113d8a62add1bf",
        "429279d6231bc0f54b72b77d4eabd7382ca300f3159ef64cf25ce21467d64a49",
        "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
        "59953998e54a579be74c1b7344cd55c64981451b066a35c9d7baf5497f16d865",
        "52139e0edf152671d05585745ef33509c34d3b630c3e84ee9e40acf3db46c5cc",
        "202576c5dc6a55ad30cc72fcf23e6048f0356c347f0045e4a63da19ce99882f6",
        "15f3f2459f79830d82b6df6f0d050cd476ec43aa41b77f226561b3f2af024d9d",
        "fcf730b6d95236ecd3c9fc2d92d7b6b2bb061514961aec041d6c7a7192f592e4",
        "dd02b8d024c452f72198d728abb60a355dcbf0526c867909d39e09464cd72185",
        "5e884898da28047151d0e56f8dc6292773603d0d6aabbdd62a11ef721d1542d8",
        "ef92b778bafe771e89245b89ecbc08a44a4e166c06659911881f383d4473e94f",
        "ef797c8118f02dfb649607dd5d3f8c7623048c9c063d532cc95c5ed7a898a64f",
        "15e2b0d3c33891ebb0f1ef609ec419420c20e320ce94c65fbc8c3312448eb225",
        "c775e7b757ede630cd0aa1113bd102661ab38829ca52a6422ab782862f268646",
        "9f9f5111f7b27a781f1f1ddde5ebc2dd2b796bfc7365c9c28b548e564176929f",
        "65e84be33532fb784c48129675f9eff3a682b27168c0ea744b2cf58ee02337c5",
        "9a900403ac313ba27a1bc81f0932652b8020dac92c234d98fa0b06bf0040ecfd",
        "1c8bfe8f801d79745c4631d09fff36c82aa37fc4cce4fc946683d7b336b63032",
        "8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918",
        "240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9",
        "2ee3dde8f7997fa6ef8aaa0f7c5e4a530aaa13a69c665b48106f3315663210ce",
        "672b7eedbf6d289796596ac269c428c2264b6bd0609d6530be08cf74fb4be2fd",
        "2179f8e8da66100441a0a782429ecee2d7fe800c1db5ba0066cd88b1da1bf493",
        "ee7364e3404714d0ccc9342cb2bcb60a6b2a73214df38fb70385256ebb1a2cb3",
        "45e883897fdb361c6b08c0ffebadd157abe857e79964732890dc82505ff10c32",
        "c9e16d87e83a3fa5d9f18eb22d77bfaa8681c899e44c33970c62b2d6cdcb70c5",
        "09de8403e58852fb51f118531cfcbe814646c62d86934a9a6db64d9ae85c2497",
        "ac146f5da48638ba43d3fe8ad5f1afd1586581fbd824f6dfab8ad71bc39672bd",
        "4ca7e2eaf98ed497e0dbf2014ce870957e4122050659d964f98ef56b58199d75",
        "fe99c68503f8c2ded8c4918ba75979e0ff35f883b8076d61c72a1217da975056",
        "0cfc091fb1418786157ae92d1a65a10391934bd830aa9ef6a82ce98c790435d0",
        "064a4b1a5fd890e09d944531c0be396bbf027d697aa4d9bbe0e7ca6c9a8bf317",
        "eca55d4d28932ffffb6d0cfbe32487c179f9ed110c34ab239dbb81078e16b0aa",
        "ce721e89eff4f2c158e3a15850ffa6352b8dd42b2b5720850583a9c02a4fec63",
        "c179dbea62677fbab24805ecff9e3500239e3cee9f968edeab793bda35e97fad",
        "9d90fa5b8004e7534514869f64247096d25a70c356cbcedb58a54ae50f0edbb1",
        "3f482785c747ea0aa078b1b1d574058d8d82b29eb6390bd3d9cce4b4aabd7a66",
        "426f1e97d48f7e69b7b90a9143eb9e81da5d01b96474ae6b2017471bfa85dde7",
        "54ef6453548ca68d33dc886b446e4a3264bcfdb8fc5b7175a1440762a1a6c163",
        "2cb67c6ff3db6162f480fd00ebb5460d2ada9d03d23ef5b1fc0f3085818e0254",
        "61a1500f55ebf93e201462f0dcd8f34f3a5890becdba8cd9d77acd51e7d39734",
        "d85594f1582c29b17b0b76a610747b197d5903a55e4bbf70b8c413c4399b06ef",
        "2503becd663590f762442bd53fdaeabc52614e0197711b10b614e9474439a0ab",
        "ef94241c83994348157890c63f9dc3149bbb4f4888a31ba624bfe5ca26b925ff"
    );

    private SecretosConocidos() {}

    /** Vacío si el valor es aceptable; si no, el motivo. Un valor nulo o en blanco no se evalúa aquí (lo trata el validador). */
    static Optional<Problema> evaluar(String valor) {
        if (valor == null || valor.isBlank()) return Optional.empty();
        String limpio = valor.trim();
        if (HUELLAS.contains(huella(limpio))) return Optional.of(Problema.CONOCIDO);
        if (bajaEntropia(limpio)) return Optional.of(Problema.BAJA_ENTROPIA);
        return Optional.empty();
    }

    /** ¿Esta huella (ya calculada) está en la lista? Permite comprobar y probar entradas sin manejar el valor en claro. */
    static boolean esHuellaConocida(String huella) {
        return huella != null && HUELLAS.contains(huella);
    }

    /** SHA-256 (hex) del valor normalizado: minúsculas y solo [a-z0-9]. */
    static String huella(String valor) {
        String normalizado = normalizar(valor);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalizado.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible en la JVM", e);
        }
    }

    static String normalizar(String valor) {
        String minusculas = valor.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(minusculas.length());
        for (int i = 0; i < minusculas.length(); i++) {
            char c = minusculas.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Pocos caracteres distintos (un solo carácter repetido, p. ej.) o una cadena que es la repetición de un bloque
     * corto ({@code abcabcabc...}, {@code secretsecretsecret...}). Una clave aleatoria no cumple ninguna de las dos.
     */
    static boolean bajaEntropia(String valor) {
        if (valor.codePoints().distinct().count() < DISTINTOS_MINIMOS) return true;
        return esRepeticionDeBloque(valor);
    }

    private static boolean esRepeticionDeBloque(String s) {
        int n = s.length();
        for (int periodo = 1; periodo <= n / 2; periodo++) {
            boolean periodica = true;
            for (int i = periodo; i < n; i++) {
                if (s.charAt(i) != s.charAt(i - periodo)) {
                    periodica = false;
                    break;
                }
            }
            if (periodica) return true;
        }
        return false;
    }
}
