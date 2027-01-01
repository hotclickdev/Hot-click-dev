package com.hotclick.service.email;

import java.util.Locale;
import com.hotclick.dto.CupoEmprendedorEstado;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class NegocioEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    /** Asunto de la bienvenida: no dice «lista» si el negocio aún espera aprobación. */
    public String asuntoBienvenidaEmprendedor(String nombreEmpresa, boolean pendienteAprobacion) {
        return (pendienteAprobacion ? "Recibimos tu negocio en HotClick — " : "Tu tienda está lista en HotClick — ")
            + layout.esc(nombreEmpresa);
    }

    public String buildBienvenidaEmprendedor(String nombre, String nombreEmpresa, boolean pendienteAprobacion) {
        String titulo = pendienteAprobacion ? "Recibimos tu negocio" : "Tu tienda está lista";
        String sub = pendienteAprobacion ? "Lo estamos revisando" : "Bienvenido a la comunidad de emprendedores";
        String intro = pendienteAprobacion
            ? "quedó registrado en HotClick y está en revisión. Todavía no se publica: te avisaremos por correo cuando lo aprobemos. Mientras tanto podés entrar a tu panel y ir preparando tu tienda."
            : "quedó registrado en HotClick. Ya podés entrar a tu panel y empezar a configurar tu tienda.";
        return layout.abrirHtml()
            + layout.header(titulo, sub)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Tu negocio <strong style='color:#14171C'>" + layout.esc(nombreEmpresa) + "</strong> " + intro + "</p>"
            + "<div style='background:#EFF4FE;border:1px solid #C2D5F9;border-radius:12px;padding:20px;margin-bottom:24px'>"
            + "<p style='margin:0 0 10px;font-weight:700;color:#14171C'>Próximos pasos:</p>"
            + "<ul style='margin:0;padding-left:20px;color:#4D5560;line-height:1.8;font-size:14px'>"
            + "<li>Agregá tus primeros productos desde el panel</li>"
            + "<li>Configurá el perfil de tu negocio (logo, colores, WhatsApp)</li>"
            + "<li>Invitá a tu equipo de administración</li>"
            + "</ul>"
            + "</div>"
            + layout.cta(layout.urlSitio("/admin"), "Ir a mi panel")
            + layout.footer("¿Tenés dudas para arrancar?");
    }

    public String buildAprobacionNegocio(String nombre, String nombreEmpresa) {
        return layout.abrirHtml()
            + layout.header("¡Tu negocio fue aprobado!", "Tus productos ya son visibles al público")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Tu negocio <strong style='color:#14171C'>" + layout.esc(nombreEmpresa) + "</strong> fue revisado y aprobado. Desde ahora tus productos aparecen en HotClick.</p>"
            + "<div style='background:#E9F7F0;border:1px solid #BFE5D1;border-radius:12px;padding:20px;margin-bottom:24px'>"
            + "<p style='margin:0 0 10px;font-weight:700;color:#178A50'>Tu tienda ya está en línea</p>"
            + "<p style='margin:0;color:#14171C;line-height:1.7;font-size:14px'>Podés activar la visibilidad, agregar más productos y configurar tu perfil desde el panel de administración.</p>"
            + "</div>"
            + layout.cta(layout.urlSitio("/admin"), "Ver mi panel")
            + layout.footer("¿Tenés alguna pregunta?");
    }

    public String buildRechazoNegocio(String nombre, String nombreEmpresa) {
        return buildRechazoNegocio(nombre, nombreEmpresa, null);
    }

    public String buildRechazoNegocio(String nombre, String nombreEmpresa, String motivo) {
        String motivoHtml = (motivo != null && !motivo.isBlank())
            ? "<div style='background:#FEF2F1;border:1px solid #F5C2BE;border-radius:12px;padding:16px;margin:0 0 24px'>"
              + "<p style='margin:0 0 6px;font-weight:700;color:#14171C'>Motivo</p>"
              + "<p style='margin:0;color:#4D5560;font-size:14px;line-height:1.6'>" + layout.esc(motivo) + "</p></div>"
            : "";
        return layout.abrirHtml()
            + layout.header("Actualización sobre tu solicitud", null)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 16px;color:#4D5560;font-size:14px;line-height:1.6'>Revisamos tu solicitud para <strong style='color:#14171C'>" + layout.esc(nombreEmpresa) + "</strong> y en esta ocasión no fue aprobada.</p>"
            + motivoHtml
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Esto no cierra la puerta: corregí lo indicado y volvé a aplicar, o escribinos a <a href='mailto:soporte@hotclick.cr' style='color:#1747A8'>soporte@hotclick.cr</a> o por WhatsApp.</p>"
            + layout.footer("¿Querés que lo revisemos juntos?");
    }

    public String buildInvitacionMiembro(String correo, String nombre, String rolEnEmpresa,
                                         String nombreEmpresa, boolean cuentaNueva, String token) {
        String rolLabel = switch (rolEnEmpresa) {
            // Mismos nombres y alcances que la pantalla «Mi Equipo» (claves equipoRoles.* del frontend).
            case "PROPIETARIO" -> "Dueño: maneja todo el negocio, el plan, el dinero, los datos fiscales y el equipo";
            case "EDITOR" -> "Empleado: vende en la caja, atiende pedidos y maneja productos y stock";
            case "LECTOR" -> "Empleado · solo lectura: mira pedidos, productos y stock sin cambiar nada";
            case "ADMIN"  -> "Empleado · administrador: lo mismo que un Empleado y además cambia la visibilidad de la tienda";
            case "CAJERO" -> "Empleado · solo caja: solo cobra en la caja (POS)";
            default -> rolEnEmpresa;
        };

        // Nada de contraseñas por correo, ni de quien invita: el enlace es de un solo uso, vence a los 7 días y solo
        // sirve para el correo invitado. Hasta aceptar, la persona no forma parte del equipo.
        String pasoBlock = "<p style='color:#4D5560;background:#F8F9FB;border:1px solid #E4E7EC;border-radius:10px;padding:14px;margin:16px 0;font-size:14px;line-height:1.6'>"
            + (cuentaNueva
                ? "Al aceptar vas a crear tu cuenta con el correo <strong style='color:#14171C'>" + layout.esc(correo) + "</strong> y definir tu propia contraseña."
                : "Para aceptar, iniciá sesión con tu cuenta de <strong style='color:#14171C'>" + layout.esc(correo) + "</strong>.")
            + " El enlace es de un solo uso y vence en 7 días. Si no esperabas esta invitación, ignorá este correo.</p>";
        // Token en el fragmento (#t=): no viaja al servidor, a logs ni a analítica; la SPA lo lee y lo limpia.
        String ctaUrl = layout.urlSitio("/equipo/invitacion") + "#t=" + token;

        return layout.abrirHtml()
            + layout.header("Te invitaron a un equipo", "Aceptá la invitación para entrar al panel del negocio")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 20px;color:#4D5560;font-size:14px;line-height:1.6'>Te invitaron a sumarte al negocio <strong style='color:#14171C'>" + layout.esc(nombreEmpresa) + "</strong> en HotClick.</p>"
            + "<div style='background:#EFF4FE;border:1px solid #C2D5F9;border-radius:12px;padding:16px;margin-bottom:4px'>"
            + "<p style='margin:0 0 6px;color:#4D5560;font-size:13px'>Rol propuesto</p>"
            + "<p style='margin:0;color:#1747A8;font-weight:700'>" + layout.esc(rolLabel) + "</p>"
            + "</div>"
            + pasoBlock
            + layout.cta(ctaUrl, "Aceptar invitación")
            + layout.footer("¿Tenés alguna pregunta?");
    }

    /** Aviso al dueño: soporte de HotClick invitó a alguien al equipo. Sin enlaces, tokens ni datos del soporte. */
    public String buildAvisoSoporteInvitoMiembro(String nombreDueno, String nombreEmpresa,
                                                 String nombreInvitado, String correoEnmascarado) {
        return layout.abrirHtml()
            + layout.header("Soporte invitó a alguien a tu equipo", "Queda registrado en tu negocio")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombreDueno) + "</strong>.</p>"
            + "<p style='margin:0 0 20px;color:#4D5560;font-size:14px;line-height:1.6'>El equipo de soporte de HotClick invitó a <strong style='color:#14171C'>"
            + layout.esc(nombreInvitado) + "</strong> (" + layout.esc(correoEnmascarado) + ") a sumarse a tu negocio <strong style='color:#14171C'>"
            + layout.esc(nombreEmpresa) + "</strong> como Empleado de solo lectura.</p>"
            + "<p style='color:#4D5560;background:#F8F9FB;border:1px solid #E4E7EC;border-radius:10px;padding:14px;margin:16px 0;font-size:14px;line-height:1.6'>"
            + "La persona recibe un correo con un enlace para crear su propia contraseña. Hasta que acepte, no entra a tu negocio. "
            + "Si no esperabas esto, podés cancelar la invitación en la sección Equipo de tu panel o escribirnos.</p>"
            + layout.footer("¿Tenés alguna pregunta?");
    }

    public String buildAltaEmprendedorAdmin(String nombreEmpresa, String correo,
                                           boolean cupoGratis, CupoEmprendedorEstado estado) {
        String estadoCupo = cupoGratis
            ? "Entró con " + estado.textoGratis() + "."
            : "Sin cupo de " + estado.textoGratis() + ". Requiere membresía PYME o Negocio Plus.";
        if (cupoGratis && estado.usados() >= estado.limite()) {
            estadoCupo = "Se ocupó el último cupo de " + estado.textoGratis() + ". A partir de ahora la membresía tiene costo.";
        }
        return layout.abrirHtml()
            + layout.header("Nueva alta de emprendimiento", estadoCupo)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 12px;color:#14171C;font-size:16px'><strong>"
            + layout.esc(nombreEmpresa) + "</strong></p>"
            + "<p style='margin:0 0 8px;color:#4D5560;font-size:14px'>Correo: "
            + layout.esc(correo) + "</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px'>Cupos: "
            + estado.usados() + " / " + estado.limite()
            + " (quedan " + estado.cuposGratisDisponibles() + ")</p>"
            + layout.footer("Alerta automática de HotClick");
    }

    /** Alta pendiente: el puesto y el trial arrancan al aprobar (con correo verificado y un puesto por persona). */
    public String buildAltaEmprendedorPendienteAdmin(String nombreEmpresa, String correo, CupoEmprendedorEstado estado) {
        return layout.abrirHtml()
            + layout.header("Nueva alta de emprendimiento",
                "Pendiente de aprobación: el puesto de " + estado.textoGratis() + " se asigna al aprobar.")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 12px;color:#14171C;font-size:16px'><strong>"
            + layout.esc(nombreEmpresa) + "</strong></p>"
            + "<p style='margin:0 0 8px;color:#4D5560;font-size:14px'>Correo: "
            + layout.esc(correo) + "</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px'>Cupos ocupados: "
            + estado.usados() + " / " + estado.limite()
            + " (quedan " + estado.cuposGratisDisponibles() + ")</p>"
            + layout.footer("Alerta automática de HotClick");
    }

    public String buildModeracionAprobada(String nombre, String tipoLabel, String nombreItem) {
        return layout.abrirHtml()
            + layout.header(layout.esc(tipoLabel) + " aprobado", "Ya está activo en HotClick")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Revisamos <strong style='color:#14171C'>"
            + layout.esc(nombreItem) + "</strong> y quedó aprobado.</p>"
            + layout.cta(layout.urlSitio("/admin"), "Ver mi panel")
            + layout.footer("¿Tenés alguna pregunta?");
    }

    public String buildModeracionRechazada(String nombre, String tipoLabel, String nombreItem, String motivo) {
        String motivoHtml = (motivo != null && !motivo.isBlank())
            ? "<div style='background:#FEF2F1;border:1px solid #F5C2BE;border-radius:12px;padding:16px;margin-bottom:24px'>"
              + "<p style='margin:0 0 6px;font-weight:700;color:#14171C'>Motivo</p>"
              + "<p style='margin:0;color:#4D5560;font-size:14px;line-height:1.6'>" + layout.esc(motivo) + "</p></div>"
            : "";
        return layout.abrirHtml()
            + layout.header("Actualización sobre " + layout.esc(tipoLabel.toLowerCase(Locale.ROOT)), null)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 16px;color:#4D5560;font-size:14px;line-height:1.6'>Revisamos <strong style='color:#14171C'>"
            + layout.esc(nombreItem) + "</strong> y por ahora no quedó aprobado.</p>"
            + motivoHtml
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Podés corregirlo y volver a enviarlo, o escribirnos si tenés dudas.</p>"
            + layout.cta(layout.urlSitio("/admin"), "Ir al panel")
            + layout.footer("¿Querés que lo revisemos juntos?");
    }

    public String buildResenaResultado(String nombre, boolean aprobada, String productoNombre) {
        if (aprobada) {
            return layout.abrirHtml()
                + layout.header("Tu reseña ya está publicada", null)
                + layout.abrirCuerpo()
                + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
                + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Publicamos tu reseña"
                + (productoNombre != null ? " de <strong style='color:#14171C'>" + layout.esc(productoNombre) + "</strong>" : "")
                + ". Gracias por ayudar a otros compradores.</p>"
                + layout.cta(layout.urlSitio("/categorias"), "Seguir comprando")
                + layout.footer("¿Tenés alguna pregunta?");
        }
        return layout.abrirHtml()
            + layout.header("Actualización sobre tu reseña", null)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 24px;color:#4D5560;font-size:14px;line-height:1.6'>Revisamos tu reseña"
            + (productoNombre != null ? " de <strong style='color:#14171C'>" + layout.esc(productoNombre) + "</strong>" : "")
            + " y en esta ocasión no la publicamos. Si creés que fue un error, escribinos.</p>"
            + layout.footer("¿Querés que lo revisemos juntos?");
    }

    public String buildProductoModerado(String nombre, String productoNombre, boolean pausado, String notas) {
        String notasHtml = (notas != null && !notas.isBlank())
            ? "<div style='background:#F8F9FB;border:1px solid #E4E7EC;border-radius:12px;padding:16px;margin:0 0 24px'>"
              + "<p style='margin:0 0 6px;font-weight:700;color:#14171C'>Comentario</p>"
              + "<p style='margin:0;color:#4D5560;font-size:14px;line-height:1.6'>" + layout.esc(notas) + "</p></div>"
            : "";
        String cuerpo = pausado
            ? "Pausamos <strong style='color:#14171C'>" + layout.esc(productoNombre)
              + "</strong> del catálogo. Pausado no es rechazo de tu negocio: podés corregirlo y publicarlo de nuevo."
            : "Revisamos <strong style='color:#14171C'>" + layout.esc(productoNombre)
              + "</strong>. Revisá el comentario y ajustá si hace falta.";
        return layout.abrirHtml()
            + layout.header(pausado ? "Producto pausado" : "Aviso sobre tu producto", null)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 16px;color:#4D5560;font-size:14px;line-height:1.6'>" + cuerpo + "</p>"
            + notasHtml
            + layout.cta(layout.urlSitio("/admin"), "Ir al panel")
            + layout.footer("¿Querés que lo revisemos juntos?");
    }

    public String buildCambioCobroPendiente(String nombre, String tipoCuenta, String mascaraNueva) {
        return layout.abrirHtml()
            + layout.header("Cambio de cuenta de cobro", "Quedó en revisión")
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + "<p style='margin:0 0 16px;color:#4D5560;font-size:14px;line-height:1.6'>"
            + "Pediste cambiar tu " + layout.esc(tipoCuenta) + " a <strong style='color:#14171C'>"
            + layout.esc(mascaraNueva) + "</strong>. La cuenta vigente no cambia hasta que HotClick lo apruebe.</p>"
            + layout.cta(layout.urlSitio("/admin"), "Ver métodos de cobro")
            + layout.footer("Si no fuiste vos, escribinos ya.");
    }

    /**
     * Recordatorio de la factura de la quincena que el negocio le debe a HotClick. Sin multas: explica por qué importa
     * (sin ese comprobante HotClick no puede respaldar el IVA) y lleva al panel, donde está el aviso para subir el XML.
     */
    public String buildRecordatorioFacturaHotclick(String nombre, String periodo, String fechaLimite, Integer montoCrc,
                                                   int numero, int tope) {
        return layout.abrirHtml()
            + layout.header("Tu factura a HotClick está pendiente", "Recordatorio " + numero + " de " + tope)
            + layout.abrirCuerpo()
            + "<p style='margin:0 0 6px;color:#14171C;font-size:16px'>Hola, <strong>" + layout.esc(nombre) + "</strong>.</p>"
            + layout.parrafo("Todavía no recibimos la factura electrónica de tus ventas de la quincena del "
                + layout.esc(periodo) + ". El plazo era el " + layout.esc(fechaLimite) + ".")
            + layout.tablaMontos(layout.filaMonto("Monto a facturar", layout.monto(montoCrc), true))
            + layout.parrafo("Sin esa factura HotClick no puede respaldar ante Hacienda el IVA de esas ventas. "
                + "Emitila en tu sistema de facturación y subí el XML en Mi dinero, pestaña Factura a HotClick.")
            + layout.cta(layout.urlSitio("/admin"), "Ir al panel")
            + layout.footer("¿Tenés dudas con la factura?");
    }
}
