package com.hotclick.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La IP es dato personal: no va completa a logs, correos ni avisos de operación.
 * IPv4 "190.10.20.30" → "190.10.20.xxx"; IPv6 conserva solo los dos primeros grupos.
 */
public final class IpEnmascarada {

    private static final String OCTETO = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])(" + OCTETO + "\\.){3}" + OCTETO + "(?![\\d.]*\\d)");
    /** Candidato a IPv6 (incluida la forma comprimida "2001:db8::1"); esIpv6 decide si lo es. */
    private static final Pattern IPV6 = Pattern.compile("(?<![\\w:])[0-9A-Fa-f:]{2,39}(?![\\w:])");

    private IpEnmascarada() {}

    /** Enmascara una IP suelta; vacío si viene null/en blanco; texto que no parece IP → "***". */
    public static String enmascarar(String ip) {
        if (ip == null || ip.isBlank()) return "";
        String t = ip.trim();
        if (IPV4.matcher(t).matches()) return mascaraV4(t);
        if (esIpv6(t)) return mascaraV6(t);
        return "***";
    }

    /** Enmascara cada IP que aparezca dentro de un texto libre (mensajes de alerta, detalles). */
    public static String enmascararEnTexto(String texto) {
        return reemplazar(texto, true);
    }

    /** Quita por completo cada IP de un texto libre ("[ip]"): para destinos externos como Sentry/Telegram. */
    public static String redactarEnTexto(String texto) {
        return reemplazar(texto, false);
    }

    private static String reemplazar(String texto, boolean enmascarar) {
        if (texto == null) return null;
        String r = reemplazarCon(IPV4, texto, enmascarar);
        return reemplazarCon(IPV6, r, enmascarar);
    }

    private static String reemplazarCon(Pattern p, String texto, boolean enmascarar) {
        Matcher m = p.matcher(texto);
        return m.replaceAll(res -> {
            String s = res.group();
            if (p == IPV6 && !esIpv6(s)) return Matcher.quoteReplacement(s);
            return Matcher.quoteReplacement(enmascarar ? enmascarar(s) : "[ip]");
        });
    }

    /**
     * IPv6 completa (4 a 8 grupos, como antes) o comprimida con un solo "::" ("2001:db8::1", "fe80::1", "::1").
     * Sin regex con repeticiones anidadas: se valida grupo por grupo.
     */
    static boolean esIpv6(String s) {
        if (s == null || s.length() < 2 || s.length() > 39) return false;
        int doble = s.indexOf("::");
        if (doble < 0) {
            int g = gruposHex(s);
            return g >= 4 && g <= 8;
        }
        String izq = s.substring(0, doble);
        String der = s.substring(doble + 2);
        if (der.contains("::")) return false;
        int gi = izq.isEmpty() ? 0 : gruposHex(izq);
        int gd = der.isEmpty() ? 0 : gruposHex(der);
        if (gi < 0 || gd < 0) return false;
        return gi + gd >= 1 && gi + gd <= 7;
    }

    /** Cantidad de grupos hex de 1 a 4 separados por ":" (sin grupos vacíos); -1 si no lo es. */
    private static int gruposHex(String s) {
        String[] partes = s.split(":", -1);
        for (String g : partes) {
            if (g.isEmpty() || g.length() > 4) return -1;
        }
        return partes.length;
    }

    private static String mascaraV4(String ip) {
        return ip.substring(0, ip.lastIndexOf('.')) + ".xxx";
    }

    private static String mascaraV6(String ip) {
        String[] g = ip.split(":", -1);
        return g[0] + ":" + g[1] + ":…";
    }
}
