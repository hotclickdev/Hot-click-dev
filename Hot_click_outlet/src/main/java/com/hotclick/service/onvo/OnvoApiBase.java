package com.hotclick.service.onvo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Dirección base de la API de ONVO. Siempre es la oficial, salvo en una simulación local explícita.
 *
 * <p>Para probar el flujo completo de pagos en una máquina de desarrollo se puede apuntar a un servidor
 * ONVO falso con {@code ONVO_API_BASE}. Eso solo se acepta si se cumplen TODAS estas condiciones:
 * perfil {@code sim} junto a {@code dev} o {@code test}, ningún perfil {@code prod}/{@code production}
 * (en cualquier mayúscula) y un destino que sea el propio equipo ({@code localhost}, {@code 127.0.0.1}
 * o {@code [::1]}). En cualquier otro caso se usa la dirección oficial y la configuración se ignora,
 * así una variable mal puesta nunca desvía la llave secreta hacia otro servidor.
 */
public final class OnvoApiBase {

    /** API oficial de ONVO. */
    public static final String PRODUCCION = "https://api.onvopay.com/v1";

    private static final Logger log = LoggerFactory.getLogger(OnvoApiBase.class);
    private static final Profiles PERFIL_SIM = Profiles.of("sim & (dev | test) & !prod & !production");
    private static final Set<String> HOSTS_LOCALES = Set.of("localhost", "127.0.0.1", "[::1]");

    private OnvoApiBase() {
    }

    /**
     * @param configurada valor de {@code onvo.api-base} (puede ser nulo o vacío)
     * @param env         entorno de Spring; sin él no hay forma de saber el perfil y se usa la oficial
     * @return la dirección sin barra final: la oficial o, solo en simulación local, la configurada
     */
    public static String resolver(String configurada, Environment env) {
        if (configurada == null || configurada.isBlank()) return PRODUCCION;
        String valor = sinBarraFinal(configurada.trim());
        if (PRODUCCION.equals(valor)) return PRODUCCION;
        if (env == null || esProduccion(env) || !env.acceptsProfiles(PERFIL_SIM) || !esDestinoLocal(valor)) {
            log.error("[onvo] ONVO_API_BASE ignorada: solo se acepta con perfil sim y destino local. Se usa la API oficial.");
            return PRODUCCION;
        }
        log.warn("[onvo] API de ONVO apuntada a un servidor local de simulación. No cobra nada real.");
        return valor;
    }

    private static boolean esProduccion(Environment env) {
        for (String p : env.getActiveProfiles()) {
            String n = p == null ? "" : p.trim().toLowerCase(Locale.ROOT);
            if (n.equals("prod") || n.equals("production")) return true;
        }
        return false;
    }

    private static boolean esDestinoLocal(String valor) {
        try {
            URI uri = URI.create(valor);
            String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            return (esquema.equals("http") || esquema.equals("https"))
                && uri.getUserInfo() == null
                && HOSTS_LOCALES.contains(host);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String sinBarraFinal(String s) {
        String r = s;
        while (r.endsWith("/")) r = r.substring(0, r.length() - 1);
        return r;
    }
}
