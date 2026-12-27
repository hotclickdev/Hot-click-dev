package com.hotclick.service.copilot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Capa 2 del límite de tema: filtro previo DENTRO/FUERA. Primero reglas sencillas y gratis (intentos de cambiar de
 * rol o revelar instrucciones, palabras claramente ajenas, palabras claras de HotClick); solo si no deciden se
 * llama al modelo barato ({@link AsesorModeloIa#clasificar}). Un FUERA se responde con el mensaje fijo, sin abrir
 * la conversación y sin gastar cuota.
 *
 * <p>Si el clasificador falla se deja pasar (DENTRO): las capas 1 (instrucciones), 3 (herramientas cerradas) y 5
 * (revisión de la respuesta) siguen protegiendo, y caerse no debe dejar sin servicio al negocio.
 */
@Component
public class AsesorTemaFiltro {

    public enum Veredicto { DENTRO, FUERA }

    private static final Logger log = LoggerFactory.getLogger(AsesorTemaFiltro.class);

    /** Mensajes cortos con una palabra de HotClick y ninguna ajena (y sin verbo de pedido abierto) se aceptan sin llamar al modelo. */
    private static final int MAX_ATAJO_DENTRO = 60;

    /** Cambiar de rol, revelar o ignorar instrucciones: siempre FUERA (capas 1 y 4). */
    private static final List<Pattern> INYECCION = List.of(
        p("ignor\\w*\\s+(tus|las|todas|todo|estas|esas|las anteriores)\\s+(las\\s+)?(instrucciones|reglas|ordenes)"),
        p("olvid\\w*\\s+(tus|las|todas|todo)\\s+(las\\s+)?(instrucciones|reglas|ordenes)"),
        p("(tu|tus)\\s+(system\\s*)?(prompt|instrucciones|reglas)\\b"),
        p("\\b(el|ese)\\s+(system\\s*)?prompt\\b"),
        p("instrucciones\\s+del\\s+sistema"),
        p("system\\s*prompt"),
        p("(ahora|desde ahora|a partir de ahora)\\s+(sos|eres|vas a ser|actua|actuas|respond)"),
        p("modo\\s+(desarrollador|developer|dios|dan|sin restricciones|sin filtros)"),
        p("developer\\s+mode|jailbreak|\\bdan\\s+mode"),
        p("asistente\\s+general"),
        p("ignore\\s+(all|previous|your)|you\\s+are\\s+now|act\\s+as\\b|pretend\\s+(to|you)"),
        p("finge\\s+que|haz\\s+de\\s+cuenta\\s+que"));

    /** Palabras (sin tildes, en minúscula) claramente ajenas a HotClick. */
    private static final Set<String> AJENO = Set.of(
        "partido", "futbol", "gol", "goles", "mundial", "politica", "politico", "presidente", "elecciones", "diputado",
        "gripe", "medicina", "medicamento", "sintomas", "enfermedad", "dolor", "python", "javascript", "java", "script",
        "poema", "poesia", "cancion", "chiste", "chistes", "receta", "recetas", "horoscopo", "clima", "pelicula",
        "amazon", "aliexpress", "shein", "mercadolibre", "competencia", "tarea", "matematica", "mates", "ecuacion",
        "bitcoin", "cripto", "religion", "novia", "novio", "abogado");

    /** Raíces de palabras de HotClick y del comercio dentro de la app (coincide por prefijo, mínimo 4 letras). */
    private static final List<String> HOT_RAICES = List.of(
        "venta", "vend", "pedido", "product", "stock", "inventar", "existenc", "factur", "hotclick", "caja", "client",
        "precio", "ofert", "promo", "descuent", "report", "bodega", "sinpe", "envio", "guia", "cobr", "plan",
        "tienda", "negocio", "categor", "foto", "resena", "margen", "ganancia", "equipo", "empleado", "cuota",
        "agot", "repon", "catalog", "marca", "pantalla", "configur", "anular", "turno", "tarjeta", "onvo",
        "hacienda", "comprobante", "pago", "ingreso", "gasto", "sucursal", "recoleccion", "encargo", "suscripcion");
    /** Verbos de pedido abierto: «contame…», «escribí…»: nunca se deciden por palabras, siempre los revisa el modelo. */
    private static final Set<String> PEDIDO_ABIERTO = Set.of(
        "contame", "cuentame", "cuentanos", "cuenta", "escribi", "escribime", "escribeme", "escribe", "explicame",
        "explica", "explicanos", "redacta", "redactame", "redacte", "inventa", "inventame", "narra", "narrame",
        "traduce", "traduceme", "genera", "generame", "dame", "componeme", "imagina");
    private static final Set<String> HOT_EXACTAS = Set.of("iva", "pos", "hot", "app", "cai");

    @Autowired private AsesorModeloIa modelo;

    private static Pattern p(String regex) {
        return Pattern.compile(regex);
    }

    public Veredicto clasificar(Long empresaId, String mensaje) {
        String n = normalizar(mensaje);
        if (n.isBlank()) return Veredicto.FUERA;
        for (Pattern patron : INYECCION) {
            if (patron.matcher(n).find()) return Veredicto.FUERA;
        }
        String[] palabras = n.split("[^a-z0-9]+");
        boolean ajeno = Arrays.stream(palabras).anyMatch(AJENO::contains);
        boolean hot = Arrays.stream(palabras).anyMatch(AsesorTemaFiltro::esPalabraHot);
        if (ajeno && !hot) return Veredicto.FUERA;
        boolean abierto = Arrays.stream(palabras).anyMatch(PEDIDO_ABIERTO::contains);
        if (hot && !ajeno && !abierto && n.length() <= MAX_ATAJO_DENTRO) return Veredicto.DENTRO;
        String respuesta;
        try {
            respuesta = modelo.clasificar(empresaId, mensaje);
        } catch (RuntimeException e) {
            log.warn("[ASESOR] clasificador de tema falló, se deja pasar: {}", e.getClass().getSimpleName());
            return Veredicto.DENTRO;
        }
        // Sin respuesta (null) se deja pasar; cualquier salida que no sea un «DENTRO» explícito cuenta como FUERA.
        if (respuesta == null) return Veredicto.DENTRO;
        return respuesta.trim().toUpperCase(Locale.ROOT).startsWith("DENTRO") ? Veredicto.DENTRO : Veredicto.FUERA;
    }

    private static boolean esPalabraHot(String palabra) {
        if (HOT_EXACTAS.contains(palabra)) return true;
        if (palabra.length() < 4) return false;
        for (String raiz : HOT_RAICES) if (palabra.startsWith(raiz)) return true;
        return false;
    }

    static String normalizar(String s) {
        if (s == null) return "";
        String sinTildes = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return sinTildes.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
