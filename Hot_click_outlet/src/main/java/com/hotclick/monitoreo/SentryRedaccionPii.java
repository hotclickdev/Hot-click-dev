package com.hotclick.monitoreo;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * INF-03: redacta datos personales antes de enviar eventos a Sentry y frena los repetidos ({@link SentryTopeEventos}).
 * Falla cerrado: si algo falla al redactar, el evento se descarta (null).
 * Los nombres y direcciones en texto libre no se pueden reconocer: solo salen ocultos si van como {@code nombre=…}
 * o dentro del detalle de un error de base de datos. No los pongás en mensajes de log.
 */
@Component
public class SentryRedaccionPii implements SentryOptions.BeforeSendCallback {

    /** Credenciales en texto libre: Bearer, Basic, sk_/pk_, ghp_, AKIA, token de bot (Telegram), Slack xox*, JWT. Van primero. */
    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern TOKEN_BOT = Pattern.compile("(?<![0-9])\\d{6,12}:[A-Za-z0-9_-]{30,}");
    private static final Pattern BASIC = Pattern.compile("(?i)\\bBasic\\s+[A-Za-z0-9+/]{8,}={0,2}");
    private static final Pattern CLAVE_SK_PK = Pattern.compile("\\b[sp]k_[A-Za-z0-9_]{10,}");
    private static final Pattern TOKEN_GITHUB = Pattern.compile("\\bghp_[A-Za-z0-9]{20,}");
    private static final Pattern AWS_KEY_ID = Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b");
    private static final Pattern TOKEN_SLACK = Pattern.compile("\\bxox[abposr]-[A-Za-z0-9-]{10,}");
    private static final Pattern JWT = Pattern.compile("\\beyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern CORREO = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    /** IBAN CR: CR + 20 dígitos, con o sin espacios. Va antes que la cédula. */
    private static final Pattern IBAN_CR = Pattern.compile("(?i)\\bCR\\s?(?:\\d\\s?){19}\\d\\b");
    /** Cédula CR: física 0-0000-0000 / 9 dígitos, jurídica 3-101-000000, DIMEX 11-12 dígitos. */
    private static final Pattern CEDULA = Pattern.compile("\\b\\d{1,2}-\\d{3,4}-\\d{4,6}\\b|\\b\\d{9,12}\\b");
    /** Teléfono: +506 0000-0001, 0000 0001, 00000001 y similares. */
    private static final Pattern TELEFONO = Pattern.compile("(?:\\+\\d{1,3}[\\s-]?)?\\b\\d{4}[\\s-]?\\d{4}\\b");

    /** QA4-004: detalle de Postgres/H2 con la fila entera. Se corta hasta el final: los valores pueden traer saltos de línea. */
    private static final Pattern DETALLE_SQL = Pattern.compile(
            "(?s)(\\bDetail:|\\bDetalle:|Failing row contains|La fila que falla contiene|\\b(?:Key|llave) \\([^)\\r\\n]*\\)=).*");
    /** Hash de contraseña (BCrypt o Argon2). */
    private static final Pattern HASH = Pattern.compile("\\$(?:2[abxy]?|argon2(?:id|i|d))\\$[A-Za-z0-9$./,=+-]+");
    /** Valor entre comillas, sin recursión por carácter (un cuerpo grande no desborda la pila). */
    private static final String ENTRE_COMILLAS = "\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"";
    /** {@code clave=valor} y {@code "clave":"valor"} de campos secretos o de contacto (JSON de terceros, toString). */
    private static final Pattern CAMPO = Pattern.compile(
            "(?i)((?<![A-Za-z])(?:password|contrasena|contraseña|clave|token|secret|api[_-]?key|otp|email|correo|telefono|phone|cedula|identificacion)"
                    + "\"?\\s*[:=]\\s*)(" + ENTRE_COMILLAS + "|[^\\s,;&)}\\[{\"][^\\s,;&)}]*)");
    /** Igual, para nombres y direcciones: el valor sin comillas puede tener varias palabras. */
    private static final Pattern CAMPO_NOMBRE = Pattern.compile(
            "(?i)((?<![A-Za-z])(?:nombre|apellidos?|direccion|dirección|address|name)\"?\\s*[:=]\\s*)("
                    + ENTRE_COMILLAS + "|[^\\s,;&)}\\[{\"][^,;&)}\\r\\n]*)");

    private final SentryTopeEventos tope;

    public SentryRedaccionPii() {
        this(new SentryTopeEventos(Clock.systemUTC()));
    }

    SentryRedaccionPii(SentryTopeEventos tope) {
        this.tope = tope;
    }

    public static String redactar(String s) {
        if (s == null) return null;
        // Rutas con token de enlace (tienda rápida, invitación de equipo): 4 caracteres + «…», igual que los logs.
        String r = com.hotclick.security.RutaLogSegura.enmascarar(s);
        r = DETALLE_SQL.matcher(r).replaceAll("$1 [redactado]");
        r = HASH.matcher(r).replaceAll("[hash]");
        r = com.hotclick.utils.IpEnmascarada.redactarEnTexto(r);
        r = BEARER.matcher(r).replaceAll("Bearer [token]");
        r = BASIC.matcher(r).replaceAll("Basic [token]");
        r = TOKEN_BOT.matcher(r).replaceAll("[token]");
        r = CLAVE_SK_PK.matcher(r).replaceAll("[token]");
        r = TOKEN_GITHUB.matcher(r).replaceAll("[token]");
        r = AWS_KEY_ID.matcher(r).replaceAll("[token]");
        r = TOKEN_SLACK.matcher(r).replaceAll("[token]");
        r = JWT.matcher(r).replaceAll("[token]");
        r = CORREO.matcher(r).replaceAll("[correo]");
        r = IBAN_CR.matcher(r).replaceAll("[iban]");
        r = CEDULA.matcher(r).replaceAll("[cedula]");
        r = TELEFONO.matcher(r).replaceAll("[telefono]");
        r = CAMPO.matcher(r).replaceAll("$1[redactado]");
        return CAMPO_NOMBRE.matcher(r).replaceAll("$1[redactado]");
    }

    private static Object redactarValor(Object v) {
        return v == null ? null : redactar(String.valueOf(v));
    }

    @Override
    public SentryEvent execute(SentryEvent event, Hint hint) {
        try {
            SentryEvent redactado = redactarEvento(event);
            return tope.permitir(redactado) ? redactado : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    SentryEvent redactarEvento(SentryEvent event) {
        Message m = event.getMessage();
        if (m != null) {
            m.setMessage(redactar(m.getMessage()));
            m.setFormatted(redactar(m.getFormatted()));
            // Los parámetros sueltos pierden el contexto que permite redactarlos; el texto formateado ya los trae.
            m.setParams(null);
        }
        if (event.getExceptions() != null) {
            for (SentryException e : event.getExceptions()) e.setValue(redactar(e.getValue()));
        }
        Map<String, Object> extras = event.getExtras();
        if (extras != null) {
            new HashMap<>(extras).forEach((k, v) -> event.setExtra(k, redactarValor(v)));
        }
        if (event.getBreadcrumbs() != null) {
            for (Breadcrumb b : event.getBreadcrumbs()) {
                b.setMessage(redactar(b.getMessage()));
                new HashMap<>(b.getData()).forEach((k, v) -> b.setData(k, redactarValor(v)));
            }
        }
        if (event.getContexts().get("MDC") instanceof Map<?, ?> mdc) {
            Map<String, Object> limpio = new HashMap<>();
            mdc.forEach((k, v) -> limpio.put(String.valueOf(k), redactarValor(v)));
            event.getContexts().put("MDC", limpio);
        }
        if (event.getTransaction() != null) event.setTransaction(redactar(event.getTransaction()));
        event.setUser(null);
        Map<String, String> tags = event.getTags();
        if (tags != null) {
            new HashMap<>(tags).forEach((k, v) -> event.setTag(k, redactar(v)));
        }
        Request req = event.getRequest();
        if (req != null) {
            req.setCookies(null);
            req.setHeaders(null);
            req.setQueryString(null);
            req.setData(null);
            req.setUrl(redactar(req.getUrl()));
        }
        return event;
    }
}
