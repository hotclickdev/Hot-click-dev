package com.hotclick.monitoreo;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Vigía del pool | WARN solo si hay peticiones esperando en dos lecturas seguidas")
class PoolConexionesVigiaTest {

    private HikariPoolMXBean pool;
    private ThreadPoolTaskExecutor executor;
    private PoolConexionesVigia vigia;
    private Logger logger;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void armar() throws SQLException {
        pool = mock(HikariPoolMXBean.class);
        HikariDataSource hikari = mock(HikariDataSource.class);
        when(hikari.getHikariPoolMXBean()).thenReturn(pool);
        DataSource ds = mock(DataSource.class);
        when(ds.unwrap(HikariDataSource.class)).thenReturn(hikari);
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setThreadNamePrefix("vigia-test-");
        executor.initialize();
        vigia = new PoolConexionesVigia(ds, executor);
        logger = (Logger) LoggerFactory.getLogger(PoolConexionesVigia.class);
        logger.setLevel(Level.DEBUG);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void cerrar() {
        logger.detachAppender(logs);
        logger.setLevel(null);
        executor.shutdown();
    }

    private List<ILoggingEvent> advertencias() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    }

    private List<ILoggingEvent> debugs() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.DEBUG).toList();
    }

    private List<ILoggingEvent> errores() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
    }

    @Test
    @DisplayName("Lectura normal (sin esperas): solo DEBUG con números, sin WARN ni ERROR")
    void normal() {
        when(pool.getActiveConnections()).thenReturn(3);
        when(pool.getIdleConnections()).thenReturn(2);
        when(pool.getThreadsAwaitingConnection()).thenReturn(0);

        vigia.vigiar();

        assertThat(advertencias()).isEmpty();
        assertThat(errores()).isEmpty();
        assertThat(debugs()).hasSize(1);
        String msg = debugs().get(0).getFormattedMessage();
        assertThat(msg).contains("activas=3").contains("libres=2").contains("esperando=0")
            .contains("hilos=0").contains("cola=0");
    }

    @Test
    @DisplayName("Una espera aislada (una sola lectura): no avisa, queda en DEBUG")
    void unaEsperaAisladaNoAvisa() {
        when(pool.getThreadsAwaitingConnection()).thenReturn(2);

        vigia.vigiar();

        assertThat(advertencias()).isEmpty();
        assertThat(errores()).isEmpty();
        assertThat(debugs()).hasSize(1);
        assertThat(debugs().get(0).getFormattedMessage()).contains("esperando=2");
    }

    @Test
    @DisplayName("Dos lecturas seguidas con esperas: un WARN con números (la primera queda en DEBUG)")
    void dosEsperasSeguidasAvisan() {
        when(pool.getThreadsAwaitingConnection()).thenReturn(1);
        vigia.vigiar();
        assertThat(advertencias()).isEmpty();

        when(pool.getThreadsAwaitingConnection()).thenReturn(3);
        when(pool.getActiveConnections()).thenReturn(10);
        vigia.vigiar();

        assertThat(advertencias()).hasSize(1);
        assertThat(errores()).isEmpty();
        String msg = advertencias().get(0).getFormattedMessage();
        assertThat(msg).contains("activas=10").contains("libres=0").contains("esperando=3")
            .contains("hilos=0").contains("cola=0");
    }

    @Test
    @DisplayName("DataSource que no es Hikari (unwrap falla): no hace nada, no lanza y no registra")
    void dataSourceQueNoEsHikari() throws SQLException {
        DataSource dsAjeno = mock(DataSource.class);
        when(dsAjeno.unwrap(HikariDataSource.class)).thenThrow(new SQLException("no es Hikari"));
        PoolConexionesVigia vigiaAjeno = new PoolConexionesVigia(dsAjeno, executor);

        assertThatCode(vigiaAjeno::vigiar).doesNotThrowAnyException();

        assertThat(logs.list).isEmpty();
    }
}
