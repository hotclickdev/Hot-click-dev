package com.hotclick.service.payment;

import com.hotclick.exception.CheckoutOcupadoException;
import com.hotclick.exception.CheckoutOcupadoException.Causa;
import com.hotclick.service.suscripcion.LockTimeoutPorFila;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CONC-01: contención del checkout. Cupos de compras simultáneas con la pasarela (con ONVO simulado lento) y tope de
 * espera de locks, sin base de datos real (la prueba con Hikari real está en CheckoutContencionIntegracionTest).
 */
@DisplayName("CONC-01 | CheckoutContencion: cupos con la pasarela y tope de espera de locks")
class CheckoutContencionTest {

    private PlatformTransactionManager tm;
    private LockTimeoutPorFila lockTimeout;
    private MeterRegistry registry;

    @BeforeEach
    void armar() {
        tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus(true));
        lockTimeout = mock(LockTimeoutPorFila.class);
        registry = new SimpleMeterRegistry();
    }

    private CheckoutContencion con(int cupos, long esperaMs, int lockMs) {
        return new CheckoutContencion(tm, lockTimeout, registry, cupos, esperaMs, lockMs);
    }

    private double contador(String nombre, String resultado) {
        var b = registry.find(nombre);
        if (resultado != null) b = b.tag("resultado", resultado);
        var c = b.counter();
        return c == null ? 0 : c.count();
    }

    // ---- Cupos con la pasarela (ONVO lento) ----

    @Test
    @DisplayName("10 compras con ONVO lento y 3 cupos: nunca más de 3 en vuelo; las demás reciben 503 'ocupado' tras la espera corta")
    void cuposLimitanComprasSimultaneas() throws Exception {
        CheckoutContencion c = con(3, 250, 0);
        AtomicInteger enVuelo = new AtomicInteger();
        AtomicInteger maxEnVuelo = new AtomicInteger();
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService hilos = Executors.newFixedThreadPool(10);
        try {
            List<Future<Object>> resultados = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                resultados.add(hilos.submit(() -> {
                    salida.await();
                    try {
                        return c.ejecutar(true, () -> {
                            maxEnVuelo.accumulateAndGet(enVuelo.incrementAndGet(), Math::max);
                            try { Thread.sleep(700); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                            enVuelo.decrementAndGet();
                            return "ok";
                        });
                    } catch (CheckoutOcupadoException e) {
                        return e;
                    }
                }));
            }
            salida.countDown();
            int ok = 0;
            int rechazadas = 0;
            for (Future<Object> f : resultados) {
                Object r = f.get(10, TimeUnit.SECONDS);
                if ("ok".equals(r)) ok++;
                else {
                    rechazadas++;
                    assertThat(((CheckoutOcupadoException) r).getCausa()).isEqualTo(Causa.PROVEEDOR_OCUPADO);
                }
            }
            assertThat(maxEnVuelo.get()).as("tope de compras simultáneas con la pasarela").isEqualTo(3);
            assertThat(ok).isEqualTo(3);
            assertThat(rechazadas).isEqualTo(7);
            assertThat(c.cuposLibres()).as("todos los cupos devueltos").isEqualTo(3);
            assertThat(contador("hotclick.checkout.proveedor.permisos", "usado")).isEqualTo(3);
            assertThat(contador("hotclick.checkout.proveedor.permisos", "rechazado")).isEqualTo(7);
            assertThat(registry.find("hotclick.checkout.proveedor.espera").timer().count()).isEqualTo(10);
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    @DisplayName("sin cupo, el rechazo llega a los ~espera-max-ms (no se cuelga) y es CheckoutOcupadoException PROVEEDOR_OCUPADO")
    void rechazoRapido() throws Exception {
        CheckoutContencion c = con(1, 300, 0);
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService hilo = Executors.newSingleThreadExecutor();
        try {
            hilo.submit(() -> c.ejecutar(true, () -> {
                dentro.countDown();
                try { soltar.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return null;
            }));
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();

            long t0 = System.nanoTime();
            assertThatThrownBy(() -> c.ejecutar(true, () -> "no debe correr"))
                .isInstanceOfSatisfying(CheckoutOcupadoException.class, e -> {
                    assertThat(e.getCausa()).isEqualTo(Causa.PROVEEDOR_OCUPADO);
                    assertThat(e.getCodigo()).isEqualTo(CheckoutOcupadoException.CODIGO_PROVEEDOR);
                    assertThat(e.getMessage()).isEqualTo(CheckoutOcupadoException.MENSAJE_PROVEEDOR);
                });
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
            assertThat(ms).isBetween(250L, 2500L);
            verify(tm, org.mockito.Mockito.times(1)).getTransaction(any()); // el rechazado nunca abrió transacción
        } finally {
            soltar.countDown();
            hilo.shutdownNow();
        }
    }

    @Test
    @DisplayName("el cupo se devuelve aunque la compra falle (y el error original sale intacto)")
    void cupoSeLiberaSiFalla() {
        CheckoutContencion c = con(2, 100, 0);
        IllegalStateException origen = new IllegalStateException("producto no disponible");
        assertThatThrownBy(() -> c.ejecutar(true, () -> { throw origen; })).isSameAs(origen);
        assertThat(c.cuposLibres()).isEqualTo(2);
        verify(tm).rollback(any(TransactionStatus.class));
    }

    @Test
    @DisplayName("el efectivo (sin llamar a la pasarela) no consume ni espera cupo")
    void efectivoNoTomaCupo() throws Exception {
        CheckoutContencion c = con(1, 100, 0);
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService hilo = Executors.newSingleThreadExecutor();
        try {
            hilo.submit(() -> c.ejecutar(true, () -> {
                dentro.countDown();
                try { soltar.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return null;
            }));
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(c.cuposLibres()).isZero();
            assertThat(c.ejecutar(false, () -> "efectivo ok")).isEqualTo("efectivo ok");
        } finally {
            soltar.countDown();
            hilo.shutdownNow();
        }
    }

    @Test
    @DisplayName("max-concurrentes = 0 apaga el tope (comportamiento anterior): 20 compras a la vez, ninguna rechazada")
    void sinTopeSiEsCero() throws Exception {
        CheckoutContencion c = con(0, 100, 0);
        CountDownLatch todosDentro = new CountDownLatch(20);
        ExecutorService hilos = Executors.newFixedThreadPool(20);
        try {
            List<Future<String>> fs = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                fs.add(hilos.submit(() -> c.ejecutar(true, () -> {
                    todosDentro.countDown();
                    try { todosDentro.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    return "ok";
                })));
            }
            for (Future<String> f : fs) assertThat(f.get(10, TimeUnit.SECONDS)).isEqualTo("ok");
            assertThat(todosDentro.getCount()).isZero();
        } finally {
            hilos.shutdownNow();
        }
    }

    // ---- Tope de espera de locks ----

    @Test
    @DisplayName("SET LOCAL lock_timeout se aplica al abrir la transacción, ANTES del cuerpo de la compra")
    void lockTimeoutAntesDeLaCompra() {
        CheckoutContencion c = con(5, 100, 4000);
        Runnable cuerpo = mock(Runnable.class);
        c.ejecutar(true, () -> { cuerpo.run(); return null; });
        InOrder orden = inOrder(lockTimeout, cuerpo, tm);
        orden.verify(lockTimeout).aplicar(4000);
        orden.verify(cuerpo).run();
        orden.verify(tm).commit(any());
    }

    @Test
    @DisplayName("si la compra se une a una transacción ajena (encargos, Telegram) no se toca su lock_timeout")
    void noTocaTransaccionAjena() {
        when(tm.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus(false));
        CheckoutContencion c = con(5, 100, 4000);
        c.ejecutar(true, () -> "ok");
        verify(lockTimeout, never()).aplicar(anyInt());
    }

    @Test
    @DisplayName("lock-timeout-ms = 0 apaga el tope de locks")
    void sinLockTimeoutSiEsCero() {
        CheckoutContencion c = con(5, 100, 0);
        c.ejecutar(true, () -> "ok");
        verify(lockTimeout, never()).aplicar(anyInt());
    }

    static Stream<Throwable> bloqueosVencidos() {
        return Stream.of(
            new CannotAcquireLockException("lock_timeout"),
            new PessimisticLockingFailureException("pesimista"),
            new DeadlockLoserDataAccessException("deadlock", new SQLException("deadlock detected", "40P01")),
            new jakarta.persistence.PessimisticLockException("jpa"),
            new jakarta.persistence.LockTimeoutException("jpa timeout"),
            // En el commit/flush Spring lo envuelve: se busca en toda la cadena de causas y en el SQLSTATE.
            new JpaSystemException(new RuntimeException("envoltorio", new SQLException("canceling statement due to lock timeout", "55P03"))),
            new RuntimeException("envoltorio", new CannotAcquireLockException("anidado")));
    }

    @ParameterizedTest
    @MethodSource("bloqueosVencidos")
    @DisplayName("lock vencido o deadlock dentro de la compra → 409 limpio (PRODUCTO_EN_USO), transacción revertida, métrica")
    void bloqueoVencidoEs409(Throwable error) {
        CheckoutContencion c = con(5, 100, 4000);
        assertThatThrownBy(() -> c.ejecutar(true, () -> { throw (RuntimeException) error; }))
            .isInstanceOfSatisfying(CheckoutOcupadoException.class, e -> {
                assertThat(e.getCausa()).isEqualTo(Causa.PRODUCTO_EN_USO);
                assertThat(e.getCodigo()).isEqualTo(CheckoutOcupadoException.CODIGO_PRODUCTO);
                assertThat(e.getCause()).isNotNull();
            });
        verify(tm).rollback(any(TransactionStatus.class));
        assertThat(c.cuposLibres()).isEqualTo(5);
        assertThat(registry.find("hotclick.checkout.locks.vencidos").counter().count()).isEqualTo(1.0);
    }

    static Stream<Throwable> erroresQueNoSonBloqueo() {
        return Stream.of(
            new IllegalArgumentException("carrito vacío"),
            new IllegalStateException("Producto no disponible"),
            new DataIntegrityViolationException("unique", new SQLException("duplicate key", "23505")),
            new ObjectOptimisticLockingFailureException(com.hotclick.model.Producto.class, 1L),
            new RuntimeException("otra cosa"));
    }

    @ParameterizedTest
    @MethodSource("erroresQueNoSonBloqueo")
    @DisplayName("cualquier otro error sale tal cual (no se disfraza de 'ocupado')")
    void otrosErroresNoSeTocan(Throwable error) {
        CheckoutContencion c = con(5, 100, 4000);
        assertThatThrownBy(() -> c.ejecutar(true, () -> { throw (RuntimeException) error; })).isSameAs(error);
        assertThat(registry.find("hotclick.checkout.locks.vencidos").counter().count()).isZero();
    }

    @Test
    @DisplayName("esBloqueoVencido tolera cadenas de causas cíclicas (tope de profundidad)")
    void cadenaCiclicaNoCuelga() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);
        assertThat(CheckoutContencion.esBloqueoVencido(a)).isFalse();
    }

    // ---- Cierre de la revisión de dinero del PR #1029 ----

    /** Registro cuyo contador "usado" lanza: simula un fallo de métricas justo después de tomar el cupo. */
    private static final class RegistroConContadorRoto extends SimpleMeterRegistry {
        @Override
        protected io.micrometer.core.instrument.Counter newCounter(io.micrometer.core.instrument.Meter.Id id) {
            if ("usado".equals(id.getTag("resultado"))) {
                return new io.micrometer.core.instrument.cumulative.CumulativeCounter(id) {
                    @Override public void increment(double amount) { throw new IllegalStateException("métrica rota"); }
                };
            }
            return super.newCounter(id);
        }
    }

    @Test
    @DisplayName("si algo lanza justo después de tomar el cupo (métrica), el cupo se devuelve y la compra no corre")
    void cupoSeDevuelveSiFallaLaMetricaTrasTomarlo() {
        CheckoutContencion c = new CheckoutContencion(tm, lockTimeout, new RegistroConContadorRoto(), 2, 100, 0);
        AtomicInteger corrio = new AtomicInteger();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> c.ejecutar(true, () -> { corrio.incrementAndGet(); return "x"; }))
                .isInstanceOf(IllegalStateException.class).hasMessage("métrica rota");
        }
        assertThat(c.cuposLibres()).as("ningún cupo se perdió en 5 fallos").isEqualTo(2);
        assertThat(corrio.get()).isZero();
    }

    @Test
    @DisplayName("con el cupo ocupado, el rechazo no gasta ni devuelve un cupo ajeno")
    void rechazoNoTocaElCupoDeOtro() throws Exception {
        CheckoutContencion c = con(1, 50, 0);
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService hilo = Executors.newSingleThreadExecutor();
        try {
            Future<String> primera = hilo.submit(() -> c.ejecutar(true, () -> {
                dentro.countDown();
                try { soltar.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return "ok";
            }));
            assertThat(dentro.await(10, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> c.ejecutar(true, () -> "x")).isInstanceOf(CheckoutOcupadoException.class);
            assertThat(c.cuposLibres()).as("el cupo de la primera sigue tomado").isZero();
            soltar.countDown();
            assertThat(primera.get(10, TimeUnit.SECONDS)).isEqualTo("ok");
            assertThat(c.cuposLibres()).isEqualTo(1);
        } finally {
            soltar.countDown();
            hilo.shutdownNow();
        }
    }

    static Stream<Class<?>> serviciosDeCheckout() {
        return Stream.of(com.hotclick.service.PaymentService.class, com.hotclick.service.sinpe.SinpeCheckoutService.class);
    }

    @ParameterizedTest
    @MethodSource("serviciosDeCheckout")
    @DisplayName("la contención es OBLIGATORIA en Spring (sin el bean no arranca) y es quien abre la transacción: checkout no lleva @Transactional")
    void contencionObligatoriaYUnicaTransaccion(Class<?> servicio) throws Exception {
        var campo = servicio.getDeclaredField("contencion");
        var autowired = campo.getAnnotation(org.springframework.beans.factory.annotation.Autowired.class);
        assertThat(autowired).as("@Autowired en %s.contencion", servicio.getSimpleName()).isNotNull();
        assertThat(autowired.required()).as("required=true: sin el bean no se compra sin transacción").isTrue();
        // Con @Transactional además de la plantilla, isNewTransaction() sería false y el SET LOCAL lock_timeout nunca correría.
        var checkout = servicio.getDeclaredMethod("checkout", com.hotclick.dto.PaymentCheckoutRequest.class, String.class);
        assertThat(checkout.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
            .as("%s.checkout sin @Transactional", servicio.getSimpleName()).isFalse();
        assertThat(servicio.isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
            .as("%s sin @Transactional a nivel de clase", servicio.getSimpleName()).isFalse();
    }
}
