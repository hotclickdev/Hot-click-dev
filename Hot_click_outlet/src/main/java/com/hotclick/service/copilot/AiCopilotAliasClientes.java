package com.hotclick.service.copilot;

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

    /**
     * Compradores del negocio y cuentas que el negocio registró. Incluye a todos los de la lista de clientes
     * ({@code UsuarioRepository.findClientesByEmpresa}), también a quien solo tiene un pedido de prueba: si no,
     * saldría en la lista como «sin cuenta». Se numera por primera aparición para que un cliente nuevo no
     * cambie el número de los anteriores.
     */
    private static final String SQL = """
        SELECT c.id_usuario FROM (
            SELECT fk_id_usuario_final AS id_usuario, fecha_pedido AS desde FROM hot_click_pedido_tb
            WHERE fk_id_empresa = ? AND fk_id_usuario_final IS NOT NULL
            UNION ALL
            SELECT id_usuario, fecha_registro AS desde FROM hot_click_usuario_tb WHERE fk_id_empresa_registro = ?
        ) c
        GROUP BY c.id_usuario
        ORDER BY MIN(c.desde), c.id_usuario
        """;

    @Autowired private JdbcTemplate jdbc;

    Map<Long, String> porUsuario(Long empresaId) {
        List<Long> ids = jdbc.queryForList(SQL, Long.class, empresaId, empresaId);
        Map<Long, String> alias = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) alias.put(ids.get(i), "Cliente " + (i + 1));
        return alias;
    }

    /** Alias de un comprador; {@code id} puede venir nulo (pedido sin cuenta). */
    static String de(Map<Long, String> alias, Object id) {
        if (!(id instanceof Number n)) return SIN_CUENTA;
        return alias.getOrDefault(n.longValue(), SIN_CUENTA);
    }
}
