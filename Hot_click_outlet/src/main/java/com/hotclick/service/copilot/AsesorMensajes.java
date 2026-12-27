package com.hotclick.service.copilot;

/** Textos fijos del Asesor (voseo costarricense). Los rechazos son siempre estos, nunca redactados por el modelo. */
public final class AsesorMensajes {

    public static final String RECHAZO =
        "De eso no te puedo ayudar, yo solo trabajo con HotClick y tu negocio. Puedo revisar tus ventas, "
            + "avisarte qué se agota, ayudarte con un pedido o explicarte cómo usar la app. ¿Qué querés hacer?";
    public static final String AVISO_TERCER_INTENTO = "Este asistente es solo para HotClick.";
    public static final String BLOQUEO = "Hot descansa 15 minutos. Podés seguir usando el resto de la app.";
    public static final String IA_CAIDA = "Hot no puede responder ahora. Tu consulta no se gastó.";
    public static final String SIN_PERMISO = "Con tu rol no podés hacer esto. Pedile al dueño.";
    public static final String RAFAGA = "Esperá un momento antes de preguntar de nuevo.";
    public static final String TOPE_SOPORTE = "Ya enviaste 3 consultas hoy. Soporte las está revisando; podés escribir por WhatsApp si es urgente.";
    public static final String MINUTO_SOPORTE = "Esperá un minuto antes de enviar otra consulta a soporte.";

    private AsesorMensajes() {}
}
