package com.hotclick.service.copilot;

import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * «Cliente N» en lugar del nombre: al proveedor de IA no salen nombres, correos ni teléfonos de compradores.
 * El número sale de la primera aparición de cada comprador en el negocio, así que la misma persona tiene el mismo
 * alias en todas las herramientas y en respuestas posteriores.
 */
@Component
class AiCopilotAliasClientes {

    private static final String SIN_CUENTA = "Cliente sin cuenta";
    private static final String VENTA_MOSTRADOR = "Venta de mostrador";
    private static final String CORREO_MOSTRADOR = "mostrador@hotclick.internal";
    private static final String SQL_MOSTRADOR =
        "SELECT id_usuario FROM hot_click_usuario_tb WHERE id_usuario = ? OR correo = ?";

    /**
     * Compradores del negocio (sin pedidos de prueba) y cuentas que el negocio registró. Se numera por primera
     * aparición para que un cliente nuevo no cambie el número de los anteriores.
     */
    private static final String SQL = """
        SELECT c.id_usuario FROM (
            SELECT fk_id_usuario_final AS id_usuario, fecha_pedido AS desde FROM hot_click_pedido_tb
            WHERE fk_id_empresa = ? AND fk_id_usuario_final IS NOT NULL AND es_prueba = false
            UNION ALL
            SELECT id_usuario, fecha_registro AS desde FROM hot_click_usuario_tb WHERE fk_id_empresa_registro = ?
        ) c
        GROUP BY c.id_usuario
        ORDER BY MIN(c.desde), c.id_usuario
        """;

    @Autowired private JdbcTemplate jdbc;

    Map<Long, String> porUsuario(Long empresaId) {
        // Las ventas sin cliente cuelgan de una cuenta de relleno: no es una persona y no lleva número.
        List<Long> mostrador = jdbc.queryForList(SQL_MOSTRADOR, Long.class,
            Constants.ID_USUARIO_MOSTRADOR, CORREO_MOSTRADOR);
        Map<Long, String> alias = new HashMap<>();
        mostrador.forEach(id -> alias.put(id, VENTA_MOSTRADOR));
        int numero = 0;
        for (Long id : jdbc.queryForList(SQL, Long.class, empresaId, empresaId)) {
            if (!alias.containsKey(id)) alias.put(id, "Cliente " + (++numero));
        }
        return alias;
    }

    /** Falso para quien solo tiene pedidos de prueba y para la cuenta de ventas de mostrador. */
    static boolean esCliente(Map<Long, String> alias, Long id) {
        String nombre = alias.get(id);
        return nombre != null && !VENTA_MOSTRADOR.equals(nombre);
    }

    /** Alias de un comprador; {@code id} puede venir nulo (pedido sin cuenta). */
    static String de(Map<Long, String> alias, Object id) {
        if (!(id instanceof Number n)) return SIN_CUENTA;
        return alias.getOrDefault(n.longValue(), SIN_CUENTA);
    }
}
