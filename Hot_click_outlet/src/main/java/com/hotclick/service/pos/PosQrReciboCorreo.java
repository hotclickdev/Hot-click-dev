package com.hotclick.service.pos;

import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.service.email.NotificacionCorreoLogService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Recibo por correo del cobro por QR de caja. El comprador escribe su correo después de pagar; se usa para ese envío y
 * no se guarda ni se escribe en el log. Sale una sola vez por cobro ({@link NotificacionCorreoLogService}).
 *
 * <p>Interruptor {@code hotclick.correos.recibo-caja-qr.enabled}, apagado por defecto. Sin {@code @Transactional}: la
 * llamada al proveedor de correo va fuera de cualquier transacción.
 */
@Service
public class PosQrReciboCorreo {

    public enum Resultado { ENVIADO, YA_ENVIADO, VENCIDO, FALLO }

    /** El enlace del QR no caduca: pasado este plazo ya no sirve para mandar correos. */
    static final int HORAS_PARA_PEDIRLO = 24;

    private static final Logger log = LoggerFactory.getLogger(PosQrReciboCorreo.class);

    static final String TIPO = "RECIBO_CAJA_QR";
    static final String REFERENCIA = "POS_QR_SESION";
    private static final int MAX_CORREO = 150;
    private static final int MAX_NOMBRE = 120;
    private static final Pattern CORREO =
        Pattern.compile("[^@\\s<>\"',;]{1,64}@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63}){1,4}");

    private final PosQrSessionService sesiones;
    private final PosQrSesionRepository repo;
    private final ResendEmailService correo;
    private final EmailLayoutHelper layout;
    private final NotificacionCorreoLogService correoLog;
    private final boolean habilitado;

    public PosQrReciboCorreo(PosQrSessionService sesiones, PosQrSesionRepository repo, ResendEmailService correo,
                             EmailLayoutHelper layout, NotificacionCorreoLogService correoLog,
                             @Value("${hotclick.correos.recibo-caja-qr.enabled:false}") boolean habilitado) {
        this.sesiones = sesiones;
        this.repo = repo;
        this.correo = correo;
        this.layout = layout;
        this.correoLog = correoLog;
        this.habilitado = habilitado;
    }

    public boolean habilitado() {
        return habilitado;
    }

    /**
     * @throws NoSuchElementException   interruptor apagado o token inexistente
     * @throws IllegalArgumentException correo con formato inválido
     * @throws IllegalStateException    el cobro no está pagado
     */
    public Resultado enviar(String token, String destino) {
        if (!habilitado) throw new NoSuchElementException("Recibo por correo apagado");
        String para = destino == null ? "" : destino.trim();
        if (para.length() > MAX_CORREO || !CORREO.matcher(para).matches()) {
            throw new IllegalArgumentException("Correo inválido");
        }
        Map<String, Object> comprobante = sesiones.getComprobante(token);
        PosQrSesion sesion = repo.findByToken(token).orElseThrow(() -> new NoSuchElementException("QR no encontrado"));
        if (vencido(sesion)) return Resultado.VENCIDO;
        Long id = sesion.getId();
        if (!correoLog.reclamar(TIPO, REFERENCIA, id, NotificacionCorreoLogService.DESTINO_COMPRADOR)) {
            return Resultado.YA_ENVIADO;
        }
        try {
            correo.send(para, "Recibo de tu pago #" + comprobante.get("numeroCobro"),
                html(comprobante, sesion.getMontoImpuesto()));
            return Resultado.ENVIADO;
        } catch (RuntimeException e) {
            correoLog.liberar(TIPO, REFERENCIA, id, NotificacionCorreoLogService.DESTINO_COMPRADOR);
            log.warn("[POS-QR] No salió el recibo de la sesión {}: {}", id, e.getClass().getSimpleName());
            return Resultado.FALLO;
        }
    }

    private static boolean vencido(PosQrSesion sesion) {
        LocalDateTime pago = sesion.getFechaPago() != null ? sesion.getFechaPago() : sesion.getFechaCreacion();
        return pago == null || pago.isBefore(LocalDateTime.now(Constants.ZONA_CR).minusHours(HORAS_PARA_PEDIRLO));
    }

    String html(Map<String, Object> c, int impuesto) {
        String caja = texto(c.get("caja"));
        return layout.abrirHtml()
            + layout.header("Recibo de tu pago", "Compra en " + texto(c.get("empresaNombre")))
            + layout.abrirCuerpo()
            + layout.tablaMontos(
                layout.filaMonto("Número de cobro", "#" + texto(c.get("numeroCobro")), false)
                + layout.filaMonto("Fecha", fecha(c.get("fechaPago")), false)
                + (caja.isEmpty() ? "" : layout.filaMonto("Caja", caja, false))
                + layout.filaMonto("Método", "SINPE".equals(c.get("metodoPago")) ? "SINPE Móvil" : "Tarjeta", false)
                + layout.filaMonto("Referencia", texto(c.get("referencia")), false))
            + layout.tablaMontos(
                filasItems(c.get("items"))
                + (impuesto > 0 ? layout.filaMonto("IVA", layout.monto(impuesto), false) : "")
                + layout.filaMonto("Total", layout.monto(entero(c.get("total"))), true))
            + layout.notaPequena("Este recibo confirma tu pago. No es una factura electrónica.")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    private String filasItems(Object items) {
        StringBuilder filas = new StringBuilder();
        if (!(items instanceof List<?> lista)) return "";
        for (Object fila : lista) {
            if (!(fila instanceof Map<?, ?> item)) continue;
            int cantidad = Math.max(1, entero(item.get("cantidad")));
            Object nombre = item.get("nombre") != null ? item.get("nombre") : item.get("nombreProducto");
            String etiqueta = nombre == null ? "Producto" : texto(nombre);
            filas.append(layout.filaMonto(cantidad + " × " + etiqueta,
                layout.monto(entero(item.get("precioUnitario")) * cantidad), false));
        }
        return filas.toString();
    }

    private String texto(Object valor) {
        String s = Objects.toString(valor, "");
        return layout.esc(s.length() > MAX_NOMBRE ? s.substring(0, MAX_NOMBRE) : s);
    }

    /** "2026-10-02T15:30:12" (hora de Costa Rica) → "02/10/2026 15:30". */
    private static String fecha(Object iso) {
        if (iso == null) return "";
        return java.time.LocalDateTime.parse(iso.toString())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
    }

    private static int entero(Object valor) {
        if (valor instanceof Number n) return n.intValue();
        try {
            return valor == null ? 0 : Integer.parseInt(valor.toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
