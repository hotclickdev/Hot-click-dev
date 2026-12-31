package com.hotclick.service.copilot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** La consulta real de alias sobre H2, y la revisión de que ninguna consulta del Copiloto pida datos del comprador. */
@DisplayName("Copilot: alias «Cliente N» con la consulta real")
class AiCopilotAliasClientesSqlTest {

    private static final long EMPRESA = 1L;
    private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0);

    private final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
        "jdbc:h2:mem:alias_clientes;DB_CLOSE_DELAY=-1;MODE=PostgreSQL", "sa", ""));
    private final AiCopilotAliasClientes alias = new AiCopilotAliasClientes();

    @BeforeEach
    void preparar() {
        jdbc.execute("DROP TABLE IF EXISTS hot_click_pedido_tb");
        jdbc.execute("DROP TABLE IF EXISTS hot_click_usuario_tb");
        jdbc.execute("CREATE TABLE hot_click_pedido_tb (fk_id_empresa BIGINT, fk_id_usuario_final BIGINT, "
            + "fecha_pedido TIMESTAMP, es_prueba BOOLEAN)");
        jdbc.execute("CREATE TABLE hot_click_usuario_tb (id_usuario BIGINT, fk_id_empresa_registro BIGINT, "
            + "fecha_registro TIMESTAMP, correo VARCHAR(100))");
        ReflectionTestUtils.setField(alias, "jdbc", jdbc);
    }

    private void pedido(long empresa, Long usuario, int dia, boolean prueba) {
        jdbc.update("INSERT INTO hot_click_pedido_tb VALUES (?,?,?,?)", empresa, usuario, BASE.plusDays(dia), prueba);
    }

    private void registrado(long usuario, long empresa, int dia) {
        jdbc.update("INSERT INTO hot_click_usuario_tb VALUES (?,?,?,NULL)", usuario, empresa, BASE.plusDays(dia));
    }

    @Test
    @DisplayName("las ventas de mostrador no cuentan como un cliente")
    void mostradorNoEsUnCliente() {
        jdbc.update("INSERT INTO hot_click_usuario_tb VALUES (7,NULL,NULL,'mostrador@hotclick.internal')");
        pedido(EMPRESA, 7L, 1, false);
        pedido(EMPRESA, 50L, 2, false);

        assertThat(alias.porUsuario(EMPRESA))
            .containsExactlyInAnyOrderEntriesOf(Map.of(7L, "Venta de mostrador", 50L, "Cliente 1"));
    }

    @Test
    @DisplayName("todo cliente de la lista tiene alias (también el de un pedido de prueba), sin repetidos ni ajenos")
    void cubreLaListaDeClientes() {
        pedido(EMPRESA, 50L, 1, false);
        pedido(EMPRESA, 50L, 9, false);
        pedido(EMPRESA, 60L, 2, true);
        pedido(EMPRESA, null, 3, false);
        pedido(2L, 99L, 0, false);
        registrado(70L, EMPRESA, 4);
        registrado(50L, EMPRESA, 5);

        assertThat(alias.porUsuario(EMPRESA))
            .containsExactlyInAnyOrderEntriesOf(Map.of(50L, "Cliente 1", 60L, "Cliente 2", 70L, "Cliente 3"));
    }

    @Test
    @DisplayName("un cliente nuevo con id menor no le cambia el número a los anteriores")
    void clienteNuevoNoRenumera() {
        pedido(EMPRESA, 500L, 1, false);
        Map<Long, String> antes = alias.porUsuario(EMPRESA);

        pedido(EMPRESA, 3L, 8, false);

        assertThat(alias.porUsuario(EMPRESA)).containsAllEntriesOf(antes).containsEntry(3L, "Cliente 2");
    }

    @Test
    @DisplayName("ninguna consulta del Copiloto pide nombre, correo ni teléfono del comprador")
    void ningunaConsultaDelCopilotoPideDatosDelComprador() throws IOException {
        List<Path> fuentes;
        try (Stream<Path> archivos = Files.list(Path.of("src/main/java/com/hotclick/service/copilot"))) {
            fuentes = archivos.filter(p -> p.getFileName().toString().endsWith("Queries.java")).toList();
        }
        assertThat(fuentes).isNotEmpty();
        for (Path fuente : fuentes) {
            assertThat(Files.readString(fuente, StandardCharsets.UTF_8))
                .as(fuente.getFileName().toString())
                .doesNotContain("cliente_nombre", "cliente_tel", "cliente_correo", "cliente_email", "guest_",
                    "u.nombre", "u.correo", "u.telefono", "getCorreo()", "getTelefono()");
        }
    }
}
