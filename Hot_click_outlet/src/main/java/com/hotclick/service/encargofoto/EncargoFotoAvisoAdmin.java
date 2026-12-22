package com.hotclick.service.encargofoto;

import com.hotclick.security.RateLimiter;
import com.hotclick.service.TelegramService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Le avisa al administrador, por correo y Telegram, que entró una solicitud desde /buscar/foto. Nace apagado
 * ({@code hotclick.foto.encargos.avisar-admin.enabled}) y necesita los encargos encendidos. Va solo el número: quién la pidió, el texto y la foto se
 * ven en la bandeja. Corre aparte y nunca lanza: un aviso que falla no puede frenar la solicitud del comprador.
 */
@Component
public class EncargoFotoAvisoAdmin {

    private static final Logger log = LoggerFactory.getLogger(EncargoFotoAvisoAdmin.class);

    /** El formulario es público: pasado este número de avisos en el día, lo nuevo se ve solo en la bandeja. */
    static final int TOPE_DIARIO = 100;
    private static final int UN_DIA = 86_400;

    private final boolean habilitado;
    private final String destino;
    private final EncargoFotoCorreo correo;
    private final TelegramService telegram;
    private final RateLimiter limiter;

    public EncargoFotoAvisoAdmin(@Value("${hotclick.foto.encargos.avisar-admin.enabled:false}") boolean habilitado,
                                 @Value("${hotclick.foto.encargos.avisar-admin.correo:}") String destino,
                                 EncargoFotoConfig config, EncargoFotoCorreo correo, TelegramService telegram,
                                 RateLimiter limiter) {
        // La bandeja solo existe con los encargos encendidos: sin ella el aviso mandaría a una pantalla vacía.
        this.habilitado = habilitado && config.habilitado();
        this.destino = destino;
        this.correo = correo;
        this.telegram = telegram;
        this.limiter = limiter;
    }

    @Async
    public void nuevo(Long encargoId) {
        if (!habilitado || encargoId == null) return;
        try {
            if (!limiter.tryAcquireEstricto("encargo-foto:aviso-admin", TOPE_DIARIO, UN_DIA)) return;
            telegram.enviar("📷 Entró el encargo por foto #" + encargoId + ". Está en el panel, en Operación, Encargos.");
            correo.avisarAdmin(destino, encargoId);
        } catch (RuntimeException e) {
            log.warn("[encargo-foto] No salió el aviso al administrador del encargo {}: {}", encargoId, e.getClass().getSimpleName());
        }
    }
}
