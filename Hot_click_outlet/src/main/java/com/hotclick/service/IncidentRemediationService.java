package com.hotclick.service;

import com.hotclick.service.incident.IncidentClaudeClient;
import com.hotclick.service.incident.IncidentPathResolver;
import com.hotclick.service.incident.IncidentPropuestaStore;
import com.hotclick.service.incident.IncidentRemediationParser;
import com.hotclick.service.incident.IncidentRemediationParser.RespuestaRemedicion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Bot de incidentes (hallazgo 1, auditoría 2026-12-01).
 *
 * <p>Un evento de Sentry es externo y falsificable (el DSN del navegador es público), así que este
 * servicio NUNCA crea ramas, commits ni PRs. Como máximo, con
 * {@code incident.remediation.propuesta.enabled=true} (apagado por defecto), pide a Claude un análisis,
 * lo guarda como borrador interno en {@link IncidentPropuestaStore} y avisa al admin por Telegram con un
 * texto fijo (sin texto del modelo ni del evento) para que lo revise y cree el PR a mano.
 */
@Service
public class IncidentRemediationService {

    private static final Logger log = LoggerFactory.getLogger(IncidentRemediationService.class);

    private final GitHubService gitHubService;
    private final TelegramService telegramService;
    private final IncidentPathResolver incidentPathResolver;
    private final IncidentClaudeClient incidentClaudeClient;
    private final IncidentRemediationParser incidentRemediationParser;
    private final IncidentPropuestaStore propuestaStore;
    private final boolean propuestaHabilitada;

    public IncidentRemediationService(GitHubService gitHubService,
                                      TelegramService telegramService,
                                      IncidentPathResolver incidentPathResolver,
                                      IncidentClaudeClient incidentClaudeClient,
                                      IncidentRemediationParser incidentRemediationParser,
                                      IncidentPropuestaStore propuestaStore,
                                      @Value("${incident.remediation.propuesta.enabled:false}") boolean propuestaHabilitada) {
        this.gitHubService = gitHubService;
        this.telegramService = telegramService;
        this.incidentPathResolver = incidentPathResolver;
        this.incidentClaudeClient = incidentClaudeClient;
        this.incidentRemediationParser = incidentRemediationParser;
        this.propuestaStore = propuestaStore;
        this.propuestaHabilitada = propuestaHabilitada;
    }

    @Async
    public void remediar(String titulo, String nivel, String culprit, String sentryUrl, String stackTrace) {
        if (!propuestaHabilitada) {
            log.info("IncidentRemediation: propuestas apagadas (incident.remediation.propuesta.enabled=false)");
            return;
        }
        if (!incidentClaudeClient.hasApiKey()) {
            log.warn("IncidentRemediation: ANTHROPIC_API_KEY no configurado, se omite");
            return;
        }

        try {
            String filePath = incidentPathResolver.resolverRutaArchivo(culprit);
            if (filePath == null) {
                log.warn("IncidentRemediation: no se pudo resolver el archivo afectado");
                return;
            }
            // Solo lectura en GitHub: nunca se escribe en el repo.
            String contenidoOriginal = gitHubService.obtenerArchivo(filePath);
            if (contenidoOriginal == null) {
                log.warn("IncidentRemediation: archivo no encontrado en GitHub");
                return;
            }

            String respuestaClaudeJson = incidentClaudeClient.llamarClaude(
                    titulo, nivel, culprit, stackTrace, filePath, contenidoOriginal);
            if (respuestaClaudeJson == null) {
                log.error("IncidentRemediation: Claude no respondió");
                return;
            }
            RespuestaRemedicion resp = incidentRemediationParser.parsearRespuesta(respuestaClaudeJson);

            IncidentPropuestaStore.Propuesta propuesta = propuestaStore.guardar(
                    titulo, filePath, resp.analisis, resp.causaRaiz, resp.descripcionFix,
                    resp.codigoCorregido, sentryUrl);

            // Texto fijo: sin título, análisis ni código (todo eso es no confiable).
            telegramService.enviar(String.format(
                    "*Propuesta de arreglo para revisar* (id %d)%n%n"
                    + "Se generó un borrador interno a partir de un error de Sentry. "
                    + "No se creó ninguna rama ni PR. Revisalo en "
                    + "/api/admin/observabilidad/incidentes/propuestas y, si sirve, creá el PR a mano.",
                    propuesta.id()));
        } catch (Exception e) {
            log.error("IncidentRemediation: error inesperado ({})", e.getClass().getSimpleName());
        }
    }
}
