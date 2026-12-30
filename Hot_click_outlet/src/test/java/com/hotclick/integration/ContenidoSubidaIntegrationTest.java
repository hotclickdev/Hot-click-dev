package com.hotclick.integration;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.Empresa;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.ContenidoSubidaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.contenido.ContenidoSubidaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tabla de subidas con la base real de pruebas: estado, cupo (con bloqueo de la empresa) y subidas huérfanas. */
@DisplayName("Contenido: tabla de subidas, cupo y huérfanas")
@TestPropertySource(properties = "hotclick.contenido.enabled=true")
class ContenidoSubidaIntegrationTest extends BaseIntegrationTest {

    @Autowired private ContenidoSubidaService subidas;
    @Autowired private ContenidoSubidaRepository subidaRepository;
    @Autowired private ContenidoRepository contenidoRepository;
    @Autowired private EmpresaRepository empresaRepository;

    private Empresa a;
    private Empresa b;

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Subidas " + slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    @BeforeEach
    void setUp() {
        a = empresa("subida-a");
        b = empresa("subida-b");
    }

    @AfterEach
    void tearDown() {
        contenidoRepository.deleteAll();
        subidaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    private static String clave(Long empresa, String n) {
        return "contenido/videos/" + empresa + "/" + n + "-8b86-d011-b42d-00c04fc964ff.mp4";
    }

    @Test
    @DisplayName("A3: el cupo cuenta videos registrados (no los rechazados) y por negocio; al llegar al tope lanza PlanLimitException")
    void cupo() {
        subidas.registrarVideo(a.getId(), clave(a.getId(), "1"), ContenidoSubida.APROBADA, "0".repeat(64), 2);
        subidas.registrarVideoRechazado(a.getId(), clave(a.getId(), "2"), "0".repeat(64)); // no cuenta
        subidas.registrarVideo(a.getId(), clave(a.getId(), "3"), ContenidoSubida.EN_REVISION, "0".repeat(64), 2);
        assertThat(subidas.contarVideos(a.getId())).isEqualTo(2);
        assertThatThrownBy(() -> subidas.registrarVideo(a.getId(), clave(a.getId(), "4"), ContenidoSubida.APROBADA, "0".repeat(64), 2))
            .isInstanceOf(PlanLimitException.class);
        assertThat(subidaRepository.findByClave(clave(a.getId(), "4"))).isEmpty();
        // El otro negocio no comparte el cupo.
        subidas.registrarVideo(b.getId(), clave(b.getId(), "5"), ContenidoSubida.APROBADA, "0".repeat(64), 2);
        assertThat(subidas.contarVideos(b.getId())).isEqualTo(1);
        // Borrar libera el cupo.
        subidas.eliminar(clave(a.getId(), "1"));
        assertThat(subidas.contarVideos(a.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("el veredicto se lee de la tabla y solo para el negocio dueño; marcar RECHAZADA lo cambia")
    void veredicto() {
        String k = clave(a.getId(), "1");
        subidas.registrarVideo(a.getId(), k, ContenidoSubida.EN_REVISION, "0".repeat(64), 3);
        assertThat(subidas.veredicto(a.getId(), k)).contains(ContenidoSubida.EN_REVISION);
        assertThat(subidas.veredicto(b.getId(), k)).isEmpty(); // otro negocio: como si no existiera
        subidas.marcar(k, ContenidoSubida.RECHAZADA);
        assertThat(subidas.veredicto(a.getId(), k)).contains(ContenidoSubida.RECHAZADA);
        assertThat(subidas.contarVideos(a.getId())).isZero(); // rechazado no cuenta para el cupo
    }

    @Test
    @DisplayName("huérfanas: videos que ningún contenido usa y que son más viejos que el límite; los usados no")
    void huerfanas() {
        String usada = clave(a.getId(), "1");
        String suelta = clave(a.getId(), "2");
        subidas.registrarVideo(a.getId(), usada, ContenidoSubida.APROBADA, "0".repeat(64), 9);
        subidas.registrarVideo(a.getId(), suelta, ContenidoSubida.APROBADA, "0".repeat(64), 9);
        Contenido c = new Contenido();
        c.setEmpresaId(a.getId());
        c.setTipo("USO");
        c.setTitulo("Usa un video");
        c.setVideoClave(usada);
        contenidoRepository.saveAndFlush(c);

        List<String> claves = subidas.huerfanas(LocalDateTime.now().plusHours(1)).stream().map(ContenidoSubida::getClave).toList();
        assertThat(claves).containsExactly(suelta);
        // Con el límite de hace 24 h no hay ninguna: las dos son recientes.
        assertThat(subidas.huerfanas(LocalDateTime.now().minusHours(24))).isEmpty();
    }
}
