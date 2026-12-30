package com.hotclick.service;

import com.hotclick.service.telegram.TelegramTexto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.telegram.TelegramTurno;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP del bot de Telegram PARA CLIENTES (emprendedores/pymes).
 *
 * Es un bot distinto al de TelegramService (alertas internas de HotClick):
 * este habla con los dueños de negocio vinculados via hot_click_telegram_vinculacion_tb.
 *
 * Seguridad:
 *  - El webhook entrante se valida contra webhook-secret (header
 *    X-Telegram-Bot-Api-Secret-Token que Telegram reenvía en cada update).
 *  - Los envíos fallan en silencio (log) — nunca rompen la operación que los originó.
 */
@Service
public class TelegramClienteBotService {

    private static final Logger log = LoggerFactory.getLogger(TelegramClienteBotService.class);
    private static final String API_BASE = "https://api.telegram.org/bot";

    @Value("${telegram.client.bot-token:}")
    private String botToken;

    @Value("${telegram.client.bot-username:}")
    private String botUsername;

    @Value("${telegram.client.webhook-secret:}")
    private String webhookSecret;

    @Value("${app.url:http://localhost:8080}")
    private String appUrl;

    private static final Duration TIMEOUT_CONEXION = Duration.ofSeconds(5);
    private static final Duration TIMEOUT_LECTURA = Duration.ofSeconds(10);
    private static final Duration TIMEOUT_DESCARGA = Duration.ofSeconds(20);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestTemplate restTemplate;
    private final RestTemplate descargaTemplate;

    public TelegramClienteBotService() {
        this.restTemplate = restTemplateConTimeout(TIMEOUT_CONEXION, TIMEOUT_LECTURA);
        this.descargaTemplate = restTemplateConTimeout(TIMEOUT_CONEXION, TIMEOUT_DESCARGA);
    }

