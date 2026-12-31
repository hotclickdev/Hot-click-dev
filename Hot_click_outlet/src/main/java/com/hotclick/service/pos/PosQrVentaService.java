package com.hotclick.service.pos;

import com.hotclick.model.Pedido;
import com.hotclick.model.PosQrSesion;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

@Service
public class PosQrVentaService {

    static final String MSG_SESION_INEXISTENTE = "Sesión QR inexistente";

    private static final Logger log = LoggerFactory.getLogger(PosQrVentaService.class);

    @Autowired private PosQrSesionRepository posQrRepo;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PosQrSessionService   sessionService;
    @Autowired private PosQrVentaCompletionService completionService;
    @Autowired private TurnoCajaService       turnoCajaService;
    @Autowired private ConfirmadorDistintoGuard confirmadorDistintoGuard;
    @Autowired private com.hotclick.repository.PosSinpeConfirmacionRepository confirmacionRepo;
    @Autowired private com.hotclick.service.AuditoriaAdminRegistroService auditoria;
    @Autowired private PosSinpeOnvoService sinpeOnvo;
    @Autowired private PosQrStockReserva stockReserva;
    @Autowired(required = false) private PosTarjetaOnvoService tarjetaOnvo;

    void setTarjetaOnvoParaTest(PosTarjetaOnvoService t) { this.tarjetaOnvo = t; }

    /** Reloj inyectable (tests); en producción, hora de Costa Rica. */
    private volatile Clock clock = Clock.system(Constants.ZONA_CR);

    void setClock(Clock clock) { this.clock = Objects.requireNonNull(clock); }



    /**
     * El cliente eligió un método entre los que habilitó la caja: queda en la sesión
     * (lo usan el pedido POS y los totales del turno). Sin cambio si no está habilitado.
     */
    static void elegirMetodo(PosQrSesion sesion, String metodo) {
        if (!"PENDIENTE".equals(sesion.getEstado())) return;
        if (PosQrMetodos.habilitado(sesion, metodo) && !metodo.equals(sesion.getMetodoPago())) {
            sesion.setMetodoPago(metodo);
        }
    }

    /**
     * ALTO 3: el QR del POS no cobra con tarjeta. Tarjeta queda no disponible (fail-closed)
     * hasta que exista el cobro con tarjeta por ONVO; el único cobro en línea del QR es SINPE Móvil por ONVO,
     * confirmado solo por el webhook {@code payment-intent.succeeded}.
     */
    public static final String MSG_TARJETA_NO_DISPONIBLE =
        "El pago con tarjeta por QR no está disponible. Pagá por SINPE Móvil o en caja.";

    public static final String MSG_SINPE_SOLO_ONVO = "SINPE Móvil se cobra por ONVO.";



    @Transactional
    public boolean completarSiPagoPasarela(String pasarelaSessionId) {
        return completarPasarela(pasarelaSessionId);
    }

    /** Cuerpo de {@link #completarSiPagoPasarela}; se llama directo desde métodos de esta clase (sin proxy). */
    boolean completarPasarela(String pasarelaSessionId) {
        if (pasarelaSessionId == null || pasarelaSessionId.isBlank()) return false;
        PosQrSesion sesion = posQrRepo.findByStripeSessionId(pasarelaSessionId).orElse(null);
        if (sesion == null) return false;
        if ("PAGADO".equals(sesion.getEstado())) return true;
        if (!"PENDIENTE".equals(sesion.getEstado())) {
            log.warn("[POS-QR] Checkout {} en estado {}, no se completa", pasarelaSessionId, sesion.getEstado());
            return true;
        }
        if (!reclamar(sesion)) return true;
        // Ya vinculado a un pedido de tienda: no crear segundo pedido POS.
        if (sesion.getPedidoId() != null) {
            marcarPagadoSinPedidoPos(sesion);
            return true;
        }
        completionService.completarVentaTarjeta(sesion);
        return true;
    }

