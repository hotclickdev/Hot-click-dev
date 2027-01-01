package com.hotclick.service.copilot;

import com.hotclick.security.RateLimiter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Capa 6: contador de intentos fuera de tema, sobre el {@link RateLimiter} (sin tabla nueva). 1.º y 2.º: mensaje
 * amable; 3.º: aviso; 5.º en una hora: bloqueo de 15 minutos. Los rechazos no gastan cuota pero cuentan para un
 * tope diario de seguridad por negocio.
 */
@Component
public class AsesorIntentosService {

    public enum Respuesta { AMABLE, AVISO, BLOQUEO }

    static final int VENTANA_SEG = 3600;
    static final int BLOQUEO_SEG = 15 * 60;
    static final int INTENTOS_AVISO = 3;
    static final int INTENTOS_BLOQUEO = 5;
    static final int TOPE_DIARIO_NEGOCIO = 60;
    static final int DIA_SEG = 24 * 3600;

    @Autowired private RateLimiter rateLimiter;

    private static String claveFuera(Long e, Long u) { return "asesor:fuera:e" + e + ":u" + u; }
    private static String claveBloqueo(Long e, Long u) { return "asesor:bloqueo:e" + e + ":u" + u; }

    public boolean bloqueado(Long empresaId, Long usuarioId) {
        return rateLimiter.alcanzoLimite(claveBloqueo(empresaId, usuarioId), 1, BLOQUEO_SEG);
    }

    /** Cuenta un rechazo y dice cómo responder. */
    public Respuesta registrarFuera(Long empresaId, Long usuarioId) {
        int n = Math.max(1, rateLimiter.registrar(claveFuera(empresaId, usuarioId), VENTANA_SEG));
        int dia = rateLimiter.registrar("asesor:fuera:dia:e" + empresaId, DIA_SEG);
        if (n >= INTENTOS_BLOQUEO || dia > TOPE_DIARIO_NEGOCIO) {
            rateLimiter.registrar(claveBloqueo(empresaId, usuarioId), BLOQUEO_SEG);
            return Respuesta.BLOQUEO;
        }
        return n == INTENTOS_AVISO ? Respuesta.AVISO : Respuesta.AMABLE;
    }
}
