package com.hotclick.service.ai;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.ReservaConsultaIa;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Cupo de las herramientas de IA de catálogo (extracción de fichas y precios, e importación).
 *
 * <p>Usa lo mismo que el resto de la IA: el cupo mensual del plan ({@link AiQuotaService#reservar}) y un tope
 * diario por negocio contado con {@link RateLimiter#tryAcquireEstricto} (si el contador falla, se niega).
 * Se reserva ANTES de llamar al proveedor; los tokens se registran después con {@link ClaudeUsoRegistrador}.
 *
 * <p>Los topes se cambian con {@code HOTCLICK_IA_EXTRACCION_TOPE_DIARIO} y
 * {@code HOTCLICK_IA_IMPORTACION_TOPE_DIARIO} (20 por defecto; 0 = sin tope diario).
 */
@Component
public class CupoIaHerramientas {

    public enum Herramienta { EXTRACCION, IMPORTACION }

    private static final int VENTANA_DIA_SEG = 24 * 60 * 60;

    private final AiQuotaService aiQuotaService;
    private final RateLimiter rateLimiter;
    private final int topeDiarioExtraccion;
    private final int topeDiarioImportacion;

    public CupoIaHerramientas(AiQuotaService aiQuotaService, RateLimiter rateLimiter,
                              @Value("${hotclick.ia.extraccion.tope-diario:20}") int topeDiarioExtraccion,
                              @Value("${hotclick.ia.importacion.tope-diario:20}") int topeDiarioImportacion) {
        this.aiQuotaService = aiQuotaService;
        this.rateLimiter = rateLimiter;
        this.topeDiarioExtraccion = topeDiarioExtraccion;
        this.topeDiarioImportacion = topeDiarioImportacion;
    }

    /**
     * Gasta una consulta. {@code empresaId} null = administrador de plataforma sin negocio: no tiene cupo
     * mensual, pero sí el tope diario. Un tope diario de 0 o menos lo desactiva.
     *
     * @throws PlanLimitException si no queda cupo (no se debe llamar a la IA)
     */
    public void reservar(Long empresaId, Herramienta herramienta) {
        int tope = herramienta == Herramienta.EXTRACCION ? topeDiarioExtraccion : topeDiarioImportacion;
        // tenant-global-ok: solo nombra el contador del tope diario; null llega únicamente del ADMIN de plataforma
        // (CompanyScope.requireEmpresaIdOrAdmin) y no se lee ni se muestra nada de ningún negocio
        String llave = "empresa:" + (empresaId == null ? "plataforma" : empresaId)
            + ":ia:" + herramienta.name().toLowerCase(Locale.ROOT) + ":diario";
        if (tope > 0 && !rateLimiter.tryAcquireEstricto(llave, tope, VENTANA_DIA_SEG)) {
            throw sinCupo(AiQuotaService.ResultadoReserva.TOPE_DIARIO);
        }
        if (empresaId == null) return;
        AiQuotaService.ResultadoReserva reserva = aiQuotaService.reservar(empresaId);
        if (reserva != AiQuotaService.ResultadoReserva.OK) throw sinCupo(reserva);
    }

    /**
     * El proveedor no respondió: devuelve la consulta del cupo mensual. El tope diario no se devuelve.
     * Llamar a lo sumo una vez por cada {@link #reservar}.
     */
    public void devolver(Long empresaId) {
        if (empresaId != null) new ReservaConsultaIa(aiQuotaService, empresaId).devolver();
    }

    private static PlanLimitException sinCupo(AiQuotaService.ResultadoReserva motivo) {
        return new PlanLimitException(motivo.mensajeUsuario(), "ai",
            "Ve a Configuración → Suscripción para ampliar tu cuota de IA.");
    }
}