    /**
     * Al iniciar checkout de la tienda con el token del QR, guarda el pedido
     * sin marcar PAGADO todavía (eso ocurre al confirmar el pago).
     * El token lo ve cualquiera que escanee el QR: solo se vincula una compra de un paquete,
     * del mismo negocio y por los mismos productos que la sesión, y nunca se pisa un vínculo previo.
     */
    @Transactional
    public void vincularPedidoTienda(String posQrToken, Long pedidoId) {
        if (posQrToken == null || posQrToken.isBlank() || pedidoId == null) return;
        Pedido pedido = pedidoRepository.findById(pedidoId).orElse(null);
        if (pedido == null) return;
        PosQrSesion sesion = posQrRepo.findByToken(posQrToken).orElse(null);
        if (sesion == null) {
            log.warn("[POS-QR] Token {} no encontrado al vincular pedido {}", mascararToken(posQrToken), pedidoId);
            return;
        }
        String rechazo = esCompraDeVariosPaquetes(pedido)
            ? "la compra trae paquetes de varios negocios"
            : motivoRechazoVinculo(sesion, pedido);
        if (rechazo != null) {
            log.warn("[POS-QR] Sesión {} no se vincula a pedido {}: {}", mascararToken(posQrToken), pedidoId, rechazo);
            return;
        }
        sesion.setPedidoId(pedidoId);
        posQrRepo.save(sesion);
        log.info("[POS-QR] Sesión {} vinculada a pedido tienda {}", mascararToken(posQrToken), pedidoId);
    }

    /** Un QR de mesa es de un solo negocio: una compra con varios paquetes (grupo_pago) no se vincula. */
    private boolean esCompraDeVariosPaquetes(Pedido pedido) {
        String grupo = pedido.getGrupoPago();
        return grupo != null && !grupo.isBlank() && pedidoRepository.findByGrupoPagoOrderByIdAsc(grupo).size() > 1;
    }

    static String motivoRechazoVinculo(PosQrSesion sesion, Pedido pedido) {
        if (!"PENDIENTE".equals(sesion.getEstado())) return "estado " + sesion.getEstado();
        if (sesion.getPedidoId() != null) return "ya vinculada al pedido " + sesion.getPedidoId();
        Long empresaPedido = pedido.getEmpresa() != null ? pedido.getEmpresa().getId() : null;
        if (sesion.getEmpresa() == null || !sesion.getEmpresa().getId().equals(empresaPedido)) {
            return "el pedido es de otro negocio";
        }
        if (!Objects.equals(pedido.getSubtotal(), sesion.getTotal())) {
            return "subtotal " + pedido.getSubtotal() + " distinto del QR " + sesion.getTotal();
        }
        return null;
    }

    /**
     * Cuando el pago de la tienda confirma el pedido, avisa al cajero.
     * No crea un segundo pedido POS (el ORD-… ya descontó stock).
     */
    @Transactional
    public void marcarPagadoPorPedidoTienda(Long pedidoId) {
        if (pedidoId == null) return;
        PosQrSesion sesion = posQrRepo.findByPedidoId(pedidoId).orElse(null);
        if (sesion == null) return;
        if ("PAGADO".equals(sesion.getEstado())) return;
        if (!"PENDIENTE".equals(sesion.getEstado())) return;
        if (!reclamar(sesion)) return;
        marcarPagadoSinPedidoPos(sesion);
        soltarReservaDelQr(sesion);
    }

    /**
     * El pedido de tienda ya consumió sus propias unidades: las que apartó el QR vuelven a estar disponibles.
     * El barrido no toca sesiones PAGADO, así que si no se sueltan acá quedan apartadas para siempre.
     */
    private void soltarReservaDelQr(PosQrSesion sesion) {
        if (!sesion.isStockReservado()) return;
        stockReserva.liberar(sesion, PosQrStockReserva.itemsDe(sesion));
    }

