package com.hotclick.service.payment;

import com.hotclick.exception.CheckoutOcupadoException;
import com.hotclick.service.suscripcion.LockTimeoutPorFila;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * CONC-01 (contención rápida): el checkout reserva stock con {@code SELECT ... FOR UPDATE} y, DENTRO de la misma
 * transacción, habla con la pasarela (ONVO). Con ONVO lento cada compra retiene una de las conexiones del pool y los
 * locks de los productos durante toda la espera. Dos topes, sin cambiar el flujo ni los importes:
 * <ol>
 *   <li><b>Cupos de compras simultáneas con la pasarela</b> ({@code hotclick.checkout.proveedor.max-concurrentes},
 *       por defecto 5 de las 10 conexiones). El cupo se toma ANTES de abrir la transacción: quien espera no tiene
 *       conexión ni locks. Espera corta ({@code espera-max-ms}); si no hay cupo, {@link CheckoutOcupadoException}
 *       (503 "ocupado, reintenta"). {@code max-concurrentes <= 0} = sin tope (comportamiento anterior).</li>
 *   <li><b>Tope de espera de locks</b> ({@code hotclick.checkout.lock-timeout-ms}, por defecto 4000): al abrir la
 *       transacción se hace {@code SET LOCAL lock_timeout} (mismo patrón de {@link LockTimeoutPorFila}; solo vale para
 *       esa transacción, compatible con PgBouncer en modo transacción). Si vence (o hay deadlock),
 *       {@link CheckoutOcupadoException} (409 "intenta de nuevo") en vez de un 500. {@code <= 0} = sin tope.</li>
 * </ol>
 * Si quien llama ya tiene una transacción abierta (encargos, Telegram) la compra se une a ella como antes: no se
 * cambia el {@code lock_timeout} de esa transacción ajena; el cupo sí se toma. No es reentrante: el cupo vale por
 * llamada y no hay checkouts anidados.
 */
@Component
public class CheckoutContencion {

    private static final Logger log = LoggerFactory.getLogger(CheckoutContencion.class);

    /** SQLSTATE de Postgres: lock_not_available (lock_timeout vencido) y deadlock_detected. */
    private static final String SQLSTATE_LOCK_NO_DISPONIBLE = "55P03";
    private static final String SQLSTATE_DEADLOCK = "40P01";
    private static final int MAX_PROFUNDIDAD_CAUSAS = 10;
    private static final long AVISO_CADA_NS = TimeUnit.SECONDS.toNanos(10);

    private final int maxConcurrentes;
    private final long esperaMaxMs;
    private final int lockTimeoutMs;
    private final Semaphore permisos;
    private final TransactionTemplate plantilla;
    private final LockTimeoutPorFila lockTimeout;
    private final Counter permisoUsado;
    private final Counter permisoRechazado;
    private final Counter locksVencidos;
    private final Timer espera;
    /** Un aviso por ventana: en un incidente cada rechazo escribiría una línea; el contador ya lleva la cuenta exacta. */
    private final java.util.concurrent.atomic.AtomicLong ultimoAvisoNs = new java.util.concurrent.atomic.AtomicLong(System.nanoTime() - AVISO_CADA_NS);

    public CheckoutContencion(PlatformTransactionManager txManager,
                              LockTimeoutPorFila lockTimeout,
                              MeterRegistry registry,
                              @Value("${hotclick.checkout.proveedor.max-concurrentes:5}") int maxConcurrentes,
                              @Value("${hotclick.checkout.proveedor.espera-max-ms:2000}") long esperaMaxMs,
                              @Value("${hotclick.checkout.lock-timeout-ms:4000}") int lockTimeoutMs) {
        this.plantilla = new TransactionTemplate(txManager);
        this.lockTimeout = lockTimeout;
        this.maxConcurrentes = maxConcurrentes;
        this.esperaMaxMs = Math.max(0, esperaMaxMs);
        this.lockTimeoutMs = lockTimeoutMs;
        this.permisos = maxConcurrentes > 0 ? new Semaphore(maxConcurrentes, true) : null;
        this.permisoUsado = Counter.builder("hotclick.checkout.proveedor.permisos")
            .tag("resultado", "usado").register(registry);
        this.permisoRechazado = Counter.builder("hotclick.checkout.proveedor.permisos")
            .tag("resultado", "rechazado").register(registry);
        this.locksVencidos = Counter.builder("hotclick.checkout.locks.vencidos").register(registry);
        this.espera = Timer.builder("hotclick.checkout.proveedor.espera").register(registry);
        if (permisos != null) {
            Gauge.builder("hotclick.checkout.proveedor.en_uso", permisos, s -> this.maxConcurrentes - s.availablePermits())
                .register(registry);
        }
        log.info("[checkout] contención: cupos con la pasarela={} espera-max-ms={} lock-timeout-ms={}",
            maxConcurrentes > 0 ? String.valueOf(maxConcurrentes) : "sin tope", this.esperaMaxMs, lockTimeoutMs);
    }

