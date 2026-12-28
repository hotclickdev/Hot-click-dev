package com.hotclick.service.analytics;

import com.hotclick.dto.EmbudoRegistroRequest;
import com.hotclick.model.EmbudoSesion;
import com.hotclick.repository.CarritoAbandonadoRepository;
import com.hotclick.repository.EmbudoSesionRepository;
import com.hotclick.repository.PedidoRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.PostgreSQLDialect;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.support.PersistenceExceptionTranslationInterceptor;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Dos avisos simultáneos de la misma visita: el segundo INSERT choca con la clave única
 * (V150) y se reintenta leyendo la fila ganadora en una transacción nueva (registrar no
 * es transaccional: Postgres ya dio por fallida la transacción del INSERT que chocó).
 * Sobre una fila existente la actualización va con SELECT ... FOR UPDATE dentro de una
 * transacción: el paso nunca retrocede y ninguna llamada lanza error.
 */
@DisplayName("Embudo: dos avisos simultáneos de la misma visita — una fila, el paso más avanzado, sin error")
class EmbudoSesionConcurrenteTest {

    private static final String CLAVE = "22222222-2222-4222-8222-222222222222";

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("con repositorio simulado")
    class ConRepositorioSimulado {

        @Mock EmbudoSesionRepository embudoRepo;
        @Mock PedidoRepository pedidoRepo;
        @Mock CarritoAbandonadoRepository carritoRepo;

        private EmbudoSesionService service;

        @BeforeEach
        void setUp() {
            service = new EmbudoSesionService(embudoRepo, pedidoRepo, carritoRepo,
                mock(PlatformTransactionManager.class));
        }

        @Test
        @DisplayName("el aviso que choca al crear relee la fila ganadora y avanza el paso")
        void elQueChocaAvanza() {
            EmbudoSesion ganadora = fila(1L, EmbudoPasos.VISITA, null);
            when(embudoRepo.findBySessionKey(CLAVE))
                .thenReturn(Optional.empty());                      // el aviso perdedor no la vio aún
            when(embudoRepo.bloquearPorSessionKey(CLAVE))
                .thenReturn(Optional.of(ganadora));                 // el reintento sí la lee bloqueada
            when(embudoRepo.save(any(EmbudoSesion.class)))
                .thenThrow(new DataIntegrityViolationExceptionChoque())
                .thenAnswer(inv -> inv.getArgument(0));

            service.registrar(new EmbudoRegistroRequest(CLAVE, EmbudoPasos.CARRITO, null, 5000));

            ArgumentCaptor<EmbudoSesion> captor = ArgumentCaptor.forClass(EmbudoSesion.class);
            verify(embudoRepo, times(2)).save(captor.capture());
            assertThat(captor.getAllValues().get(0).getId()).as("el INSERT que chocó era nuevo").isNull();
            assertThat(captor.getAllValues().get(1)).as("el reintento actualiza la fila ganadora").isSameAs(ganadora);
            assertThat(ganadora.getPaso()).isEqualTo(EmbudoPasos.CARRITO);
            assertThat(ganadora.getMontoCarrito()).isEqualTo(5000);
        }

        @Test
        @DisplayName("el aviso que choca no retrocede el paso ni vuelve a fallar")
        void elQueChocaNoRetrocede() {
            EmbudoSesion ganadora = fila(1L, EmbudoPasos.CARRITO, null);
            when(embudoRepo.findBySessionKey(CLAVE)).thenReturn(Optional.empty());
            when(embudoRepo.bloquearPorSessionKey(CLAVE)).thenReturn(Optional.of(ganadora));
            when(embudoRepo.save(any(EmbudoSesion.class)))
                .thenThrow(new DataIntegrityViolationExceptionChoque());

            service.registrar(new EmbudoRegistroRequest(CLAVE, EmbudoPasos.VISITA, EmbudoPasos.BUSQUEDA_VACIA, null));

            verify(embudoRepo, times(1)).save(any(EmbudoSesion.class)); // el reintento no vuelve a guardar
            assertThat(ganadora.getPaso()).isEqualTo(EmbudoPasos.CARRITO);
            assertThat(ganadora.getMotivo()).isNull();
        }

        private static EmbudoSesion fila(Long id, String paso, String motivo) {
            EmbudoSesion sesion = new EmbudoSesion();
            sesion.setId(id);
            sesion.setSessionKey(CLAVE);
            sesion.setPaso(paso);
            sesion.setMotivo(motivo);
            return sesion;
        }