    /** Solo la primera transacción que reclama la sesión cierra la venta; evita dos pedidos y dos sumas al turno. */
    private boolean reclamar(PosQrSesion sesion) {
        if (posQrRepo.reclamarParaCompletar(sesion.getId()) == 1) return true;
        log.info("[POS-QR] Sesión {} ya la está cerrando otra transacción", mascararToken(sesion.getToken()));
        return false;
    }

    private void marcarPagadoSinPedidoPos(PosQrSesion sesion) {
        sesion.setEstado("PAGADO");
        sesion.setFechaPago(LocalDateTime.now(Constants.ZONA_CR));
        posQrRepo.save(sesion);
        if (sesion.getTurno() != null) {
            try {
                turnoCajaService.actualizarTotales(
                    sesion.getTurno().getId(), sesion.getMetodoPago(), sesion.getTotal());
            } catch (Exception e) {
                log.warn("[POS-QR] No se pudo actualizar turno al marcar PAGADO: {}", e.getMessage());
            }
        }
        log.info("[POS-QR] Sesión {} marcada PAGADO vía pedido tienda {}", mascararToken(sesion.getToken()), sesion.getPedidoId());
    }

    @Transactional
    public String verificarEstado(String token) {
        PosQrSesion sesion = posQrRepo.findByToken(token)
            .orElseThrow(() -> new NoSuchElementException("Sesión no encontrada"));

        if ("PAGADO".equals(sesion.getEstado()) || "CANCELADO".equals(sesion.getEstado())
                || PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE.equals(sesion.getEstado())) {
            return sesion.getEstado();
        }

        if (PosSinpeOnvoService.esIntentOnvo(sesion.getStripeSessionId())) {
            return verificarSinpeOnvo(sesion);
        }

        if (PosTarjetaOnvoService.esCheckoutOnvo(sesion.getStripeSessionId()) && tarjetaOnvo != null) {
            return verificarTarjetaOnvo(sesion);
        }

        if (!estaVigente(sesion, LocalDateTime.now(clock))) {
            sesion.setEstado("EXPIRADO");
            sesion.limpiarReceptorFactura();
            posQrRepo.save(sesion);
            return "EXPIRADO";
        }

        // ALTO 3: el sondeo nunca cierra una venta; solo el webhook ONVO verificado lo hace.
        return sesion.getEstado();
    }

    /**
     * SINPE por ONVO (ALTO 3): el sondeo NO cierra la venta; eso lo hace solo el webhook
     * {@code payment-intent.succeeded} ({@link #confirmarSinpeOnvoPorWebhook}). Si ONVO ya dice succeeded,
     * se espera al webhook y nunca se expira ni cancela. Vencido el timeout propio, la sesión pasa a EXPIRADO
     * solo cuando ONVO confirmó el intent cancelado.
     */
    String verificarSinpeOnvo(PosQrSesion sesion) {
        if (sesion == null) {
            throw new IllegalStateException(MSG_SESION_INEXISTENTE);
        }
        PosSinpeOnvoService.EstadoIntent e = sinpeOnvo.estadoIntent(sesion);
        if (e == PosSinpeOnvoService.EstadoIntent.PAGADO) {
            log.info("[POS-SINPE-ONVO] Sesión {} cobrada en ONVO; se espera el webhook para cerrar",
                mascararToken(sesion.getToken()));
            return sesion.getEstado();
        }
        if (!estaVigente(sesion, LocalDateTime.now(clock))
                && (e == PosSinpeOnvoService.EstadoIntent.CANCELADO || sinpeOnvo.cancelarIntent(sesion))) {
            sesion.setEstado("EXPIRADO");
            sesion.limpiarReceptorFactura();
            posQrRepo.save(sesion);
            log.info("[POS-SINPE-ONVO] Sesión {} vencida; intent cancelado en ONVO", mascararToken(sesion.getToken()));
            return "EXPIRADO";
        }
        return sesion.getEstado();
    }

