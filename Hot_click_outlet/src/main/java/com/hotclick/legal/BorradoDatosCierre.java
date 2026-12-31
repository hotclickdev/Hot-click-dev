package com.hotclick.legal;

import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoEntrega;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoEntregaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.PlatformStaff;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Borrado de cédula y direcciones al cerrar la cuenta (Ley 8968). APAGADO por defecto
 * ({@code hotclick.cuenta.cierre-borra-datos.enabled}): lo que borra no se recupera.
 *
 * <p>Se conserva lo que la ley tributaria obliga (cinco años): comprobantes electrónicos y obligaciones de factura
 * (tablas propias, no se tocan), montos, fechas y líneas de los pedidos, y los datos del receptor de los pedidos
 * en los que se pidió factura.</p>
 *
 * <p>No toca: datos del negocio (sus bodegas, recolecciones y ventas), comprobantes SINPE, encargos, mensajes de
 * soporte ni las conversaciones de Telegram.</p>
 *
 * <p>Soporte de la plataforma y vendedores sin negocio registrado: solo cédula y direcciones guardadas; sus pedidos
 * no se tocan (no se distingue una compra suya de una venta que cobraron).</p>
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
        Set<Long> susNegocios = negociosDe(usuario);
        // La caja, el autoservicio y la venta manual sin cliente cuelgan el pedido de quien atiende: en los negocios
        // del titular esos datos son de sus compradores, así que no se tocan ni frenan el cierre.
        List<Pedido> pedidos = pudoCobrarEnNegociosDesconocidos(id, susNegocios) ? List.of()
            : pedidoRepository.findByUsuarioFinalIdWithItems(id).stream()
                .filter(p -> p.getEmpresa() == null || !susNegocios.contains(p.getEmpresa().getId()))
                .toList();
        List<String> enCurso = pedidos.stream().filter(BorradoDatosCierre::estaEnCurso).map(Pedido::getNumeroPedido).toList();
        if (!enCurso.isEmpty()) throw new PedidosEnCursoException(enCurso);

        // La columna es obligatoria y única: queda un marcador que no es una cédula y libera la real.
        usuario.setIdentificacion("DEL-" + id);
        // Lo leído aquí está gestionado por la transacción del cierre: los cambios se guardan al confirmarla.
        pedidos.forEach(BorradoDatosCierre::limpiarPedido);
        List<PedidoEntrega> ubicaciones =
            pedidoEntregaRepository.findByPedidoIdIn(pedidos.stream().map(Pedido::getId).toList());
        ubicaciones.forEach(BorradoDatosCierre::limpiarUbicacion);
        borrarDireccionesGuardadas(id);
    }

    private Set<Long> negociosDe(Usuario usuario) {
        Set<Long> ids = new HashSet<>(jdbc.queryForList(
            "SELECT fk_id_empresa FROM hot_click_miembro_empresa_tb WHERE fk_id_usuario = ?", Long.class,
            usuario.getId()));
        if (usuario.getEmpresa() != null) ids.add(usuario.getEmpresa().getId());
        return ids;
    }

    /** Ante la duda no se toca ningún pedido: lo borrado no vuelve. */
    private boolean pudoCobrarEnNegociosDesconocidos(Long usuarioId, Set<Long> susNegocios) {
        return jdbc.queryForList(
                "SELECT r.nombre_rol FROM hot_click_rol_tb r JOIN hot_click_usuario_rol_tb ur ON ur.fk_id_rol = r.id_rol "
                    + "WHERE ur.fk_id_usuario = ?", String.class, usuarioId).stream()
            .anyMatch(rol -> PlatformStaff.esSinTenant(rol)
                || susNegocios.isEmpty() && !Constants.ROL_USUARIO_FINAL.equals(rol));
    }

    /**
     * La tabla no tiene entidad y su nombre cambia según cómo se creó la base (el esquema inicial la declara en
     * mayúsculas y entre comillas; la de desarrollo, en minúsculas) o puede no existir: se pregunta por ella.
     */
    private void borrarDireccionesGuardadas(Long usuarioId) {
        List<Map<String, Object>> columnas = jdbc.queryForList(
            "SELECT table_schema AS esquema, table_name AS tabla, column_name AS columna "
                + "FROM information_schema.columns "
                + "WHERE LOWER(table_name) = 'hot_click_usuario_direccion_tb' AND LOWER(column_name) = 'fk_id_usuario'");
        for (Map<String, Object> c : columnas) {
            jdbc.update("DELETE FROM \"" + c.get("esquema") + "\".\"" + c.get("tabla") + "\" WHERE \""
                + c.get("columna") + "\" = ?", usuarioId);
        }
    }

    private static boolean estaEnCurso(Pedido p) {
        String estado = p.getEstadoPedido();
        if (Constants.PEDIDO_PENDIENTE.equals(estado)) {
            return p.getFechaPedido() != null && p.getFechaPedido()
                .isAfter(LocalDateTime.now(Constants.ZONA_CR).minusDays(DIAS_PENDIENTE_EN_CURSO));
        }
        return estado != null && EN_CURSO.contains(estado);
    }

    private static void limpiarPedido(Pedido p) {
        p.setDireccionEntrega(null);
        p.setDestinoProvincia(null);
        p.setDestinoCanton(null);
        p.setNotas(null);
        p.setClienteNombre(null);
        p.setClienteTel(null);
        boolean nuncaFacturado = Constants.PEDIDO_CANCELADO.equals(p.getEstadoPedido())
            && !Boolean.TRUE.equals(p.getFacturaGenerada());
        if (nuncaFacturado) p.setReceptorFactura(null, null, null, null);
    }

    private static void limpiarUbicacion(PedidoEntrega e) {
        e.setDireccionTexto(null);
        e.setUrlNormalizada(null);
        e.setLat(null);
        e.setLng(null);
    }

    /** El titular tiene pedidos sin terminar: el cierre espera. */
    public static class PedidosEnCursoException extends RuntimeException {
        PedidosEnCursoException(List<String> numeros) {
            super("Tenés pedidos en curso (" + String.join(", ", numeros) + "). Cerrá la cuenta cuando se entreguen "
                + "o se cancelen, o escribinos.");
        }
    }
}