    /**
     * Ejecuta la compra completa en UNA transacción.
     *
     * @param llamaAlProveedor true si la compra va a hablar con la pasarela (toma un cupo antes de abrir la transacción)
     * @param compra           cuerpo transaccional de siempre (reserva de stock, pedidos, sesión de pago, pago)
     * @throws CheckoutOcupadoException sin cupo tras la espera corta, o lock vencido / deadlock en la transacción
     */
    public <T> T ejecutar(boolean llamaAlProveedor, Supplier<T> compra) {
        boolean conCupo = llamaAlProveedor && permisos != null;
        if (conCupo) tomarCupo();
        try {
            return enTransaccion(compra);
        } finally {
            if (conCupo) permisos.release();
        }
    }

    private void tomarCupo() {
        long inicio = System.nanoTime();
        boolean obtenido;
        try {
            obtenido = permisos.tryAcquire(esperaMaxMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            obtenido = false;
        }
        // Todo lo que sigue al tryAcquire (métricas, log) va protegido: si algo lanza con el cupo ya tomado, se devuelve
        // aquí mismo porque quien llama aún no entró a su try/finally y el cupo se perdería para siempre.
        try {
            espera.record(System.nanoTime() - inicio, TimeUnit.NANOSECONDS);
            if (!obtenido) {
                permisoRechazado.increment();
                if (toca()) {
                    log.warn("[checkout] sin cupo con la pasarela tras {} ms (en uso {}/{}): se responde 503"
                        + " (aviso como máximo cada 10 s; la métrica lleva la cuenta)",
                        esperaMaxMs, maxConcurrentes - permisos.availablePermits(), maxConcurrentes);
                }
                throw new CheckoutOcupadoException(CheckoutOcupadoException.Causa.PROVEEDOR_OCUPADO, null);
            }
            permisoUsado.increment();
        } catch (RuntimeException | Error e) {
            if (obtenido) permisos.release();
            throw e;
        }
    }

    private <T> T enTransaccion(Supplier<T> compra) {
        try {
            return plantilla.execute(status -> {
                // Solo si esta llamada abre la transacción: la de un llamador ajeno no se toca.
                if (status.isNewTransaction() && lockTimeout != null && lockTimeoutMs > 0) lockTimeout.aplicar(lockTimeoutMs);
                return compra.get();
            });
        } catch (RuntimeException e) {
            if (esBloqueoVencido(e)) {
                locksVencidos.increment();
                if (toca()) {
                    log.warn("[checkout] bloqueo de productos no disponible a tiempo ({}): se responde 409"
                        + " (aviso como máximo cada 10 s; la métrica lleva la cuenta)", e.getClass().getSimpleName());
                }
                throw new CheckoutOcupadoException(CheckoutOcupadoException.Causa.PRODUCTO_EN_USO, e);
            }
            throw e;
        }
    }

    private boolean toca() {
        long ahora = System.nanoTime();
        long previo = ultimoAvisoNs.get();
        return ahora - previo >= AVISO_CADA_NS && ultimoAvisoNs.compareAndSet(previo, ahora);
    }

    /**
     * lock_timeout vencido, deadlock o fallo de bloqueo pesimista, en cualquier nivel de la cadena de causas.
     * Spring/Hibernate lo traducen distinto según dónde ocurra (consulta, flush del commit): se cubren las clases de
     * Spring, de JPA y el SQLSTATE de Postgres (los mismos que traduce el alta ONVO a 409).
     */
    static boolean esBloqueoVencido(Throwable error) {
        Throwable t = error;
        for (int i = 0; t != null && i < MAX_PROFUNDIDAD_CAUSAS; i++, t = t.getCause()) {
            if (t instanceof PessimisticLockingFailureException
                    || t instanceof jakarta.persistence.PessimisticLockException
                    || t instanceof jakarta.persistence.LockTimeoutException) {
                return true;
            }
            if (t instanceof SQLException sql
                    && (SQLSTATE_LOCK_NO_DISPONIBLE.equals(sql.getSQLState()) || SQLSTATE_DEADLOCK.equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }

    /** Solo tests: cupos libres ahora. */
    int cuposLibres() {
        return permisos == null ? Integer.MAX_VALUE : permisos.availablePermits();
    }
}