    /**
     * Tarjeta por ONVO: si ONVO ya cobró (releído por GET con monto, moneda y modo exactos) cierra la venta; vencida y
     * sin cobro, la sesión pasa a EXPIRADO solo cuando ONVO confirma el checkout expirado. Es la red de seguridad
     * del webhook: ambos cierran por el mismo camino idempotente.
     */
    String verificarTarjetaOnvo(PosQrSesion sesion) {
        if (sesion == null) {
            throw new IllegalStateException(MSG_SESION_INEXISTENTE);
        }
        PosTarjetaOnvoService t = tarjetaOnvo;
        if (t == null) return sesion.getEstado();
        // M2: el sondeo público y el barrido releen ONVO a lo sumo una vez cada pocos segundos por checkout.
        if (t.leerParaSondeo(sesion) == PosTarjetaOnvoService.Lectura.PAGADO) {
            completarPasarela(sesion.getStripeSessionId());
            return sesion.getEstado();
        }
        boolean vencida = !estaVigente(sesion, LocalDateTime.now(clock));
        if (vencida && t.cerrar(sesion)) {
            sesion.setEstado("EXPIRADO");
            sesion.limpiarReceptorFactura();
            posQrRepo.save(sesion);
            log.info("[POS-TARJETA-ONVO] Sesión {} vencida; checkout expirado en ONVO", mascararToken(sesion.getToken()));
            return "EXPIRADO";
        }
        return sesion.getEstado();
    }

    /** Webhook {@code checkout-session.succeeded} de una sesión de caja; NO_ES_POS si la sesión es de otro tipo. */
    @Transactional
    public PosTarjetaOnvoService.ResultadoWebhook confirmarTarjetaOnvoPorWebhook(String checkoutId) {
        return confirmarTarjetaOnvoPorWebhook(checkoutId, false);
    }

    /**
     * Igual que {@link #confirmarTarjetaOnvoPorWebhook(String)}. {@code origenPosQr} = el cuerpo del webhook trae
     * {@code metadata.origen=pos-qr}: si no hay sesión con ese checkout (A1: lo pisó una carrera), se relee el
     * checkout por GET y, si ONVO lo da por pagado y es de caja, queda una alerta guardada para devolver el dinero.
     */
    @Transactional
    public PosTarjetaOnvoService.ResultadoWebhook confirmarTarjetaOnvoPorWebhook(String checkoutId, boolean origenPosQr) {
        PosTarjetaOnvoService t = tarjetaOnvo;
        if (t == null || checkoutId == null || checkoutId.isBlank()) return PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS;
        PosQrSesion sesion = posQrRepo.findByStripeSessionId(PosTarjetaOnvoService.PREFIJO_ONVO_CS + checkoutId).orElse(null);
        if (sesion == null) {
            return origenPosQr ? alertarCheckoutSinSesion(t, checkoutId) : PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS;
        }
        if ("PAGADO".equals(sesion.getEstado()) || PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE.equals(sesion.getEstado())
                || sesion.isReembolsoPendiente()) {
            return PosTarjetaOnvoService.ResultadoWebhook.DUPLICADO;
        }
        return switch (t.leer(sesion)) {
            case PAGADO -> {
                if (!"PENDIENTE".equals(sesion.getEstado())) {
                    // M1: cobrado después de cancelar o vencer: no hay venta; queda marcado para devolver el dinero.
                    registrarReembolsoPendiente(sesion.getId(), sesion.getEmpresa() != null ? sesion.getEmpresa().getId() : null,
                        "Cobro con tarjeta sobre sesión en estado " + sesion.getEstado() + "; devolver el dinero");
                    sesion.setReembolsoPendiente(true);
                    yield PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO;
                }
                completarPasarela(sesion.getStripeSessionId());
                yield PosTarjetaOnvoService.ResultadoWebhook.PAGADO;
            }
            case ESPERANDO -> PosTarjetaOnvoService.ResultadoWebhook.NO_PAGADO;
            case DATOS_DISTINTOS -> PosTarjetaOnvoService.ResultadoWebhook.DATOS_DISTINTOS;
            case NO_CONSULTABLE -> PosTarjetaOnvoService.ResultadoWebhook.NO_CONSULTABLE;
        };
    }

