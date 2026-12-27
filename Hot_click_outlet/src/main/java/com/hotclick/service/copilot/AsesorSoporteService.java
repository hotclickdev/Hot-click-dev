package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.TicketSoporteService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Escalar a soporte desde el Asesor. Usa el ticket de soporte que ya existe ({@link TicketSoporteService#crear}):
 * el negocio y el usuario salen de la sesión. Solo viaja lo que la persona aprobó (el cliente manda el texto final);
 * el servidor lo vuelve a enmascarar, le pone la etiqueta [ASESOR] y el contexto fijo, y aplica el tope de 3 casos
 * por día por negocio y 1 por minuto por usuario (fail-closed).
 */
@Service
public class AsesorSoporteService {

    private static final Logger log = LoggerFactory.getLogger(AsesorSoporteService.class);

    static final String ETIQUETA = "[ASESOR] ";
    static final int TOPE_DIA = 3;
    private static final int DIA_SEG = 24 * 3600;
    private static final Pattern PANTALLA = Pattern.compile("[A-Za-z0-9/_ >-]{0,80}");
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9.-]{0,30}");

    public record Vista(String titulo, String resumen, String contexto, int ocultos, List<AsesorEnmascarado.Parte> partes) {}

    /** @param http 200 si se creó; 429 si pasó un tope; 400 si el texto es inválido */
    public record Envio(int http, String mensaje, Map<String, Object> ticket) {}

    @Autowired private TicketSoporteService ticketService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private RateLimiter rateLimiter;

    public Vista vistaPrevia(AsesorAcceso acceso, String titulo, String resumen, String pantalla, String version) {
        AsesorEnmascarado.Resultado t = AsesorEnmascarado.enmascarar(titulo == null ? "" : titulo.trim());
        AsesorEnmascarado.Resultado r = AsesorEnmascarado.enmascarar(resumen == null ? "" : resumen.trim());
        return new Vista(t.texto(), r.texto(), contexto(acceso, pantalla, version), t.ocultos() + r.ocultos(), r.partes());
    }

    public Envio enviar(AsesorAcceso acceso, String titulo, String resumen, String pantalla, String version) {
        Vista v = vistaPrevia(acceso, titulo, resumen, pantalla, version);
        if (v.titulo().isBlank() || v.resumen().isBlank()) {
            return new Envio(400, "Escribí un título y el resumen de tu consulta.", null);
        }
        String claveMin = "asesor:soporte:min:u" + acceso.usuarioId();
        String claveDia = "asesor:soporte:dia:e" + acceso.empresaId();
        Map<String, Object> ticket;
        try {
            // El tope del día solo se mira aquí y se cuenta DESPUÉS de crear: un fallo no gasta casos del negocio.
            if (rateLimiter.alcanzoLimiteEstricto(claveDia, TOPE_DIA, DIA_SEG)) {
                return new Envio(429, AsesorMensajes.TOPE_SOPORTE, null);
            }
            if (!rateLimiter.tryAcquireEstricto(claveMin, 1, 60)) {
                return new Envio(429, AsesorMensajes.MINUTO_SOPORTE, null);
            }
        } catch (RuntimeException e) {
            return new Envio(503, "No pudimos enviar tu consulta. Tu texto sigue aquí; intentá de nuevo.", null);
        }
        try {
            ticket = ticketService.crear(ETIQUETA + v.titulo(), v.contexto() + "\n\n" + v.resumen(), null);
        } catch (RuntimeException e) {
            rateLimiter.liberar(claveMin); // no se creó nada: el usuario puede reintentar ya
            throw e;
        }
        try {
            rateLimiter.registrarEstricto(claveDia, DIA_SEG);
        } catch (RuntimeException e) {
            log.warn("[ASESOR] no se pudo contar el caso del día empresaId={}", acceso.empresaId());
        }
        log.info("[ASESOR] caso a soporte empresaId={} usuarioId={} ticketId={} ocultos={}",
            acceso.empresaId(), acceso.usuarioId(), ticket.get("id"), v.ocultos());
        return new Envio(200, "Listo. Tu caso es el #" + ticket.get("id") + ". Te respondemos por correo.",
            Map.of("id", ticket.get("id"), "estado", String.valueOf(ticket.get("estado"))));
    }

    private String contexto(AsesorAcceso acceso, String pantalla, String version) {
        Empresa e = empresaRepository.findById(acceso.empresaId()).orElse(null);
        String negocio = e == null ? "?" : (e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa());
        String plan = e == null ? "?" : (e.getPlan() != null ? e.getPlan().getNombre() : e.getPlanSaas());
        return "Origen: Asesor · Negocio: " + limpio(negocio) + " · Rol: " + acceso.rol() + " · Plan: " + limpio(plan)
            + " · Pantalla: " + (pantalla != null && PANTALLA.matcher(pantalla).matches() ? pantalla : "-")
            + " · Versión: " + (version != null && VERSION.matcher(version).matches() ? version : "-");
    }

    private static String limpio(String s) {
        return s == null ? "?" : s.replaceAll("[\\p{Cntrl}]", " ").trim();
    }
}