    private static RestTemplate restTemplateConTimeout(Duration conexion, Duration lectura) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(conexion);
        factory.setReadTimeout(lectura);
        return new RestTemplate(factory);
    }

    public boolean isConfigured() {
        return botToken != null && !botToken.isBlank();
    }

    private static final java.util.regex.Pattern SECRET_VALIDO = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,256}");

    /** Telegram exige secret_token con charset A-Za-z0-9_- y 1-256 chars; vacío = webhook inutilizable. */
    public boolean isWebhookSecretValido() {
        return webhookSecret != null && SECRET_VALIDO.matcher(webhookSecret).matches();
    }

    public String getBotUsername() {
        return botUsername;
    }

    /** Compara en tiempo constante el secret que Telegram manda en cada update. */
    public boolean validarSecret(String headerValue) {
        if (webhookSecret == null || webhookSecret.isBlank() || headerValue == null) return false;
        return java.security.MessageDigest.isEqual(
                webhookSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                headerValue.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public void enviarMensaje(Long chatId, String texto) {
        enviarMensaje(chatId, texto, null, true);
    }

    public void enviarMensaje(Long chatId, String texto, List<List<Map<String, Object>>> inlineKeyboard) {
        enviarMensaje(chatId, texto, inlineKeyboard, true);
    }

    /**
     * @param markdown false para texto libre de la IA — evita que un carácter especial
     *                 rompa el parseo de entities de Telegram y el mensaje no llegue.
     */
    public void enviarMensaje(Long chatId, String texto, List<List<Map<String, Object>>> inlineKeyboard, boolean markdown) {
        enviar(chatId, texto, inlineKeyboard, new Formato(markdown, false));
    }

    /**
     * Texto generado por IA: sin Markdown y sin vista previa de enlaces. Telegram visita la URL
     * para armar la vista previa aunque nadie toque el enlace; con datos de terceros en el prompt
     * eso serviría para sacar información a un servidor ajeno.
     */
    public void enviarMensajeIa(Long chatId, String texto, List<List<Map<String, Object>>> inlineKeyboard) {
        enviar(chatId, texto, inlineKeyboard, new Formato(false, true));
    }

    /** Cómo se publica el texto: Markdown y vista previa de enlaces. */
    private record Formato(boolean markdown, boolean sinVistaPrevia) {
        private Formato sinMarkdown() { return new Formato(false, sinVistaPrevia); }
    }

    private static final int MAX_TEXTO = 4096;

    /** Qué pasó con el intento de reescribir el panel. */
    private enum ResultadoEdicion {
        /** Telegram aceptó la edición. */
        EDITADA,
        /** «message is not modified»: el panel ya muestra ese texto, no hace falta publicar otro. */
        SIN_CAMBIOS,
        /** Telegram rechazó la edición con 400: el mensaje viejo no cambió, se publica uno nuevo. */
        RECHAZADA,
        /** No hay panel que editar (sin turno o chat distinto). */
        NO_APLICA
    }

    private void enviar(Long chatId, String texto, List<List<Map<String, Object>>> inlineKeyboard, Formato formato) {
        if (!isConfigured() || chatId == null) return;
        try {
            ResultadoEdicion edicion = editarPanelSiCorresponde(chatId, texto, inlineKeyboard, formato);
            if (edicion == ResultadoEdicion.EDITADA || edicion == ResultadoEdicion.SIN_CAMBIOS) {
                borrarEntradaDelTurno(chatId);
                return;
            }
            // Panel rechazado o inexistente: el mensaje sale como texto nuevo (en partes si excede 4096).
            publicarEnPartes(chatId, texto, inlineKeyboard, formato);
        } catch (Exception e) {
            log.error("[telegram-cliente] error enviando a chat {} — {}", TelegramTexto.chatEnmascarado(chatId), e.getClass().getSimpleName());
        }
    }

    private ResultadoEdicion editarPanelSiCorresponde(Long chatId, String texto,
            List<List<Map<String, Object>>> teclado, Formato formato) {
        TelegramTurno turno = TelegramTurno.actual();
        if (turno == null || !chatId.equals(turno.chatId())) return ResultadoEdicion.NO_APLICA;
        if (texto == null || texto.length() > MAX_TEXTO) return ResultadoEdicion.RECHAZADA;
        try {
            if (editar(chatId, turno.panelId(), texto, teclado, formato)) return ResultadoEdicion.EDITADA;
            return ResultadoEdicion.RECHAZADA;
        } catch (HttpClientErrorException e) {
            // 403, 429 u otro 4xx: no se repite el envío, el mensaje podría llegar dos veces.
            if (e.getStatusCode() != HttpStatus.BAD_REQUEST) throw e;
            String cuerpo = e.getResponseBodyAsString();
            if (esSinCambios(cuerpo)) return ResultadoEdicion.SIN_CAMBIOS;
            if (TelegramTexto.esErrorDeFormato(cuerpo) && formato.markdown()) {
                log.warn("[telegram-cliente] Markdown rechazado al editar, se reintenta como texto plano");
                try {
                    if (editar(chatId, turno.panelId(), texto, teclado, formato.sinMarkdown())) {
                        return ResultadoEdicion.EDITADA;
                    }
                } catch (HttpClientErrorException reintento) {
                    if (reintento.getStatusCode() != HttpStatus.BAD_REQUEST) throw reintento;
                    if (esSinCambios(reintento.getResponseBodyAsString())) return ResultadoEdicion.SIN_CAMBIOS;
                    // Otro 400: el panel viejo no cambió, el mensaje sale como texto nuevo.
                    return ResultadoEdicion.RECHAZADA;
                }
            }
            return ResultadoEdicion.RECHAZADA;
        }
    }

    private void publicarEnPartes(Long chatId, String texto, List<List<Map<String, Object>>> teclado, Formato formato) {
        List<String> partes = partir(texto);
        Long panel = null;
        for (int i = 0; i < partes.size(); i++) {
            // El teclado va solo en la última parte, que es la que queda como panel.
            boolean ultima = i == partes.size() - 1;
            panel = publicarNuevo(chatId, partes.get(i), ultima ? teclado : null, formato);
        }
        recordarPanel(chatId, panel);
        borrarEntradaDelTurno(chatId);
    }

    private Long publicarNuevo(Long chatId, String texto, List<List<Map<String, Object>>> teclado, Formato formato) {
        try {
            return idDeRespuesta(post("sendMessage", cuerpo(chatId, texto, teclado, formato)));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST
                    && formato.markdown() && TelegramTexto.esErrorDeFormato(e.getResponseBodyAsString())) {
                log.warn("[telegram-cliente] Markdown rechazado al publicar, se reenvía como texto plano");
                return idDeRespuesta(post("sendMessage", cuerpo(chatId, texto, teclado, formato.sinMarkdown())));
            }
            throw e;
        }
    }

    /** Telegram responde 400 «message is not modified» cuando el panel ya muestra ese texto. */
    private static boolean esSinCambios(String cuerpoRespuesta) {
        return cuerpoRespuesta != null && cuerpoRespuesta.contains("message is not modified");
    }

    /** Parte un texto largo en bloques de hasta 4096 caracteres, cortando en salto de línea o espacio y sin partir un emoji. */
    private static List<String> partir(String texto) {
        if (texto == null) return List.of("");
        if (texto.length() <= MAX_TEXTO) return List.of(texto);
        List<String> partes = new ArrayList<>();
        int desde = 0;
        while (desde < texto.length()) {
            int hasta = Math.min(desde + MAX_TEXTO, texto.length());
            if (hasta < texto.length()) {
                while (hasta > desde + 1 && cortaEmoji(texto, hasta)) hasta--;
                int corte = ultimoCorte(texto, desde, hasta);
                if (corte > desde) hasta = corte;
            }
            partes.add(texto.substring(desde, hasta));
            desde = hasta;
        }
        return partes;
    }

    /** ¿Cortar en {@code hasta} partiría un emoji (par suplente, ZWJ o selector de variación)? */
    private static boolean cortaEmoji(String texto, int hasta) {
        char antes = texto.charAt(hasta - 1);
        char despues = texto.charAt(hasta);
        return Character.isHighSurrogate(antes) || Character.isLowSurrogate(despues)
                || antes == '\u200D' || despues == '\u200D' || antes == '\uFE0F' || despues == '\uFE0F';
    }

    /** Último salto de línea o espacio antes de {@code hasta}, para no cortar una palabra a la mitad. */
    private static int ultimoCorte(String texto, int desde, int hasta) {
        for (int i = hasta - 1; i > desde; i--) {
            char c = texto.charAt(i);
            if (c == '\n' || c == ' ') return i + 1;
        }
        return -1;
    }

    private boolean editar(Long chatId, Long messageId, String texto,
            List<List<Map<String, Object>>> teclado, Formato formato) {
        if (messageId == null) return false;
        Map<String, Object> body = cuerpo(chatId, texto, teclado, formato);
        body.put("message_id", messageId);
        String respuesta = post("editMessageText", body);
        return respuesta != null && respuesta.contains("\"ok\":true");
    }

    private void recordarPanel(Long chatId, Long nuevo) {
        TelegramTurno turno = TelegramTurno.actual();
        if (turno == null || nuevo == null || !chatId.equals(turno.chatId())) return;
        turno.reemplazarPanel(nuevo);
    }

    private void borrarEntradaDelTurno(Long chatId) {
        TelegramTurno turno = TelegramTurno.actual();
        if (turno == null || !chatId.equals(turno.chatId())) return;
        Long borrar = turno.tomarBorrar();
        if (borrar == null) return;
        try {
            post("deleteMessage", Map.of("chat_id", chatId, "message_id", borrar));
        } catch (Exception e) {
            log.debug("[telegram-cliente] no se pudo borrar el mensaje {} — {}", borrar, e.getClass().getSimpleName());
        }
    }

    private Map<String, Object> cuerpo(Long chatId, String texto,
            List<List<Map<String, Object>>> teclado, Formato formato) {
        Map<String, Object> body = new HashMap<>();
        body.put("chat_id", chatId);
        body.put("text", texto);
        if (formato.markdown()) body.put("parse_mode", "Markdown");
        if (teclado != null && !teclado.isEmpty()) {
            body.put("reply_markup", Map.of("inline_keyboard", teclado));
        }
        if (formato.sinVistaPrevia()) {
            body.put("link_preview_options", Map.of("is_disabled", true));
        }
        return body;
    }

    private Long idDeRespuesta(String json) {
        if (json == null) return null;
        try {
            JsonNode nodo = JSON.readTree(json);
            if (!nodo.path("ok").asBoolean(false)) return null;
            long id = nodo.path("result").path("message_id").asLong(0);
            return id > 0 ? id : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Muestra "escribiendo…" en el chat mientras un proceso lento (la IA) trabaja. */
    public void enviarAccionEscribiendo(Long chatId) {
        if (!isConfigured() || chatId == null) return;
        try {
            post("sendChatAction", Map.of("chat_id", chatId, "action", "typing"));
        } catch (Exception e) {
            log.debug("[telegram-cliente] sendChatAction falló — {}", e.getClass().getSimpleName());
        }
    }

    /** Ack del botón presionado — quita el reloj de espera en el cliente de Telegram. */
    public void responderCallback(String callbackQueryId) {
        if (!isConfigured() || callbackQueryId == null) return;
        try {
            post("answerCallbackQuery", Map.of("callback_query_id", callbackQueryId));
        } catch (Exception e) {
            log.warn("[telegram-cliente] answerCallbackQuery falló — {}", e.getClass().getSimpleName());
        }
    }

    /**
     * Registra el webhook en Telegram apuntando a este backend, con el secret configurado.
     * Se invoca una sola vez desde el panel ADMIN (POST /api/telegram/admin/webhook).
     */
    public String configurarWebhook() {
        if (!isWebhookSecretValido()) {
            throw new IllegalStateException("webhook-secret vacío o inválido");
        }
        Map<String, Object> body = Map.of(
                "url", appUrl + "/api/webhooks/telegram",
                "secret_token", webhookSecret,
                "allowed_updates", List.of("message", "callback_query"),
                "drop_pending_updates", true
        );
        return post("setWebhook", body);
    }

    /**
     * Descarga un archivo enviado al bot (getFile → file_path → GET del binario).
     *
     * Seguridad:
     *  - Se valida file_size ANTES de descargar; si excede maxBytes se aborta.
     *  - file_path se rechaza si intenta escapar de la ruta del bot ("..", ruta absoluta).
     *  - Nunca lanza: devuelve null si algo falla y el caller decide el mensaje al usuario.
     */
    public byte[] descargarArchivo(String fileId, long maxBytes) {
        if (!isConfigured() || fileId == null || fileId.isBlank()) return null;
        try {
            String respuesta = post("getFile", Map.of("file_id", fileId));
            com.fasterxml.jackson.databind.JsonNode nodo =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(respuesta);
            if (!nodo.path("ok").asBoolean(false)) return null;

            long fileSize   = nodo.path("result").path("file_size").asLong(Long.MAX_VALUE);
            String filePath = nodo.path("result").path("file_path").asText("");
            if (fileSize > maxBytes) {
                log.warn("[telegram-cliente] archivo {} excede el límite ({} > {} bytes)", fileId, fileSize, maxBytes);
                return null;
            }
            if (filePath.isBlank() || filePath.contains("..") || filePath.startsWith("/")
                    || filePath.contains("?") || filePath.contains("#")
                    || filePath.contains("\\") || filePath.contains("%")) {
                log.warn("[telegram-cliente] file_path sospechoso para el archivo {} (no se registra la ruta)", fileId);
                return null;
            }

            // Stream a memoria con tope estricto: algunas respuestas no traen file_size confiable,
            // así que no se puede confiar solo en la validación previa.
            byte[] bytes = descargaTemplate.execute(
                    "https://api.telegram.org/file/bot" + botToken + "/" + filePath,
                    org.springframework.http.HttpMethod.GET,
                    null,
                    descarga -> {
                        try (java.io.InputStream in = descarga.getBody()) {
                            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                            byte[] chunk = new byte[8192];
                            long leidos = 0;
                            int n;
                            while ((n = in.read(chunk)) != -1) {
                                leidos += n;
                                if (leidos > maxBytes) return null;
                                buf.write(chunk, 0, n);
                            }
                            return buf.toByteArray();
                        }
                    });
            return bytes;
        } catch (Exception e) {
            log.error("[telegram-cliente] error descargando archivo {} — {}", fileId, e.getClass().getSimpleName());
            return null;
        }
    }

    private String post(String metodo, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.postForObject(
                API_BASE + botToken + "/" + metodo,
                new HttpEntity<>(body, headers),
                String.class);
    }

    /** Fila de un teclado inline: cada botón es {text, callback_data}. */
    public static Map<String, Object> boton(String texto, String callbackData) {
        return Map.of("text", texto, "callback_data", callbackData);
    }
}
