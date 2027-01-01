package com.hotclick.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.CarritoAbandonado;
import com.hotclick.repository.CarritoAbandonadoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El recordatorio solo sale si el carrito lleva quieto y no fue recuperado: la ventana se mide sobre la
 * última actividad (updatedAt, con createdAt de respaldo), los cambios de estado no pisan un RECUPERADO
 * y el tope de correos no depende de mayúsculas. Consultas reales sobre la base H2 en modo PostgreSQL.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=" + CarritoAbandonadoEstadosTest.URL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("CarritoAbandonado - estados y ventana de recordatorio")
class CarritoAbandonadoEstadosTest {

    static final String URL = "jdbc:h2:mem:carrito_estados;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

    @Autowired CarritoAbandonadoRepository repo;
    @Autowired TestEntityManager em;
    @Autowired JdbcTemplate jdbc;

    private CarritoAbandonadoService service;

    @BeforeEach
    void setUp() {
        service = new CarritoAbandonadoService();
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "repo", repo);
    }

    private Long crearCarrito(String sessionId) {
        CarritoAbandonado c = new CarritoAbandonado();
        c.setSessionId(sessionId);
        c.setItems("[]");
        return repo.saveAndFlush(c).getId();
    }

    private Long crearCarrito(String sessionId, String email) {
        CarritoAbandonado c = new CarritoAbandonado();
        c.setSessionId(sessionId);
        c.setItems("[]");
        c.setEmail(email);
        return repo.saveAndFlush(c).getId();
    }

    private void mover(Long id, LocalDateTime createdAt, LocalDateTime updatedAt) {
        jdbc.update("UPDATE hot_click_carrito_abandonado_tb SET created_at = ?, updated_at = ? WHERE id = ?",
            createdAt, updatedAt, id);
        em.clear();
    }

    private static LocalDateTime hace(int horas) {
        return LocalDateTime.now(Constants.ZONA_CR).minusHours(horas);
    }

    @Test
    @DisplayName("Un carrito modificado hace poco no entra en los pendientes antiguos; el quieto sí")
    void carritoRecienModificadoNoSeConsideraAbandonado() {
        Long quieto = crearCarrito("s-quieto");
        Long activo = crearCarrito("s-activo");
        Long sinUpdatedAt = crearCarrito("s-viejo");
        mover(quieto, hace(30), hace(30));
        mover(activo, hace(30), LocalDateTime.now(Constants.ZONA_CR).minusMinutes(5));
        mover(sinUpdatedAt, hace(30), null);

        List<CarritoAbandonado> pendientes = service.findPendientesAntiguos(24);

        assertThat(pendientes).extracting(CarritoAbandonado::getId)
            .containsExactlyInAnyOrder(quieto, sinUpdatedAt)
            .doesNotContain(activo);
    }

    @Test
    @DisplayName("Un carrito recuperado nunca cambia de estado con email enviado ni vencido")
    void recuperadoNoCambiaDeEstado() {
        Long recuperado = crearCarrito("s-recuperado");
        service.marcarRecuperado(recuperado);
        em.flush();
        em.clear();

        service.marcarEmailEnviado(recuperado);
        service.marcarVencido(recuperado);
        em.clear();

        assertThat(repo.findById(recuperado).orElseThrow().getStatus()).isEqualTo("RECUPERADO");
    }

    @Test
    @DisplayName("Sobre un carrito PENDIENTE, el estado sí cambia y updatedAt se refresca")
    void pendienteCambiaDeEstadoYRefrescaUpdatedAt() {
        Long pendiente = crearCarrito("s-pendiente");
        mover(pendiente, hace(30), hace(30));

        service.marcarEmailEnviado(pendiente);
        em.clear();

        CarritoAbandonado c = repo.findById(pendiente).orElseThrow();
        assertThat(c.getStatus()).isEqualTo("EMAIL_ENVIADO");
        assertThat(c.getUpdatedAt()).isAfter(hace(2));
    }

    @Test
    @DisplayName("Si la entidad ya está cargada en memoria, el cambio de estado se ve sin limpiar a mano")
    void entidadCargadaVeElEstadoNuevoTrasElUpdate() {
        Long pendiente = crearCarrito("s-memoria");
        mover(pendiente, hace(30), hace(30));
        CarritoAbandonado cargado = repo.findById(pendiente).orElseThrow();
        assertThat(cargado.getStatus()).isEqualTo("PENDIENTE");

        service.marcarEmailEnviado(pendiente);

        assertThat(repo.findById(pendiente).orElseThrow().getStatus()).isEqualTo("EMAIL_ENVIADO");
        assertThat(repo.findById(pendiente).orElseThrow().getUpdatedAt()).isAfter(hace(2));
    }

    @Test
    @DisplayName("El tope de 24h cuenta el correo sin distinguir mayúsculas")
    void topeDeCorreoIgnoraMayusculas() {
        crearCarrito("t1", "tope@x.com");
        crearCarrito("t2", "TOPE@x.com");
        crearCarrito("t3", "Tope@X.com");

        assertThat(repo.countByEmailIgnoreCaseAndCreatedAtAfter(
            "TOPE@X.COM", hace(24))).isEqualTo(3);
    }

    @Test
    @DisplayName("Guardar normaliza el correo y no re-cuenta el que el carrito ya tiene")
    void guardarNormalizaCorreoYNoRecuenta() {
        CarritoAbandonadoRequestDTO dto1 = dto("t1", " Juan@X.COM ");
        CarritoAbandonado primero = service.guardar(dto1, null);
        assertThat(repo.findById(primero.getId()).orElseThrow().getEmail()).isEqualTo("juan@x.com");

        service.guardar(dto("t2", "JUAN@x.com"), null);
        service.guardar(dto("t3", "juan@X.com"), null);
        em.clear();

        CarritoAbandonadoRequestDTO cuarto = dto("t4", "JUAN@X.COM");
        CarritoAbandonado sinCorreo = service.guardar(cuarto, null);
        assertThat(repo.findById(sinCorreo.getId()).orElseThrow().getEmail()).isNull();

        CarritoAbandonadoRequestDTO repite = dto("t1", "JUAN@X.com");
        CarritoAbandonado yaTenia = service.guardar(repite, null);
        assertThat(repo.findById(yaTenia.getId()).orElseThrow().getEmail()).isEqualTo("juan@x.com");
    }

    @Test
    @DisplayName("JSON nulo, vacío o el literal 'null' devuelven lista vacía")
    void deserializarItemsToleraNulos() {
        assertThat(service.deserializarItems(null)).isEmpty();
        assertThat(service.deserializarItems("null")).isEmpty();
        assertThat(service.deserializarItems("  ")).isEmpty();
        assertThat(service.deserializarItems("no-json")).isEmpty();
    }

    private static CarritoAbandonadoRequestDTO dto(String sessionId, String email) {
        CarritoAbandonadoRequestDTO dto = new CarritoAbandonadoRequestDTO();
        dto.setSessionId(sessionId);
        dto.setEmail(email);
        CarritoAbandonadoRequestDTO.CartItemDTO item = new CarritoAbandonadoRequestDTO.CartItemDTO();
        item.setProductoId(1L);
        item.setCantidad(1);
        dto.setItems(List.of(item));
        return dto;
    }
}
