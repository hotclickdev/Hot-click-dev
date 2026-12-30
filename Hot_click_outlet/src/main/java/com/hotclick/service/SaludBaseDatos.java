package com.hotclick.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Pregunta a la base si responde, para el monitoreo externo.
 * <p>La ruta que lo usa es pública: la respuesta se guarda unos segundos y solo un hilo consulta a la vez,
 * para que nadie pueda ocupar las conexiones del pool repitiendo la llamada.
 */
@Service
public class SaludBaseDatos {

    private static final Logger log = LoggerFactory.getLogger(SaludBaseDatos.class);
    private static final long VIGENCIA_MS = 10_000;
    private static final int ESPERA_SEGUNDOS = 2;

    private final DataSource dataSource;
    private final Clock reloj;
    private final ReentrantLock consultando = new ReentrantLock();

    private final AtomicReference<Lectura> ultima = new AtomicReference<>();

    private record Lectura(boolean responde, long momento) {}

    @Autowired
    public SaludBaseDatos(DataSource dataSource) {
        this(dataSource, Clock.systemUTC());
    }

    SaludBaseDatos(DataSource dataSource, Clock reloj) {
        this.dataSource = dataSource;
        this.reloj = reloj;
    }

    public boolean responde() {
        Lectura previa = ultima.get();
        if (previa != null && reloj.millis() - previa.momento() < VIGENCIA_MS) return previa.responde();
        // Con una lectura anterior no se espera al hilo que está consultando; sin ninguna, sí.
        if (previa == null) consultando.lock();
        else if (!consultando.tryLock()) return previa.responde();
        try {
            Lectura reciente = ultima.get();
            if (reciente != null && reloj.millis() - reciente.momento() < VIGENCIA_MS) return reciente.responde();
            boolean responde = consultar();
            ultima.set(new Lectura(responde, reloj.millis()));
            return responde;
        } finally {
            consultando.unlock();
        }
    }

    private boolean consultar() {
        try (Connection conexion = dataSource.getConnection()) {
            return conexion.isValid(ESPERA_SEGUNDOS);
        } catch (SQLException | RuntimeException e) {
            // Solo la clase: el mensaje del driver puede traer host o usuario.
            log.warn("La base de datos no responde: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
