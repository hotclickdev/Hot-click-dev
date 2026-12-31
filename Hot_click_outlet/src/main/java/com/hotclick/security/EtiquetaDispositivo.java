package com.hotclick.security;

/**
 * Nombre corto y legible de un equipo a partir del User-Agent («Chrome · Android»), para que cada quien reconozca sus
 * sesiones. A propósito no guarda versiones, modelo ni el User-Agent completo.
 */
public final class EtiquetaDispositivo {

    private EtiquetaDispositivo() {
    }

    /** Null si no hay User-Agent o no se reconoce ni el navegador ni el sistema. */
    public static String de(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return null;
        String navegador = navegador(userAgent);
        String sistema = sistema(userAgent);
        if (navegador == null) return sistema;
        return sistema == null ? navegador : navegador + " · " + sistema;
    }

    /** El orden importa: casi todos los navegadores se anuncian además como Chrome o Safari. */
    private static String navegador(String ua) {
        if (ua.contains("Edg")) return "Edge";
        if (ua.contains("OPR/")) return "Opera";
        if (ua.contains("SamsungBrowser")) return "Samsung Internet";
        if (ua.contains("Firefox") || ua.contains("FxiOS")) return "Firefox";
        if (ua.contains("Chrome") || ua.contains("CriOS")) return "Chrome";
        if (ua.contains("Safari")) return "Safari";
        return null;
    }

    /** Android se anuncia además como Linux, e iPhone/iPad como «Mac OS X»: van primero. */
    private static String sistema(String ua) {
        if (ua.contains("Android")) return "Android";
        if (ua.contains("iPhone")) return "iPhone";
        if (ua.contains("iPad")) return "iPad";
        if (ua.contains("Windows")) return "Windows";
        if (ua.contains("Mac OS X")) return "Mac";
        if (ua.contains("Linux")) return "Linux";
        return null;
    }
}
