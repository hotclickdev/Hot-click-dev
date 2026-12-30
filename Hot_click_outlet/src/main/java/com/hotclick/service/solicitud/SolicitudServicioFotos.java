package com.hotclick.service.solicitud;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.hotclick.model.ImagenModerada;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.SupabaseStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Fotos de las solicitudes de servicio (endpoint público, sin cuenta). Antes iban al bucket público sin pasar por
 * el filtro: cualquiera podía alojar imágenes y pegar esa URL en un producto. Ahora:
 * <ul>
 *   <li>se re-codifican y se guardan en el bucket PRIVADO ({@value #CARPETA}/UUID.ext) y pasan por el filtro de
 *       imágenes ({@link ImageModerationService#subirPrivadaModerada});</li>
 *   <li>la solicitud guarda solo una referencia ({@value #RUTA}UUID.ext), que sin firma no sirve nada;</li>
 *   <li>al listar, al ADMIN y al dueño de la solicitud se les entrega una URL firmada de vida corta
 *       ({@code ?e=<vence>&s=<HMAC>}). Al dueño no se le firman fotos rechazadas por el filtro.</li>
 * </ul>
 * La firma usa {@code jwt.secret} con un propósito propio y se compara en tiempo constante.
 */
@Service
public class SolicitudServicioFotos {

    public static final String CARPETA = "privado/servicios-solicitudes";
    public static final String RUTA = "/api/servicios/fotos/";
    /** Carpeta del bucket público donde quedaban estas fotos antes de pasar a privado. */
    private static final String CARPETA_VIEJA = "servicios/solicitudes/";
    static final Pattern NOMBRE = Pattern.compile(
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.](jpg|jpeg|png|webp)");
    private static final String ALG = "HmacSHA256";
    private static final String PROPOSITO = "servicio-foto|";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ImageModerationService moderacion;
    private final SupabaseStorageService storage;

    @Value("${jwt.secret:}")
    String secret;

    @Value("${app.url:https://hotclick.lat}")
    String appUrl;

    @Value("${hotclick.servicios.foto-url-minutos:15}")
    long vidaMinutos = 15;

    LongSupplier relojSegundos = () -> System.currentTimeMillis() / 1000L;

    public SolicitudServicioFotos(ImageModerationService moderacion, SupabaseStorageService storage) {
        this.moderacion = moderacion;
        this.storage = storage;
    }

    /** Sube la foto a privado, pasa por el filtro y devuelve la referencia a guardar en la solicitud. */
    public String subir(MultipartFile file) throws IOException {
        String clave = moderacion.subirPrivadaModerada(file, CARPETA, ImageModerationService.ORIGEN_SOLICITUD);
        String nombre = clave.substring(clave.lastIndexOf('/') + 1);
        if (!NOMBRE.matcher(nombre).matches()) throw new IllegalStateException("Clave de foto inesperada");
        return RUTA + nombre;
    }

    /** True si el texto es una referencia a una foto privada de solicitud (lo único que acepta POST /api/servicios). */
    public static boolean esReferencia(String valor) {
        return valor != null && valor.startsWith(RUTA) && NOMBRE.matcher(valor.substring(RUTA.length())).matches();
    }

    /**
     * Cambia cada referencia del JSON de fotos por una URL firmada. Las URLs viejas (antes de este cambio) se
     * dejan como estaban. Sin firma posible (sin clave) o con JSON roto, las referencias se quitan.
     */
    public String firmarFotos(String fotosUrls, boolean admin) {
        if (fotosUrls == null || fotosUrls.isBlank()) return fotosUrls;
        try {
            JsonNode nodo = JSON.readTree(fotosUrls);
            if (!nodo.isArray()) return null;
            ArrayNode salida = JSON.createArrayNode();
            for (JsonNode item : nodo) {
                if (!item.isTextual()) continue;
                String valor = item.asText();
                if (!esReferencia(valor)) {
                    salida.add(valor);
                    continue;
                }
                String nombre = valor.substring(RUTA.length());
                if (!admin && rechazada(nombre)) continue;
                salida.add(urlFirmada(nombre));
            }
            return JSON.writeValueAsString(salida);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Borra del almacenamiento las fotos de una solicitud. Si el almacenamiento falla, lanza: quien llama no debe
     * borrar la fila, porque sin ella la foto queda huérfana. Repetirlo es inofensivo.
     * No toca las que rechazó el filtro (se conservan en privado como evidencia) ni las URLs de otras carpetas o sitios.
     */
    public void eliminarFotos(String fotosUrls) {
        for (String valor : valores(fotosUrls)) eliminarFoto(valor);
    }

    private void eliminarFoto(String valor) {
        if (esReferencia(valor)) {
            String nombre = valor.substring(RUTA.length());
            if (rechazada(nombre)) return;
            storage.eliminarPrivado(CARPETA + "/" + nombre);
            moderacion.olvidarPrivada(CARPETA + "/" + nombre);
            return;
        }
        String clave = storage.claveDeUrlPublica(valor);
        if (clave != null && clave.toLowerCase(Locale.ROOT).startsWith(CARPETA_VIEJA)) storage.eliminarPublico(clave);
    }

    /** Textos del JSON de fotos; vacío si no hay o si está roto. */
    private static List<String> valores(String fotosUrls) {
        List<String> salida = new ArrayList<>();
        if (fotosUrls == null || fotosUrls.isBlank()) return salida;
        try {
            for (JsonNode item : JSON.readTree(fotosUrls)) {
                if (item.isTextual()) salida.add(item.asText());
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return List.of();
        }
        return salida;
    }

    String urlFirmada(String nombre) {
        long vence = relojSegundos.getAsLong() + Math.max(1, vidaMinutos) * 60L;
        String base = com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(appUrl == null ? "" : appUrl.trim());
        return base + RUTA + nombre + "?e=" + vence + "&s=" + URLEncoder.encode(firma(nombre, vence), StandardCharsets.UTF_8);
    }

    /** Bytes de la foto si la firma es válida y no venció; si no, {@link IllegalArgumentException}. */
    public byte[] leerFirmada(String nombre, String e, String s) {
        if (!firmaValida(nombre, e, s)) throw new IllegalArgumentException("Enlace inválido o vencido");
        return storage.leerPrivado(CARPETA + "/" + nombre);
    }

    boolean firmaValida(String nombre, String e, String s) {
        if (nombre == null || !NOMBRE.matcher(nombre).matches() || e == null || s == null || s.length() > 128) return false;
        long vence;
        try {
            vence = Long.parseLong(e);
        } catch (NumberFormatException ex) {
            return false;
        }
        boolean ok = MessageDigest.isEqual(firma(nombre, vence).getBytes(StandardCharsets.UTF_8),
            s.getBytes(StandardCharsets.UTF_8));
        return ok && relojSegundos.getAsLong() < vence;
    }

    private boolean rechazada(String nombre) {
        return moderacion.porClavePrivada(CARPETA + "/" + nombre)
            .map(f -> ImagenModerada.RECHAZADA.equals(f.getEstado()))
            .orElse(false);
    }

    private String firma(String nombre, long vence) {
        if (secret == null || secret.isBlank()) throw new IllegalStateException("Sin clave para firmar la foto");
        try {
            Mac mac = Mac.getInstance(ALG);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALG));
            return HexFormat.of().formatHex(mac.doFinal((PROPOSITO + nombre + "|" + vence).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo firmar la foto", ex);
        }
    }
}
