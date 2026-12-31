package com.hotclick.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consecutivo fiscal con varios hilos sobre PostgreSQL real ({@code ON CONFLICT} y {@code RETURNING}
 * no corren en H2). Usa el servicio tal cual, envuelto con su {@code @Transactional}, en un esquema propio.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DisplayName("Consecutivo fiscal: varios hilos en PostgreSQL")
class ConsecutivoFiscalConcurrentePostgresTest {

    private static final String SCHEMA = "hc_consecutivo_fiscal_test";
    private static final int HILOS = 16;
    private static final int POR_HILO = 5;

    private JdbcTemplate jdbc;
    private DataSourceTransactionManager txManager;
    private ConsecutivoFiscalService servicio;

    @BeforeEach
    void preparar() {
        String url = System.getenv("HC_PG_TEST_URL");
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(url));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
        DriverManagerDataSource ds = new DriverManagerDataSource(
            url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        jdbc = new JdbcTemplate(ds);
        txManager = new DataSourceTransactionManager(ds);
        // Mismas columnas y llave que V33__facturacion_cr.sql, sin la FK a empresa.
        jdbc.execute("""
            CREATE TABLE hot_click_consecutivo_fiscal_tb (
                fk_id_empresa  BIGINT      NOT NULL,
                tipo           VARCHAR(2)  NOT NULL,
                ultimo_numero  BIGINT      NOT NULL DEFAULT 0,
                PRIMARY KEY (fk_id_empresa, tipo))
            """);
        ProxyFactory fabrica = new ProxyFactory(new ConsecutivoFiscalService(jdbc));
        fabrica.setProxyTargetClass(true);
        fabrica.addAdvice(new TransactionInterceptor(txManager, new AnnotationTransactionAttributeSource()));
        servicio = (ConsecutivoFiscalService) fabrica.getProxy();
    }

    @AfterEach
    void limpiar() {
        jdbc.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Test
    @DisplayName("Desde una numeración vacía: sin repetidos ni saltos, y cada tipo lleva la suya")
    void numerosUnicosYSeguidos() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(HILOS);
        CountDownLatch salida = new CountDownLatch(1);
        List<Long> facturas = new ArrayList<>();
        List<Long> tiquetes = new ArrayList<>();
        try {
            List<Future<List<Long>>> pendientesFactura = new ArrayList<>();
            List<Future<List<Long>>> pendientesTiquete = new ArrayList<>();
            for (int i = 0; i < HILOS; i++) {
                String tipo = i % 2 == 0 ? "01" : "04";
                (i % 2 == 0 ? pendientesFactura : pendientesTiquete).add(pool.submit(() -> {
                    assertThat(salida.await(10, TimeUnit.SECONDS)).as("arranque común").isTrue();
                    List<Long> numeros = new ArrayList<>();
                    for (int n = 0; n < POR_HILO; n++) numeros.add(servicio.siguienteNumero(7L, tipo));
                    return numeros;
                }));
            }
            salida.countDown();
            for (Future<List<Long>> f : pendientesFactura) facturas.addAll(f.get(30, TimeUnit.SECONDS));
            for (Future<List<Long>> f : pendientesTiquete) tiquetes.addAll(f.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        long porTipo = (long) (HILOS / 2) * POR_HILO;
        List<Long> esperados = LongStream.rangeClosed(1, porTipo).boxed().toList();
        assertThat(facturas).containsExactlyInAnyOrderElementsOf(esperados);
        assertThat(tiquetes).containsExactlyInAnyOrderElementsOf(esperados);
    }

    @Test
    @DisplayName("Si la transacción que lo pide se revierte, queda un salto y el número no se repite")
    void reversionDejaSaltoSinRepetir() {
        long[] primero = new long[1];
        new TransactionTemplate(txManager).executeWithoutResult(estado -> {
            primero[0] = servicio.siguienteNumero(7L, "01");
            estado.setRollbackOnly();
        });

        assertThat(primero[0]).isEqualTo(1L);
        assertThat(servicio.siguienteNumero(7L, "01")).isEqualTo(2L);
    }
}
