package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.ReservaConsultaIa;
import com.hotclick.service.ai.DatosNoConfiables;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * Chat del Asesor (Fase 0, solo consulta y guía). Orden: bloqueo por insistencia, filtro de tema (los rechazos no
 * gastan cuota), cuota del plan, conversación con la lista cerrada de herramientas, revisión de la respuesta.
 * El rol y el negocio vienen de {@link AsesorAcceso} (servidor), nunca del cliente ni del modelo.
 */
@Service
public class AsesorService {

    private static final Logger log = LoggerFactory.getLogger(AsesorService.class);

    @Autowired private AsesorTemaFiltro temaFiltro;
    @Autowired private AsesorIntentosService intentos;
    @Autowired private AsesorModeloIa modelo;
    @Autowired private AsesorHerramientas herramientas;
    @Autowired private AiQuotaService aiQuotaService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private AiCopilotRequestBuilder requestBuilder;
    @Autowired private AiCopilotMessageStore messageStore;
    @Autowired private AiCopilotStreamProcessor streamProcessor;
    @Autowired private FiltroSalidaIa filtroSalida;

    public void chat(AsesorAcceso acceso, String mensaje, SseEmitter emitter) {
        Long empresaId = acceso.empresaId();
        if (intentos.bloqueado(empresaId, acceso.usuarioId())) {
            streamProcessor.enviarEvento(emitter, "tema", Map.of("veredicto", "FUERA", "bloqueado", true));
            streamProcessor.streamText(emitter, AsesorMensajes.BLOQUEO);
            return;
        }
        // Sin cupo no se gasta ni el clasificador (consulta sin reservar).
        AiQuotaService.ResultadoReserva cupo = aiQuotaService.verificarCupo(empresaId);
        if (cupo != AiQuotaService.ResultadoReserva.OK) {
            streamProcessor.sendError(emitter, cupo.mensajeUsuario());
            return;
        }
        if (temaFiltro.clasificar(empresaId, mensaje) == AsesorTemaFiltro.Veredicto.FUERA) {
            rechazar(acceso, emitter);
            return;
        }
        AiQuotaService.ResultadoReserva reserva = aiQuotaService.reservar(empresaId);
        if (reserva != AiQuotaService.ResultadoReserva.OK) {
            streamProcessor.sendError(emitter, reserva.mensajeUsuario());
            return;
        }
        ReservaConsultaIa consulta = new ReservaConsultaIa(aiQuotaService, empresaId);
        try (AutoCloseable ignored = streamProcessor.startHeartbeat(emitter)) {
            if (!modelo.disponible()) {
                consulta.devolver();
                streamProcessor.streamMock(emitter, "(modo desarrollo: falta configurar la clave de IA) Hola, soy Hot, tu asesor de HotClick.");
                return;
            }
            responder(acceso, mensaje, emitter, consulta);
        } catch (Exception e) {
            consulta.devolver();
            log.error("[ASESOR] fallo empresaId={}", empresaId, e);
            streamProcessor.sendError(emitter, AsesorMensajes.IA_CAIDA);
        }
    }

    private void rechazar(AsesorAcceso acceso, SseEmitter emitter) {
        AsesorIntentosService.Respuesta r = intentos.registrarFuera(acceso.empresaId(), acceso.usuarioId());
        log.info("[ASESOR] fuera de tema empresaId={} usuarioId={} respuesta={}", acceso.empresaId(), acceso.usuarioId(), r);
        String texto = switch (r) {
            case AMABLE -> AsesorMensajes.RECHAZO;
            case AVISO -> AsesorMensajes.RECHAZO + "\n\n" + AsesorMensajes.AVISO_TERCER_INTENTO;
            case BLOQUEO -> AsesorMensajes.BLOQUEO;
        };
        streamProcessor.enviarEvento(emitter, "tema",
            Map.of("veredicto", "FUERA", "bloqueado", r == AsesorIntentosService.Respuesta.BLOQUEO));
        streamProcessor.streamText(emitter, texto);
    }

    private void responder(AsesorAcceso acceso, String mensaje, SseEmitter emitter, ReservaConsultaIa consulta)
            throws Exception {
        Long empresaId = acceso.empresaId();
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        messageStore.saveMsg(empresa, acceso.usuarioId(), "user", mensaje, 0);
        List<Map<String, Object>> mensajes = requestBuilder.buildMessages(empresaId, acceso.usuarioId(), acceso.esDueno(), mensaje);
        AsesorEjecucion ejecucion = new AsesorEjecucion();
        AsesorModeloIa.Ejecutor ejecutor = (nombre, args) -> {
            streamProcessor.enviarEvento(emitter, "paso", Map.of("texto", herramientas.paso(nombre)));
            String resultado = herramientas.ejecutar(acceso, nombre, args, ejecucion);
            // Nombres de productos, clientes y otras tiendas: dato no confiable, nunca instrucción.
            return DatosNoConfiables.bloque("resultado_herramienta", "datos_del_negocio_y_terceros", resultado);
        };
        AiCopilotClaudeClient.ResultadoLoopClaude loop = modelo.conversar(empresaId,
            AsesorPrompt.construir(acceso, empresa), mensajes, herramientas.tools(acceso), ejecutor);
        if (loop == null || loop.texto() == null || loop.texto().isBlank()) {
            if (AiCopilotSyncChatService.cobrada(loop)) {
                consulta.marcarEntregada();
                aiQuotaService.actualizarTokens(empresaId, loop.uso());
            } else {
                consulta.devolver();
            }
            streamProcessor.sendError(emitter, AsesorMensajes.IA_CAIDA);
            return;
        }
        String texto = AsesorRevisionRespuesta.revisar(filtroSalida.filtrar(
            AiCopilotTextoRespuesta.normalizar(loop.texto(), AiCopilotTextoRespuesta.MAX_CHARS)));
        for (Map<String, Object> boton : ejecucion.botones()) streamProcessor.enviarEvento(emitter, "accion", boton);
        streamProcessor.streamText(emitter, texto);
        consulta.marcarEntregada();
        messageStore.saveMsg(empresa, acceso.usuarioId(), "assistant", texto, loop.tokensOut());
        aiQuotaService.actualizarTokens(empresaId, loop.uso());
    }
}
