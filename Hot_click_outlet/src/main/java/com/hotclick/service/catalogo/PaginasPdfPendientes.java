package com.hotclick.service.catalogo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Hallazgo 11: las páginas rasterizadas de un PDF importado ya no se suben al bucket público durante la
 * extracción. Quedan acá, en memoria, con una referencia opaca ({@code pdf-pagina:<uuid>}) atada al usuario
 * que subió el PDF. Solo se publican (pasando por el filtro de imágenes) cuando ese mismo usuario confirma
 * la importación de un producto que la usa. Lo que no se confirma vence y se descarta.
 *
 * <p>Acotado: TTL y tope de bytes totales; al pasarse se descartan las más viejas. Un solo nodo: si la app
 * corre en varias instancias, la confirmación debe caer en la misma (o la imagen queda vacía, editable).</p>
 */
@Component
public class PaginasPdfPendientes {

    public static final String PREFIJO = "pdf-pagina:";

    /** Página pendiente. La URL se llena una sola vez, al publicarla (bajo el candado de la propia página). */
    private static final class Pagina {
        private final byte[] jpg;
        private final String duenio;
        private final Instant vence;
        private String urlPublicada;

        Pagina(byte[] jpg, String duenio, Instant vence) {
            this.jpg = jpg;
            this.duenio = duenio;
            this.vence = vence;
        }
    }

    private final Map<String, Pagina> paginas = new LinkedHashMap<>();
    private final Duration ttl;
    private final long maxBytes;
    private final Clock reloj;
    private long bytesActuales;

    @Autowired
    public PaginasPdfPendientes(
            @Value("${hotclick.catalogo.pdf.paginas-pendientes-minutos:60}") long minutos,
            @Value("${hotclick.catalogo.pdf.paginas-pendientes-max-mb:96}") long maxMb) {
        this(Duration.ofMinutes(Math.max(1, minutos)), Math.max(1, maxMb) * 1024 * 1024, Clock.systemUTC());
    }

    PaginasPdfPendientes(Duration ttl, long maxBytes, Clock reloj) {
        this.ttl = ttl;
        this.maxBytes = maxBytes;
        this.reloj = reloj;
    }

    public static boolean esReferencia(String url) {
        return url != null && url.startsWith(PREFIJO);
    }

    /** Guarda la página para el usuario actual y devuelve la referencia opaca. */
    public synchronized String guardar(byte[] jpg) {
        purgarVencidas();
        String ref = PREFIJO + UUID.randomUUID();
        paginas.put(ref, new Pagina(jpg.clone(), usuarioActual(), reloj.instant().plus(ttl)));
        bytesActuales += jpg.length;
        Iterator<Map.Entry<String, Pagina>> it = paginas.entrySet().iterator();
        while (bytesActuales > maxBytes && it.hasNext()) {
            Map.Entry<String, Pagina> masVieja = it.next();
            if (masVieja.getKey().equals(ref)) break;
            bytesActuales -= masVieja.getValue().jpg.length;
            it.remove();
        }
        return ref;
    }

    /**
     * Publica la página (una sola vez: varios productos pueden salir de la misma página) con la función dada,
     * solo si la pide el mismo usuario que subió el PDF y no venció. Devuelve la URL pública o null.
     */
    public String publicar(String ref, Function<byte[], String> subir) {
        String usuario = usuarioActual();
        if (usuario.isEmpty()) return null;
        Pagina p;
        synchronized (this) {
            purgarVencidas();
            p = paginas.get(ref);
        }
        if (p == null || !p.duenio.equals(usuario)) return null;
        // La subida (red) va fuera del candado general: no frena a otros usuarios.
        synchronized (p) {
            if (p.urlPublicada == null) p.urlPublicada = subir.apply(p.jpg);
            return p.urlPublicada;
        }
    }

    synchronized int cantidad() {
        return paginas.size();
    }

    private void purgarVencidas() {
        Instant ahora = reloj.instant();
        Iterator<Map.Entry<String, Pagina>> it = paginas.entrySet().iterator();
        while (it.hasNext()) {
            Pagina p = it.next().getValue();
            if (p.vence.isBefore(ahora)) {
                bytesActuales -= p.jpg.length;
                it.remove();
            }
        }
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? "" : auth.getName();
    }
}
