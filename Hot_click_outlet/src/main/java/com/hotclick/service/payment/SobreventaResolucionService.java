package com.hotclick.service.payment;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.OnvoService;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Seguridad (seguimiento MED-2): única salida de {@code REVISION_SOBREVENTA}. Solo un ADMIN de plataforma
 * (sin impersonar) la usa; queda auditada con actor y motivo. No reembolsa ni llama a ningún procesador:
 * <ul>
 *   <li>{@code CANCELAR}: el grupo pasa a CANCELADO; el pago sigue REEMBOLSO_PENDIENTE (se debe la plata).</li>
 *   <li>{@code REEMBOLSO_PROCESADO}: el reembolso ya se hizo fuera; el pago pasa a REEMBOLSADO y el grupo
 *       a CANCELADO.</li>
 * </ul>
 * Cobro parcial (PR #460): si el pago es compartido y sigue CAPTURADO por los paquetes confirmados, nunca se
 * pasa entero a REEMBOLSO_PENDIENTE ni REEMBOLSADO. CANCELAR deja el monto en {@code montoReembolsoPendiente};
 * REEMBOLSO_PROCESADO lo pasa a {@code montoReembolsado}. El pago sigue CAPTURADO.
 * Las reservas ya se liberaron al entrar a revisión y el stock nunca se consumió, así que no se toca stock.
 */
@Service
public class SobreventaResolucionService {

    public static final String ACCION_CANCELAR = "CANCELAR";
    public static final String ACCION_REEMBOLSO_PROCESADO = "REEMBOLSO_PROCESADO";
    public static final int LARGO_MAXIMO_MOTIVO = 500;
    static final String MENSAJE_NO_EN_REVISION = "El pedido no está en revisión por sobreventa.";
    static final String MENSAJE_ACCION_INVALIDA = "Acción no válida: use CANCELAR o REEMBOLSO_PROCESADO.";
    static final String MENSAJE_MOTIVO = "El motivo es obligatorio (máximo 500 caracteres).";
    static final String MENSAJE_PAGO_NO_PENDIENTE = "El pago no tiene un reembolso pendiente.";
    static final String MENSAJE_ONVO_SIN_DEVOLUCION = "ONVO todavía muestra el cobro completo: haga primero el reembolso por ONVO desde el pedido; no se marca como procesado.";
    static final String MENSAJE_ONVO_NO_VERIFICABLE = "No se pudo comprobar el pago en ONVO; intente de nuevo en un momento.";
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private PedidoGrupoService pedidoGrupoService;
    @Autowired private AuditoriaAdminRegistroService auditoria;
    @Autowired private CompanyScope companyScope;
    @Autowired(required = false) private OnvoService onvoService;

    @Transactional
    public Pedido resolver(Long pedidoId, String accionCruda, String motivoCrudo) {
        if (!companyScope.isAdminIT() || companyScope.isImpersonating()) {
            throw new AccessDeniedException("Solo un ADMIN de plataforma resuelve una sobreventa.");
        }
        String accion = accionCruda == null ? "" : accionCruda.trim().toUpperCase(Locale.ROOT);
        if (!ACCION_CANCELAR.equals(accion) && !ACCION_REEMBOLSO_PROCESADO.equals(accion)) {
            throw new IllegalArgumentException(MENSAJE_ACCION_INVALIDA);
        }
        String motivo = motivoCrudo == null ? "" : CONTROL.matcher(motivoCrudo).replaceAll(" ").trim();
        if (motivo.isEmpty() || motivo.length() > LARGO_MAXIMO_MOTIVO) {
            throw new IllegalArgumentException(MENSAJE_MOTIVO);
        }
        // Orden de locks único con el webhook (pago y luego pedido) para no cruzarse en deadlock: se ubica el
        // pago del grupo, se bloquea (FOR UPDATE), después se bloquea el pedido y su estado se relee en la base
        // ya con ambos locks. Dos ADMIN a la vez o un webhook tardío se serializan y el segundo ve el estado ya
        // resuelto (400), sin doble marca ni pisar otro estado.
        Pedido lectura = pedidoRepository.findById(pedidoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        Optional<Pago> pagoOpt = pedidoGrupoService.pagoDelGrupo(lectura)
            .flatMap(p -> pagoRepository.findByIdForUpdate(p.getId()));
        Pedido pedido = pedidoRepository.findByIdForUpdate(pedidoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        List<String> estadoActual = pedidoRepository.estadosDe(List.of(pedidoId));
        if (estadoActual == null || !estadoActual.contains(Constants.PEDIDO_REVISION_SOBREVENTA)) {
            throw new IllegalArgumentException(MENSAJE_NO_EN_REVISION);
        }
        if (ACCION_REEMBOLSO_PROCESADO.equals(accion)) {
            Pago pago = pagoOpt.filter(p -> Constants.PAGO_REEMBOLSO_PENDIENTE.equals(p.getEstadoPago())
                    || esReembolsoParcial(p))
                .orElseThrow(() -> new IllegalArgumentException(MENSAJE_PAGO_NO_PENDIENTE));
            if (!esReembolsoParcial(pago)) exigirDevolucionEnOnvo(pago);
            if (esReembolsoParcial(pago)) {
                int previo = pago.getMontoReembolsado() == null ? 0 : pago.getMontoReembolsado();
                pago.setMontoReembolsado(previo + pago.getMontoReembolsoPendiente());
                pago.setMontoReembolsoPendiente(0);
            } else {
                pago.setEstadoPago(Constants.PAGO_REEMBOLSADO);
            }
            pago.setFechaActualizacion(LocalDateTime.now(Constants.ZONA_CR));
            pagoRepository.save(pago);
        }
        List<Pedido> grupo = pedidoGrupoService.delGrupo(pedido);
        // Una sola escritura por lote (saveAll), sin consultas por pedido.
        StringBuilder numeros = new StringBuilder();
        Iterator<Pedido> it = grupo.iterator();
        while (it.hasNext()) {
            Pedido p = it.next();
            if (!Constants.PEDIDO_REVISION_SOBREVENTA.equals(p.getEstadoPedido())) continue;
            p.setEstadoPedido(Constants.PEDIDO_CANCELADO);
            if (numeros.length() > 0) numeros.append(',');
            numeros.append(p.getNumeroPedido());
        }
        pedidoRepository.saveAll(grupo);
        String estadoPago = pagoOpt.map(SobreventaResolucionService::describirPago).orElse("sin pago");
        auditoria.registrar("SOBREVENTA_" + accion, "PEDIDO", pedido.getId(), pedido.getEmpresaId(),
            String.format("Pedidos %s: %s → %s · pago %s · motivo: %s", numeros,
                Constants.PEDIDO_REVISION_SOBREVENTA, Constants.PEDIDO_CANCELADO, estadoPago, motivo));
        return pedido;
    }

    /**
     * S-042: para un pago ONVO, REEMBOLSO_PROCESADO solo se acepta si ONVO ya muestra la plata devuelta
     * (estado refunded o parcial, o menos monto recibido que el cobrado). Si no, el comprador se quedaría sin
     * su dinero y la app ya no dejaría devolverlo. Pagos sin intent ONVO (otros medios) no se verifican.
     */
    private void exigirDevolucionEnOnvo(Pago pago) {
        String intentId = pago.getOnvoPaymentIntentId();
        if (onvoService == null || intentId == null || intentId.isBlank()) return;
        Map<?, ?> intent;
        try {
            intent = onvoService.obtenerPaymentIntent(intentId);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(MENSAJE_ONVO_NO_VERIFICABLE);
        }
        if (intent == null || intent.isEmpty()) throw new IllegalArgumentException(MENSAJE_ONVO_NO_VERIFICABLE);
        String estado = String.valueOf(intent.get("status")).toLowerCase(Locale.ROOT).trim();
        if ("refunded".equals(estado) || "partially_refunded".equals(estado)) return;
        Object recibido = intent.get("receivedAmount");
        if (recibido != null && pago.getMonto() != null) {
            try {
                BigDecimal centimos = new BigDecimal(String.valueOf(recibido));
                if (centimos.compareTo(BigDecimal.valueOf(pago.getMonto()).multiply(BigDecimal.valueOf(100))) < 0) return;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(MENSAJE_ONVO_NO_VERIFICABLE);
            }
        }
        throw new IllegalArgumentException(MENSAJE_ONVO_SIN_DEVOLUCION);
    }

    /** Pago compartido que sigue CAPTURADO con una parte (paquete cancelado) pendiente de devolver. */
    static boolean esReembolsoParcial(Pago pago) {
        return Constants.PAGO_CAPTURADO.equals(pago.getEstadoPago())
            && pago.getMontoReembolsoPendiente() != null && pago.getMontoReembolsoPendiente() > 0;
    }

    private static String describirPago(Pago pago) {
        if (!Constants.PAGO_CAPTURADO.equals(pago.getEstadoPago())) return pago.getEstadoPago();
        int pendiente = pago.getMontoReembolsoPendiente() == null ? 0 : pago.getMontoReembolsoPendiente();
        int devuelto = pago.getMontoReembolsado() == null ? 0 : pago.getMontoReembolsado();
        return String.format("%s (reembolso parcial pendiente %d, devuelto %d %s)", pago.getEstadoPago(),
            pendiente, devuelto, pago.getMoneda());
    }
}
