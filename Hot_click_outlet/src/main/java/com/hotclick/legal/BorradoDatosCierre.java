package com.hotclick.legal;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoEntregaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Borrado de cédula y direcciones al cerrar la cuenta (Ley 8968). APAGADO por defecto
 * ({@code hotclick.cuenta.cierre-borra-datos.enabled}): lo que borra no se recupera.
 *
 * <p>Se conserva lo que la ley tributaria obliga (cinco años): comprobantes electrónicos y obligaciones de factura
 * (tablas propias, no se tocan), montos, fechas y líneas de los pedidos, y los datos del receptor de los pedidos
 * en los que se pidió factura.</p>
 *
 * <p>No toca: datos del negocio o sus bodegas, comprobantes SINPE, encargos, mensajes de soporte ni las
 * conversaciones de Telegram.</p>
 */
@Component
public class BorradoDatosCierre {

    /** Pedidos que todavía hay que entregar, cobrar o devolver: sin dirección no se pueden cumplir. */
    static final Set<String> EN_CURSO = Set.of(
        Constants.PEDIDO_CONFIRMADO, Constants.PEDIDO_PAGADO, "PROCESANDO", Constants.PEDIDO_PREPARANDO,
        Constants.PEDIDO_EN_PREPARACION, Constants.PEDIDO_LISTO_RETIRO, Constants.PEDIDO_ENVIADO,
        Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PENDIENTE_APROBACION,
        Constants.PEDIDO_REVISION_SOBREVENTA, Constants.PEDIDO_REEMBOLSO_PENDIENTE);

    /** Un PENDIENTE reciente puede estar pagándose; uno viejo es un checkout abandonado y no frena el cierre. */
    static final int DIAS_PENDIENTE_EN_CURSO = 7;

    static final String DIRECCION_BORRADA = "(eliminada)";

    private final PedidoRepository pedidoRepository;
    private final PedidoEntregaRepository pedidoEntregaRepository;
    private final JdbcTemplate jdbc;
    private final boolean activo;

    public BorradoDatosCierre(PedidoRepository pedidoRepository,
                              PedidoEntregaRepository pedidoEntregaRepository,
                              JdbcTemplate jdbc,
                              @Value("${hotclick.cuenta.cierre-borra-datos.enabled:false}") boolean activo) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoEntregaRepository = pedidoEntregaRepository;
        this.jdbc = jdbc;
        this.activo = activo;
    }

    public boolean activo() {
        return activo;
    }

    /**
     * Borra la cédula y las direcciones del titular. Debe correr dentro de la transacción del cierre. Si hay pedidos
     * en curso no cambia nada y lanza {@link PedidosEnCursoException}. Con el interruptor apagado no hace nada.
     */
    void aplicar(Usuario usuario) {
        if (!activo) return;
        Long id = usuario.getId();
        List<Pedido> pedidos = pedidoRepository.findByUsuarioFinalIdWithItems(id);
        List<String> enCurso = pedidos.stream().filter(BorradoDatosCierre::estaEnCurso).map(Pedido::getNumeroPedido).toList();
        if (!enCurso.isEmpty()) throw new PedidosEnCursoException(enCurso);

        // La columna es obligatoria y única: queda un marcador que no es una cédula y libera la real.
        usuario.setIdentificacion("DEL-" + id);
        pedidos.forEach(this::limpiarPedido);
        pedidoRepository.saveAll(pedidos);
        jdbc.update("DELETE FROM hot_click_usuario_direccion_tb WHERE fk_id_usuario = ?", id);
        jdbc.update("UPDATE hot_click_solicitud_recoleccion_tb SET direccion_recoleccion = ?, direccion_entrega = ?, "
            + "latitud = NULL, longitud = NULL WHERE fk_id_usuario = ?", DIRECCION_BORRADA, DIRECCION_BORRADA, id);
    }

    private static boolean estaEnCurso(Pedido p) {
        String estado = p.getEstadoPedido();
        if (Constants.PEDIDO_PENDIENTE.equals(estado)) {
            return p.getFechaPedido() != null && p.getFechaPedido()
                .isAfter(LocalDateTime.now(Constants.ZONA_CR).minusDays(DIAS_PENDIENTE_EN_CURSO));
        }
        return estado != null && EN_CURSO.contains(estado);
    }

    private void limpiarPedido(Pedido p) {
        p.setDireccionEntrega(null);
        p.setDestinoProvincia(null);
        p.setDestinoCanton(null);
        p.setNotas(null);
        p.setClienteNombre(null);
        p.setClienteTel(null);
        boolean nuncaFacturado = Constants.PEDIDO_CANCELADO.equals(p.getEstadoPedido())
            && !Boolean.TRUE.equals(p.getFacturaGenerada());
        if (nuncaFacturado) p.setReceptorFactura(null, null, null, null);
        pedidoEntregaRepository.findByPedidoId(p.getId()).ifPresent(e -> {
            e.setDireccionTexto(null);
            e.setUrlNormalizada(null);
            e.setLat(null);
            e.setLng(null);
            pedidoEntregaRepository.save(e);
        });
    }

    /** El titular tiene pedidos sin terminar: el cierre espera. */
    public static class PedidosEnCursoException extends RuntimeException {
        PedidosEnCursoException(List<String> numeros) {
            super("Tenés pedidos en curso (" + String.join(", ", numeros) + "). Cerrá la cuenta cuando se entreguen "
                + "o se cancelen, o escribinos.");
        }
    }
}
