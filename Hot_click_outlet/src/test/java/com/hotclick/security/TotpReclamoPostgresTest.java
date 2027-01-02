package com.hotclick.security;

import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code UsuarioRepository.activarTotpPendiente} contra PostgreSQL real: {@code COALESCE(:codigos, u.recoveryCodes)}
 * con {@code :codigos} null (rotar la app conservando los códigos) depende del tipo con que Hibernate envía el null,
 * así que H2 no lo demuestra. Opt-in: {@code HC_PG_TEST_URL} (base local desechable, nunca QA ni producción); lo corre
 * el job {@code onvo-alta-pg} de ci.yml con su gate {@code scripts/ci/totp-reclamo-pg-surefire.py}.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.sql.init.mode=never",
    "spring.jpa.hibernate.ddl-auto=create",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
    "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TotpReclamoPostgresTest.PgDataSource.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("[PG] reclamar el secreto TOTP pendiente, con y sin códigos de recuperación nuevos")
class TotpReclamoPostgresTest {

    private static final String SCHEMA = "hc_totp_reclamo_test";
    private static final String CODIGOS = "[\"a\",\"b\"]";

    private static String base() { return System.getenv("HC_PG_TEST_URL"); }

    @TestConfiguration
    static class PgDataSource {
        @Bean
        DataSource dataSource() {
            com.zaxxer.hikari.HikariDataSource ds = new com.zaxxer.hikari.HikariDataSource();
            ds.setJdbcUrl(base() + (base().contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
            return ds;
        }
    }

    @BeforeAll
    static void esquema() {
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(base()));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
    }

    @AfterAll
    static void borrarEsquema() {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Autowired UsuarioRepository usuarios;

    private Long id;

    @BeforeEach
    void cuentaConCodigos() {
        usuarios.deleteAll();
        Usuario u = new Usuario();
        u.setCorreo("totp.pg@hotclick.cr");
        u.setNombre("Prueba");
        u.setApellidoPaterno("QA");
        u.setIdentificacion("totppg");
        u.setTelefono("00000000");
        u.setContrasenaHash("sin-uso");
        u.setEstado(Constants.ESTADO_ACTIVO);
        u.setIntentosFallidos(0);
        u.setRecoveryCodes(CODIGOS);
        u.setTwoFactorPendingSecret("pendiente-fict");
        id = usuarios.saveAndFlush(u).getId();
    }

    private Usuario activar(String codigos) {
        assertThat(usuarios.activarTotpPendiente(id, "pendiente-fict", Constants.METODO_2FA_TOTP, codigos,
            "123456", LocalDateTime.now(Constants.ZONA_CR))).isEqualTo(1);
        Usuario tras = usuarios.findById(id).orElseThrow();
        assertThat(tras.getTwoFactorSecret()).isEqualTo("pendiente-fict");
        assertThat(tras.getTwoFactorPendingSecret()).isNull();
        return tras;
    }

    @Test
    @DisplayName("sin códigos nuevos (null): activa y conserva los de la fila")
    void sinCodigosNuevos_conservaLosDeLaFila() {
        assertThat(activar(null).getRecoveryCodes()).isEqualTo(CODIGOS);
    }

    @Test
    @DisplayName("con códigos nuevos: los reemplaza")
    void conCodigosNuevos_losReemplaza() {
        assertThat(activar("[\"c\"]").getRecoveryCodes()).isEqualTo("[\"c\"]");
    }
}
