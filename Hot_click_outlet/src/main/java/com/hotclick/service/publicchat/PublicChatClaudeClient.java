package com.hotclick.service.publicchat;

import com.hotclick.service.catalogo.MarketplaceCatalogo;
import com.hotclick.service.contacto.ContactoPublicoPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PublicChatClaudeClient {

    private static final Logger log = LoggerFactory.getLogger(PublicChatClaudeClient.class);

    @Value("${anthropic.api-key:}")
    private String apiKey;

    /** Base pública de la web, para el enlace directo de pago. */
    @Value("${app.url:https://hotclick.lat}")
    private String appUrl = "https://hotclick.lat";

    /** WhatsApp de soporte (fallback de plataforma). Sin default: vacío ⇒ el chat no da número. */
    @Value("${hotclick.soporte.telefono:}")
    private String telefonoSoporte = "";

    private final JdbcTemplate jdbc;
    private final PublicChatPromptBuilder promptBuilder;
    private final PublicChatClaudeStreamer streamer;
    private final PublicChatMockResponses mockResponses;

    public PublicChatClaudeClient(JdbcTemplate jdbc,
                                  PublicChatPromptBuilder promptBuilder,
                                  PublicChatClaudeStreamer streamer,
                                  PublicChatMockResponses mockResponses) {
        this.jdbc = jdbc;
        this.promptBuilder = promptBuilder;
        this.streamer = streamer;
        this.mockResponses = mockResponses;
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String getEmpresaWhatsapp(Long empresaId) {
        return getEmpresaChatInfo(empresaId).whatsapp();
    }

    public EmpresaChatInfo getEmpresaChatInfo(Long empresaId) {
        try {
            Map<String, Object> row = jdbc.queryForMap(
                "SELECT COALESCE(e.numero_whatsapp, e.telefono_empresa) AS wa, "
                    + "COALESCE(NULLIF(TRIM(e.nombre_comercial), ''), 'la tienda') AS nombre, "
                    + "COALESCE(p.nombre, e.plan_saas) AS plan, e.slug AS slug "
                    + "FROM hot_click_empresa_tb e LEFT JOIN hot_click_plan_tb p ON p.id_plan = e.fk_id_plan "
                    + "WHERE e.id_empresa = ?", empresaId);
            return new EmpresaChatInfo(
                whatsappVisible(row.get("wa"), row.get("plan"), hotclickWa()),
                String.valueOf(row.get("nombre")),
                slugSeguro(row.get("slug")));
        } catch (Exception e) {
            log.debug("[Chat] Empresa info fallback: {}", e.getMessage());
            return new EmpresaChatInfo(hotclickWa(), "la tienda", null);
        }
    }

    /** En el marketplace el asistente es de HotClick: nombre y WhatsApp de soporte de la plataforma. */
    public EmpresaChatInfo chatInfo(Long empresaId, boolean marketplace) {
        if (marketplace) return new EmpresaChatInfo(hotclickWa(), "HotClick", MarketplaceCatalogo.SLUG);
        return getEmpresaChatInfo(empresaId);
    }

    public String businessInfoText(Long empresaId, boolean marketplace, boolean isEnglish) {
        EmpresaChatInfo info = chatInfo(empresaId, marketplace);
        return promptBuilder.businessInfoText(info.whatsapp(), info.nombre(), marketplace, isEnglish);
    }

    public String whatsappContactText(Long empresaId, boolean isEnglish) {
        return whatsappContactText(empresaId, false, isEnglish);
    }

    public String whatsappContactText(Long empresaId, boolean marketplace, boolean isEnglish) {
        return promptBuilder.whatsappContactText(chatInfo(empresaId, marketplace).whatsapp(), isEnglish);
    }

    public void streamClaudeResponse(SseEmitter emitter, String userMessage,
                                     List<Map<String, Object>> productos,
                                     List<Map<String, Object>> history,
                                     Long empresaId, boolean marketplace, String context,
                                     boolean isEnglish, boolean isGift,
                                     Long maxBudget, Set<String> negations,
                                     boolean afterHours, List<String> smartOpts, boolean mostrarFichas) {
        EmpresaChatInfo info = chatInfo(empresaId, marketplace);
        streamer.streamClaudeResponse(log, emitter, empresaId, userMessage, productos, history,
            info.nombre(), contacto(info, marketplace), marketplace, context,
            isEnglish, isGift, maxBudget, negations, afterHours, smartOpts, mostrarFichas);
    }

    public void streamAdvisorResponse(SseEmitter emitter, String userMessage,
                                      Map<String, Object> ficha,
                                      List<Map<String, Object>> history,
                                      Long empresaId, boolean marketplace,
                                      boolean isEnglish, boolean afterHours,
                                      List<String> smartOpts) {
        EmpresaChatInfo info = chatInfo(empresaId, marketplace);
        streamer.streamAdvisor(log, emitter, empresaId, userMessage, ficha, history,
            info.nombre(), contacto(info, marketplace), marketplace, isEnglish, afterHours, smartOpts);
    }

    public String generarRespuestaMock(List<Map<String, Object>> productos,
                                       List<Map<String, Object>> history,
                                       boolean isEnglish) {
        return mockResponses.generarRespuestaMock(productos, history, isEnglish);
    }

    public List<String> generateOpts(String context, List<Map<String, Object>> productos,
                                     String userMessage, boolean isEnglish, boolean afterHours) {
        return mockResponses.generateOpts(context, productos, userMessage, isEnglish, afterHours);
    }

    public List<String> generateAdvisorOpts(boolean isEnglish) {
        return mockResponses.generateAdvisorOpts(isEnglish);
    }

    public String generarRespuestaMock(List<Map<String, Object>> productos,
                                       List<Map<String, Object>> history,
                                       String mensaje, boolean isEnglish) {
        return mockResponses.generarRespuestaMock(productos, history, mensaje, isEnglish);
    }

    public String generarRespuestaAsesor(Map<String, Object> ficha, String mensaje, boolean isEnglish) {
        return mockResponses.generarRespuestaAsesor(ficha, mensaje, isEnglish);
    }

    /**
     * El chat público solo da el WhatsApp o teléfono del vendedor si el plan es PYME o NEGOCIO_PLUS.
     * En EMPRENDEDOR (o sin plan) responde con el de HotClick: la venta tiene que quedar en la plataforma.
     */
    static String whatsappVisible(Object wa, Object plan, String hotclickWa) {
        // Auditor 8: el número del tenant entra al prompt; solo dígitos (sin texto inyectable).
        String numero = wa != null ? com.hotclick.utils.SoporteTelefono.digitos(String.valueOf(wa)) : "";
        if (numero.isEmpty() || !ContactoPublicoPolicy.permiteContacto(plan != null ? String.valueOf(plan) : null)) {
            return hotclickWa == null ? "" : hotclickWa;
        }
        return numero;
    }

    private String hotclickWa() {
        return ContactoPublicoPolicy.whatsappHotclick(telefonoSoporte);
    }

    /** WhatsApp de atención (formato wa.me) y enlace directo de pago para el prompt y el filtro. */
    PublicChatPromptBuilder.Contacto contacto(EmpresaChatInfo info, boolean marketplace) {
        String wa = com.hotclick.utils.SoporteTelefono.digitosWa(info.whatsapp());
        return new PublicChatPromptBuilder.Contacto(wa.isEmpty() ? null : wa, enlacePago(appUrl, marketplace, info.slug()));
    }

    /**
     * Enlace directo al checkout: el del marketplace o el de la tienda propia. Sin slug válido en una
     * tienda propia ⇒ null (la nota sale sin enlace, nunca con uno equivocado).
     */
    static String enlacePago(String appUrl, boolean marketplace, String slug) {
        String base = appUrl == null ? "" : appUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (base.isEmpty()) return null;
        if (marketplace) return base + "/checkout";
        return slug == null ? null : base + "/tienda/" + slug + "/checkout";
    }

    /** Slug para armar una URL: solo minúsculas, dígitos y guiones. */
    static String slugSeguro(Object slug) {
        if (slug == null) return null;
        String s = String.valueOf(slug).trim();
        if (s.isEmpty() || s.length() > 100 || s.startsWith("-") || s.endsWith("-") || s.contains("--")) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) return null;
        }
        return s;
    }

    /** Datos mínimos de tienda para el prompt público. */
    public record EmpresaChatInfo(String whatsapp, String nombre, String slug) {}
}
