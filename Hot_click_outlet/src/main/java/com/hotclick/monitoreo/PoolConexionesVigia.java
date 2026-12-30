package com.hotclick.monitoreo;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.concurrent.Executor;

/**
 * Vigía del pool de conexiones (HikariCP): cada minuto anota en DEBUG el estado del pool y del
 * executor async, y avisa en WARN solo si hay peticiones esperando una conexión en dos lecturas
 * seguidas (una espera aislada es ruido normal). El mensaje lleva solo números: nunca direcciones
 * de la base de datos ni usuarios.
 *
 * <p>Si el DataSource no es Hikari (se prueba con {@code unwrap}), el pool aún no arrancó o falta
 * {@code taskExecutor}, no hace nada y no lanza errores: el aviso es de mejor esfuerzo.
 */
@Component
public class PoolConexionesVigia {

    private static final Logger log = LoggerFactory.getLogger(PoolConexionesVigia.class);

    private final DataSource dataSource;
    private final ThreadPoolTaskExecutor taskExecutor;
    /** Lectura anterior con peticiones esperando: el WARN exige dos lecturas seguidas. */
    private boolean esperandoAntes;

    @Autowired
    public PoolConexionesVigia(DataSource dataSource,
                               @Qualifier("taskExecutor") ObjectProvider<Executor> taskExecutor) {
        this(dataSource, executorDe(taskExecutor));
    }

    PoolConexionesVigia(DataSource dataSource, ThreadPoolTaskExecutor taskExecutor) {
        this.dataSource = dataSource;
        this.taskExecutor = taskExecutor;
    }

    /** Bean opcional: si falta, o no es un ThreadPoolTaskExecutor, el vigía no hace nada. */
    private static ThreadPoolTaskExecutor executorDe(ObjectProvider<Executor> proveedor) {
        Executor executor = proveedor == null ? null : proveedor.getIfAvailable();
        return executor instanceof ThreadPoolTaskExecutor tpe ? tpe : null;
    }

    /** Entrada programada: ShedLock solo envuelve métodos void (QA5-SL-01). */
    @Scheduled(fixedDelay = 60000)
    @SchedulerLock(name = "pool_conexiones_vigia", lockAtMostFor = "PT50S", lockAtLeastFor = "PT30S")
    public void vigiar() {
        try {
            HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
            if (hikari == null) return;
            HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
            if (pool == null) return;
            if (taskExecutor == null) return;
            int esperando = pool.getThreadsAwaitingConnection();
            boolean esperandoAhora = esperando > 0;
            if (esperandoAhora && esperandoAntes) {
                log.warn("[vigia-pool] Peticiones esperando una conexión en dos lecturas seguidas: "
                        + "activas={} libres={} esperando={} hilos={} cola={}",
                    pool.getActiveConnections(), pool.getIdleConnections(), esperando,
                    taskExecutor.getActiveCount(), taskExecutor.getThreadPoolExecutor().getQueue().size());
            } else {
                log.debug("[vigia-pool] activas={} libres={} esperando={} hilos={} cola={}",
                    pool.getActiveConnections(), pool.getIdleConnections(), esperando,
                    taskExecutor.getActiveCount(), taskExecutor.getThreadPoolExecutor().getQueue().size());
            }
            esperandoAntes = esperandoAhora;
        } catch (SQLException | RuntimeException e) {
            // DataSource que no es Hikari, pool sin arrancar o lectura fallida: no hace nada y no lanza.
        }
    }
}