        /** Choca con session_key UNIQUE de V150, como el choque real de Postgres. */
        private static final class DataIntegrityViolationExceptionChoque
                extends org.springframework.dao.DataIntegrityViolationException {
            DataIntegrityViolationExceptionChoque() {
                super("hot_click_embudo_sesion_tb_session_key_key");
            }
        }
    }

    @Nested
    @DisplayName("con Postgres real (Testcontainers)")
    class ConPostgresReal {

        private static PostgreSQLContainer<?> pg;
        private static JdbcTemplate jdbc;
        private static EntityManagerFactory emf;
        private static EmbudoSesionRepository realRepo;
        private static EmbudoSesionService service;

        @BeforeAll
        static void arrancar() throws Exception {
            boolean docker = DockerClientFactory.instance().isDockerAvailable();
            if (!docker && "true".equalsIgnoreCase(System.getenv("CI"))) {
                throw new IllegalStateException("CI sin Docker: EmbudoSesionConcurrenteTest no puede correr");
            }
            assumeTrue(docker, "Docker no disponible: embudo sobre Postgres real no corrido");
            pg = new PostgreSQLContainer<>(DockerImageName.parse("postgres:18-alpine").asCompatibleSubstituteFor("postgres"));
            pg.start();
            jdbc = new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword()));
            // La tabla real de V150, con session_key UNIQUE: es la que produce el choque.
            jdbc.execute(new ClassPathResource("db/migration/V150__embudo_sesion.sql")
                .getContentAsString(StandardCharsets.UTF_8));

