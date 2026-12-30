package com.hotclick.model;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Con {@code ddl-auto=update} (perfil dev) Hibernate no debe intentar ningun ALTER sobre
 * {@code hot_click_config_fiscal_tb} cuando la tabla ya existe con la forma que dejan V244, V245, V262, V263 y V300.
 * El esquema se crea a mano (copia fiel de las migraciones) en una H2 en modo PostgreSQL y se pide a Hibernate
 * el script de actualizacion sin ejecutarlo.
 */
class ConfigFiscalEsquemaAlineadoTest {

    @Test
    void update_no_genera_alter_sobre_config_fiscal_ya_migrada() throws Exception {
        String url = "jdbc:h2:mem:cfg" + UUID.randomUUID().toString().replace("-", "") + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        File script = Files.createTempFile("cfg-update", ".sql").toFile();
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
            .applySetting("jakarta.persistence.schema-generation.database.action", "none")
            .applySetting("jakarta.persistence.schema-generation.scripts.action", "update")
            .applySetting("jakarta.persistence.schema-generation.scripts.create-target", script.getAbsolutePath())
            .applySetting("hibernate.connection.url", url)
            .applySetting("hibernate.connection.driver_class", "org.h2.Driver")
            .applySetting("hibernate.dialect", "org.hibernate.dialect.H2Dialect")
            .applySetting("hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl")
            .build();
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(url);
             java.sql.Statement st = c.createStatement()) {
            st.execute("CREATE TABLE hot_click_config_fiscal_tb ("
                + "id BIGINT PRIMARY KEY,"
                + "regimen_hotclick VARCHAR(20) NOT NULL,"
                + "extra_no_inscrito_pct NUMERIC(5,2) NOT NULL,"
                + "dias_enviar_factura INTEGER NOT NULL,"
                + "onvo_pago_minimo_crc INTEGER NOT NULL,"
                + "onvo_costo_pago_crc INTEGER NOT NULL,"
                + "salario_base_crc INTEGER NOT NULL DEFAULT 462200 CHECK (salario_base_crc BETWEEN 100000 AND 5000000),"
                + "tope_ia_mes_usd NUMERIC(8,2) NOT NULL DEFAULT 20.00 CHECK (tope_ia_mes_usd BETWEEN 0 AND 10000),"
                + "limite_preguntas_dia INTEGER NOT NULL DEFAULT 30 CHECK (limite_preguntas_dia BETWEEN 1 AND 500),"
                + "hacienda_mensaje_receptor_habilitado BOOLEAN NOT NULL DEFAULT FALSE,"
                + "tolerancia_factura_negocio_crc INTEGER NOT NULL DEFAULT 1,"
                + "base_factura_negocio VARCHAR(10) NOT NULL DEFAULT 'NETO',"
                + "onvo_cobro_a_nombre_negocio BOOLEAN NOT NULL DEFAULT FALSE,"
                + "onvo_enlaces_pago BOOLEAN NOT NULL DEFAULT FALSE,"
                + "factura_recargo_enabled BOOLEAN NOT NULL DEFAULT FALSE,"
                + "suscripcion_emprendedor_enabled BOOLEAN NOT NULL DEFAULT FALSE,"
                + "suscripcion_emprendedor_monto_crc INTEGER NOT NULL DEFAULT 5000,"
                + "suscripcion_emprendedor_dias_gracia INTEGER NOT NULL DEFAULT 30,"
                + "suscripcion_emprendedor_dias_gratis INTEGER NOT NULL DEFAULT 10,"
                + "suscripcion_emprendedor_exigir_pago BOOLEAN NOT NULL DEFAULT FALSE,"
                + "suscripcion_emprendedor_aviso_previo_dias INTEGER NOT NULL DEFAULT 30,"
                + "suscripcion_emprendedor_encendido_desde DATE)");
        }
        try {
            new MetadataSources(registry).addAnnotatedClass(ConfigFiscal.class).buildMetadata()
                .buildSessionFactory().close();
            String sql = Files.readString(script.toPath());
            assertEquals("", sql.replaceAll("\s+", " ").trim(), "Hibernate genero DDL sobre una tabla ya migrada: " + sql);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
            script.delete();
        }
    }

    @Test
    void update_no_genera_alter_sobre_factura_negocio_ya_migrada() throws Exception {
        String url = "jdbc:h2:mem:fn" + UUID.randomUUID().toString().replace("-", "") + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        File script = Files.createTempFile("fn-update", ".sql").toFile();
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
            .applySetting("jakarta.persistence.schema-generation.database.action", "none")
            .applySetting("jakarta.persistence.schema-generation.scripts.action", "update")
            .applySetting("jakarta.persistence.schema-generation.scripts.create-target", script.getAbsolutePath())
            .applySetting("hibernate.connection.url", url)
            .applySetting("hibernate.connection.driver_class", "org.h2.Driver")
            .applySetting("hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl")
            .build();
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(url);
             java.sql.Statement st = c.createStatement()) {
            st.execute("CREATE TABLE hot_click_factura_negocio_tb ("
                + "id_factura_negocio BIGSERIAL PRIMARY KEY, fk_id_empresa BIGINT NOT NULL, periodo_desde DATE NOT NULL,"
                + "periodo_hasta DATE NOT NULL, monto_crc BIGINT NOT NULL DEFAULT 0, fecha_limite DATE NOT NULL,"
                + "estado VARCHAR(15) NOT NULL, clave_xml VARCHAR(50), cedula_emisor VARCHAR(12), total_factura_crc BIGINT,"
                + "total_iva_crc BIGINT, xml_path VARCHAR(500), mensaje_validacion VARCHAR(2000),"
                + "revisada BOOLEAN NOT NULL DEFAULT FALSE, revisada_por BIGINT, fecha_revision TIMESTAMP,"
                + "fecha_recibida TIMESTAMP, desglose_json TEXT, ultimo_recordatorio TIMESTAMP,"
                + "recordatorios INTEGER NOT NULL DEFAULT 0, mensaje_receptor_estado VARCHAR(30),"
                + "mensaje_receptor_detalle VARCHAR(500), mensaje_receptor_fecha TIMESTAMP,"
                + "fecha_limite_mensaje_receptor DATE, xml_respuesta_path VARCHAR(500), respuesta_hacienda_estado VARCHAR(20),"
                + "fecha_creacion TIMESTAMP NOT NULL, fecha_actualizacion TIMESTAMP NOT NULL,"
                + "cedula_fiscal_esperada VARCHAR(12), version BIGINT NOT NULL DEFAULT 0)");
            st.execute("CREATE UNIQUE INDEX uq_factura_negocio_empresa_periodo ON hot_click_factura_negocio_tb "
                + "(fk_id_empresa, periodo_desde, periodo_hasta)");
            st.execute("CREATE UNIQUE INDEX uq_factura_negocio_clave ON hot_click_factura_negocio_tb (clave_xml)");
            st.execute("CREATE INDEX idx_factura_negocio_estado_limite ON hot_click_factura_negocio_tb (estado, fecha_limite)");
        }
        try {
            new MetadataSources(registry).addAnnotatedClass(FacturaNegocio.class).buildMetadata()
                .buildSessionFactory().close();
            String sql = Files.readString(script.toPath());
            assertEquals("", sql.replaceAll("\s+", " ").trim(), "Hibernate genero DDL sobre una tabla ya migrada: " + sql);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
            script.delete();
        }
    }
}