    /** Acción de auditoría: cobro de caja sin venta que hay que devolver (M1 y A1 del PR 927). */
    public static final String AUDIT_REEMBOLSO_PENDIENTE = "POS_QR_REEMBOLSO_PENDIENTE";

    /**
     * A1: checkout de caja pagado que no está ligado a ninguna sesión. Si ONVO lo confirma pagado y de caja, se deja
     * {@code [ALERTA-PAGO]} en el log y en la auditoría (y la bandera de reembolso en la sesión, si existe).
     */
    private PosTarjetaOnvoService.ResultadoWebhook alertarCheckoutSinSesion(PosTarjetaOnvoService t, String checkoutId) {
        Long sesionId = t.sesionPosDeCheckoutHuerfano(checkoutId);
        if (sesionId == null) return PosTarjetaOnvoService.ResultadoWebhook.NO_ES_POS;
        PosQrSesion sesion = sesionId > 0 ? posQrRepo.findById(sesionId).orElse(null) : null;
        Long empresaId = sesion != null && sesion.getEmpresa() != null ? sesion.getEmpresa().getId() : null;
        registrarReembolsoPendiente(sesion != null ? sesion.getId() : null, empresaId,
            "Checkout de caja " + com.hotclick.service.OnvoService.enmascarar(checkoutId)
                + " pagado sin sesión ligada; devolver el dinero");
        return PosTarjetaOnvoService.ResultadoWebhook.FUERA_DE_PLAZO;
    }

    /** M1: marca la bandera de reembolso (sin cambiar el estado), deja alerta en el log y registro en auditoría. */
    private void registrarReembolsoPendiente(Long sesionId, Long empresaId, String detalle) {
        if (sesionId != null) posQrRepo.marcarSoloReembolsoPendiente(sesionId);
        log.error("[ALERTA-PAGO] POS QR {}: {}", sesionId, detalle);
        if (auditoria != null) {
            auditoria.registrar(AUDIT_REEMBOLSO_PENDIENTE, "POS_QR_SESION", sesionId, empresaId, detalle);
        }
    }

    /** Webhook {@code payment-intent.succeeded}: relee el intent y cierra la venta POS si coincide. */
    @Transactional
    public boolean confirmarSinpeOnvoPorWebhook(String intentId) {
        return confirmarSinpeOnvoPorWebhook(intentId, null);
    }

    /**
     * Igual que {@link #confirmarSinpeOnvoPorWebhook(String)} pero idempotente por {@code eventId}: un evento
     * ya aplicado se reconoce (2xx) sin volver a consultar ONVO ni a tocar la venta.
     */
    @Transactional
    public boolean confirmarSinpeOnvoPorWebhook(String intentId, String eventId) {
        if (intentId == null || intentId.isBlank()) return false;
        String ev = (eventId == null || eventId.isBlank()) ? null : eventId.trim();
        if (ev != null && ev.length() > 100) ev = null;
        if (ev != null && posQrRepo.existsByOnvoEventoId(ev)) {
            log.info("[POS-SINPE-ONVO] Evento ONVO duplicado ignorado");
            return true;
        }
        String pasarelaId = PosSinpeOnvoService.PREFIJO_ONVO_PI + intentId;
        PosQrSesion sesion = posQrRepo.findByStripeSessionId(pasarelaId).orElse(null);
        if (sesion == null) return false;
        if ("PAGADO".equals(sesion.getEstado())
                || PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE.equals(sesion.getEstado())) return true;
        if (sinpeOnvo.estadoIntent(sesion) != PosSinpeOnvoService.EstadoIntent.PAGADO) return false;
        boolean ok = completarSiPagoPasarela(pasarelaId);
        if (ok && ev != null && sesion.getId() != null) posQrRepo.registrarEventoOnvo(sesion.getId(), ev);
        return ok;
    }