            Map<String, Object> props = new HashMap<>();
            props.put(AvailableSettings.DRIVER, "org.postgresql.Driver");
            props.put(AvailableSettings.URL, pg.getJdbcUrl());
            props.put(AvailableSettings.USER, pg.getUsername());
            props.put(AvailableSettings.PASS, pg.getPassword());
            props.put(AvailableSettings.DIALECT, PostgreSQLDialect.class.getName());
            StandardServiceRegistry registry = new StandardServiceRegistryBuilder().applySettings(props).build();
            try {
                emf = new MetadataSources(registry).addAnnotatedClass(EmbudoSesion.class)
                    .buildMetadata().buildSessionFactory();
            } catch (RuntimeException e) {
                StandardServiceRegistryBuilder.destroy(registry);
                throw e;
            }
            EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(emf);
            JpaRepositoryFactory factory = new JpaRepositoryFactory(em);
            // Igual que en producción: cada método del repositorio abre su propia transacción (@Transactional)
            // y traduce las violaciones de la BD a DataAccessException (DataIntegrityViolationException).
            factory.addRepositoryProxyPostProcessor((proxy, info) -> {
                proxy.addAdvice(new PersistenceExceptionTranslationInterceptor(new HibernateJpaDialect()));
                proxy.addAdvice(new TransactionInterceptor(
                    new JpaTransactionManager(emf), new AnnotationTransactionAttributeSource()));
            });
            realRepo = factory.getRepository(EmbudoSesionRepository.class);
            service = new EmbudoSesionService(realRepo,
                mock(PedidoRepository.class), mock(CarritoAbandonadoRepository.class),
                new JpaTransactionManager(emf));
        }

        @AfterAll
        static void parar() {
            if (emf != null) emf.close();
            if (pg != null) pg.stop();
        }

        @BeforeEach
        void limpiar() {
            jdbc.execute("TRUNCATE hot_click_embudo_sesion_tb RESTART IDENTITY");
        }

        @Test
        @DisplayName("el INSERT que choca con la clave única se relee en transacción nueva y avanza el paso")
        void choqueAlCrearAvanzaElPaso() {
            creada(EmbudoPasos.VISITA, null, 1000);
            EmbudoSesionRepository flaky = mock(EmbudoSesionRepository.class, delegatesTo(realRepo));
            when(flaky.findBySessionKey(CLAVE))
                .thenReturn(Optional.empty())                      // simula el aviso que perdió la carrera
                .thenAnswer(inv -> realRepo.findBySessionKey(CLAVE));

            conRepo(flaky).registrar(new EmbudoRegistroRequest(CLAVE, EmbudoPasos.CARRITO, null, 5000));

            assertThat(cuentaFilas()).isEqualTo(1);
            Map<String, Object> fila = jdbc.queryForMap("SELECT paso, monto_carrito FROM hot_click_embudo_sesion_tb");
            assertThat(fila.get("paso")).isEqualTo(EmbudoPasos.CARRITO);
            assertThat(fila.get("monto_carrito")).isEqualTo(5000);
        }

        @Test
        @DisplayName("el INSERT que choca no retrocede el paso ya guardado")
        void choqueAlCrearNoRetrocede() {
            creada(EmbudoPasos.CARRITO, null, null);
            EmbudoSesionRepository flaky = mock(EmbudoSesionRepository.class, delegatesTo(realRepo));
            when(flaky.findBySessionKey(CLAVE))
                .thenReturn(Optional.empty())
                .thenAnswer(inv -> realRepo.findBySessionKey(CLAVE));

            conRepo(flaky).registrar(new EmbudoRegistroRequest(CLAVE, EmbudoPasos.VISITA, EmbudoPasos.BUSQUEDA_VACIA, null));

            assertThat(cuentaFilas()).isEqualTo(1);
            Map<String, Object> fila = jdbc.queryForMap("SELECT paso, motivo FROM hot_click_embudo_sesion_tb");
            assertThat(fila.get("paso")).isEqualTo(EmbudoPasos.CARRITO);
            assertThat(fila.get("motivo")).isNull();
        }

        @Test
        @DisplayName("8 avisos a la vez con pasos mezclados: una fila, el paso más avanzado y ninguno lanza error")
        void carrera() throws Exception {
            ExecutorService ex = Executors.newFixedThreadPool(8);
            try {
                String[] pasos = { EmbudoPasos.VISITA, EmbudoPasos.PRODUCTO, EmbudoPasos.CARRITO,
                    EmbudoPasos.CHECKOUT, EmbudoPasos.PAGO_INTENTO, EmbudoPasos.VISITA,
                    EmbudoPasos.CHECKOUT, EmbudoPasos.CARRITO };
                for (int ronda = 0; ronda < 3; ronda++) {
                    String clave = UUID.randomUUID().toString();
                    // Primera tanda: los 8 crean/actualizan la misma fila en carrera.
                    disparar(ex, clave, pasos);
                    // Segunda tanda sobre la fila ya existente: mezcla pasos de nuevo.
                    disparar(ex, clave, invertir(pasos));
                    Long filas = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM hot_click_embudo_sesion_tb WHERE session_key = ?", Long.class, clave);
                    assertThat(filas).as("clave " + clave + " en la ronda " + ronda).isEqualTo(1);
                    String paso = jdbc.queryForObject(
                        "SELECT paso FROM hot_click_embudo_sesion_tb WHERE session_key = ?", String.class, clave);
                    assertThat(paso).as("clave " + clave + " en la ronda " + ronda)
                        .isEqualTo(EmbudoPasos.PAGO_INTENTO);
                }
            } finally {
                ex.shutdownNow();
            }
        }

        /** Lanza los avisos en paralelo, uno por paso, todos a la vez sobre la misma clave. */
        private void disparar(ExecutorService ex, String clave, String[] pasos) throws Exception {
            CountDownLatch salida = new CountDownLatch(1);
            var tareas = new java.util.ArrayList<Callable<Boolean>>();
            for (String paso : pasos) {
                tareas.add(() -> {
                    salida.await();
                    service.registrar(new EmbudoRegistroRequest(clave, paso, null, null));
                    return true;
                });
            }
            var futures = tareas.stream().map(ex::submit).toList();
            salida.countDown();
            for (Future<Boolean> f : futures) f.get(); // si alguno tira, la prueba falla
        }

        private static String[] invertir(String[] pasos) {
            var invertido = new String[pasos.length];
            for (int i = 0; i < pasos.length; i++) invertido[i] = pasos[pasos.length - 1 - i];
            return invertido;
        }

        private EmbudoSesion creada(String paso, String motivo, Integer monto) {
            EmbudoSesion sesion = new EmbudoSesion();
            sesion.setSessionKey(CLAVE);
            sesion.setPaso(paso);
            sesion.setMotivo(motivo);
            sesion.setMontoCarrito(monto);
            sesion.setActualizadoEn(LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR));
            return realRepo.save(sesion);
        }

        /** Servicio con el repositorio dado; los otros dos no participan en el registro del embudo. */
        private static EmbudoSesionService conRepo(EmbudoSesionRepository repo) {
            return new EmbudoSesionService(repo,
                mock(com.hotclick.repository.PedidoRepository.class),
                mock(com.hotclick.repository.CarritoAbandonadoRepository.class),
                new JpaTransactionManager(emf));
        }

        private long cuentaFilas() {
            Long n = jdbc.queryForObject("SELECT COUNT(*) FROM hot_click_embudo_sesion_tb WHERE session_key = ?",
                Long.class, CLAVE);
            return n == null ? 0 : n;
        }
    }
}
