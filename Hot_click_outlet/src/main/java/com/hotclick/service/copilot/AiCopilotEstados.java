package com.hotclick.service.copilot;

/**
 * Estados de pedido cobrado para SQL nativa del Copilot.
 * Mismos que CrmAdminService.ESTADOS_PAGADOS: una venta pagada no desaparece
 * mientras se prepara, se envía o espera retiro.
 */
final class AiCopilotEstados {

    static final String COBRADOS = "'PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION',"
        + "'ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO'";

    private AiCopilotEstados() {
    }
}