    @Transactional
    public Map<String, Object> consultarEstado(String token) {
        String estado = verificarEstado(token);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("estado", estado);
        posQrRepo.findByToken(token).ifPresent(s -> {
            if (s.getPedidoId() != null) body.put("pedidoId", s.getPedidoId());
            if (s.isReembolsoPendiente()) body.put("reembolsoPendiente", true);
            // Método con el que pagó el cliente (puede elegir entre los habilitados).
            if (s.getMetodoPago() != null) body.put("metodoPago", s.getMetodoPago());
        });
        return body;
    }

    /** Acción de auditoría (mecanismo existente {@code AuditoriaAdminRegistroService}). */
    public static final String AUDIT_SINPE_MANUAL = "POS_SINPE_CONFIRMACION_MANUAL";
    static final String MSG_SOLO_SINPE = "Esta sesión no es de pago SINPE";
    static final String MSG_SINPE_ONVO_NO_MANUAL = "Este SINPE se cobra por ONVO: se confirma solo cuando ONVO acredita el pago.";

    @Transactional
    protected void completarVentaTarjeta(PosQrSesion sesion) {
        completionService.completarVentaTarjeta(sesion);
    }

    @Transactional
    protected void completarVentaSinpe(PosQrSesion sesion, Long usuarioId, String notas) {
        completionService.completarVentaSinpe(sesion, usuarioId, notas);
    }

    /** Fail-closed: sin fecha de expiración o ya vencida, la sesión QR no se puede confirmar (#220). */
    static void exigirVigente(PosQrSesion sesion, LocalDateTime ahora) {
        if (!estaVigente(sesion, ahora)) {
            throw new IllegalStateException("La sesión QR está vencida; generá un QR nuevo");
        }
    }

    static boolean estaVigente(PosQrSesion sesion, LocalDateTime ahora) {
        if (sesion == null || ahora == null) return false;
        LocalDateTime expira = sesion.getFechaExpiracion();
        return expira != null && ahora.isBefore(expira);
    }

    /** Fail-closed: la caja solo confirma a mano sesiones cuyo método vigente es SINPE (null incluido se rechaza). */
    static void exigirMetodoSinpe(PosQrSesion sesion) {
        if (sesion == null || !Constants.PROVEEDOR_SINPE.equals(sesion.getMetodoPago())) {
            throw new IllegalStateException(MSG_SOLO_SINPE);
        }
    }

    /** El token del QR es una credencial de cobro: en logs solo sus primeros 4 caracteres. */
    public static String mascararToken(String token) {
        if (token == null) return "null";
        return token.length() <= 4 ? "****" : token.substring(0, 4) + "****";
    }

    static boolean esMetodoPasarela(PosQrSesion sesion) {
        String metodo = sesion == null ? null : sesion.getMetodoPago();
        return "TARJETA".equals(metodo) || "SINPE".equals(metodo);
    }

    static void exigirMetodoPasarela(PosQrSesion sesion) {
        if (sesion == null || !esMetodoPasarela(sesion)) {
            throw new IllegalStateException("Esta sesión no es de pago con pasarela");
        }
    }

    static Long empresaIdDe(PosQrSesion sesion) {
        if (sesion == null) {
            throw new IllegalStateException("La sesión POS no tiene empresa");
        }
        var empresa = sesion.getEmpresa();
        if (empresa == null || empresa.getId() == null) {
            throw new IllegalStateException("La sesión POS no tiene empresa");
        }
        return empresa.getId();
    }

    static String correoCheckout(PosQrSesion sesion) {
        if (sesion.getEmpresa() == null) return null;
        String correo = sesion.getEmpresa().getCorreoEmpresa();
        return correo == null || correo.isBlank() ? null : correo;
    }

    static String descripcionCheckout(List<Map<String, Object>> items) {
        String texto = items.stream()
            .map(i -> i.getOrDefault("nombre", "Producto") + " x" + i.getOrDefault("cantidad", 1))
            .reduce((a, b) -> a + ", " + b)
            .orElse("Compra POS");
        return texto.length() <= 100 ? texto : texto.substring(0, 100);
    }
}
