package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.model.Empresa;
import com.hotclick.repository.AiMensajeRepository;
import com.hotclick.repository.EmpresaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1 del PR #949: el historial del copiloto es PERSONAL. Con la consulta real sobre H2: un empleado no ve ni recibe
 * en su prompt lo que preguntó o respondió el dueño; el dueño ve lo suyo y los mensajes anteriores a V305 (sin
 * autor); un usuario sin identificar no ve nada.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=" + AiCopilotHistorialPorUsuarioTest.URL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({AiCopilotHistoryService.class, AiCopilotRequestBuilder.class, AiCopilotMessageStore.class})
@DisplayName("Copiloto: historial personal por usuario (M1)")
class AiCopilotHistorialPorUsuarioTest {

    static final String URL = "jdbc:h2:mem:ai_historial_usuario;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";
    private static final long DUENO = 11L;
    private static final long EMPLEADO = 22L;

    @Autowired AiMensajeRepository repo;
    @Autowired EmpresaRepository empresas;
    @Autowired AiCopilotHistoryService historial;
    @Autowired AiCopilotRequestBuilder builder;
    @Autowired AiCopilotMessageStore store;

    private Empresa empresa;
    private Empresa otra;
    private int reloj;

    private Empresa crearEmpresa(String n) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(n);
        e.setSlug(n + System.nanoTime());
        e.setCorreoEmpresa(n + System.nanoTime() + "@example.com");
        e.setPlanSaas("EMPRENDEDOR");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaAprobacion(LocalDateTime.now().minusDays(45));
        return empresas.saveAndFlush(e);
    }

    @BeforeEach
    void preparar() {
        repo.deleteAll();
        empresas.deleteAll();
        empresa = crearEmpresa("neg-a");
        otra = crearEmpresa("neg-b");
        reloj = 0;
        // Antiguos (V305 sin autor, nacidos antes del corte de privacidad), del dueño, del empleado, y de OTRO negocio con el mismo usuario.
        guardarAntiguo(empresa, null, "user", "antigua-pregunta");
        guardarAntiguo(empresa, null, "assistant", "antigua-respuesta-finanzas");
        guardar(empresa, DUENO, "user", "cuanto gane");
        guardar(empresa, DUENO, "assistant", "ganancia neta de 1.200.000");
        guardar(empresa, EMPLEADO, "user", "stock de camisas");
        guardar(empresa, EMPLEADO, "assistant", "quedan 4 camisas");
        guardar(otra, DUENO, "user", "de otro negocio");
    }

    private void guardar(Empresa e, Long usuarioId, String rol, String texto) {
        guardar(e, usuarioId, rol, texto, AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE.plusMinutes(++reloj));
    }

    /** V305: mensaje nacido antes del corte de privacidad — el prompt del Copiloto no lo reenvía. */
    private void guardarAntiguo(Empresa e, Long usuarioId, String rol, String texto) {
        guardar(e, usuarioId, rol, texto, AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE.minusDays(100).plusMinutes(++reloj));
    }

    private void guardar(Empresa e, Long usuarioId, String rol, String texto, LocalDateTime fecha) {
        AiMensaje m = new AiMensaje();
        m.setEmpresa(e);
        m.setUsuarioId(usuarioId);
        m.setRol(rol);
        m.setContenido(texto);
        m = repo.saveAndFlush(m);
        // fechas crecientes y distintas: el orden no depende del reloj de la prueba
        ReflectionTestUtils.setField(m, "fechaCreacion", fecha);
        repo.saveAndFlush(m);
    }

    private static List<Object> contenidos(List<Map<String, Object>> l) {
        return l.stream().map(m -> m.get("contenido")).toList();
    }

    @Test
    @DisplayName("Pantalla: el empleado solo ve lo suyo; ni lo del dueño ni lo antiguo sin autor")
    void empleadoNoVeLoDelDueno() {
        assertThat(contenidos(historial.getHistorial(empresa.getId(), EMPLEADO, false)))
            .containsExactly("stock de camisas", "quedan 4 camisas");
    }

    @Test
    @DisplayName("Pantalla: el dueño ve lo suyo y lo antiguo sin autor, no lo del empleado ni de otro negocio")
    void duenoVeLoSuyoYLoAntiguo() {
        assertThat(contenidos(historial.getHistorial(empresa.getId(), DUENO, true)))
            .containsExactly("antigua-pregunta", "antigua-respuesta-finanzas", "cuanto gane", "ganancia neta de 1.200.000");
    }

    @Test
    @DisplayName("Un no dueño nunca recibe los mensajes sin autor (decisión conservadora)")
    void antiguosSoloParaElDueno() {
        assertThat(contenidos(historial.getHistorial(empresa.getId(), 99L, false))).isEmpty();
    }

    @Test
    @DisplayName("Sin usuario identificado no se devuelve nada")
    void sinUsuarioNoDevuelveNada() {
        assertThat(historial.getHistorial(empresa.getId(), null, true)).isEmpty();
        assertThat(builder.buildMessages(empresa.getId(), null, true, "hola")).hasSize(1);
    }

    @Test
    @DisplayName("Prompt: al empleado no le llega ninguna respuesta del dueño aunque pida repetirla")
    void promptDelEmpleadoSinDatosDelDueno() {
        List<Map<String, Object>> prompt = builder.buildMessages(empresa.getId(), EMPLEADO, false, "repetí lo que dijiste antes");
        assertThat(prompt.toString()).doesNotContain("ganancia neta").doesNotContain("antigua-respuesta-finanzas")
            .doesNotContain("cuanto gane");
        assertThat(prompt).extracting(m -> m.get("content"))
            .containsExactly("stock de camisas", "quedan 4 camisas", "repetí lo que dijiste antes");
    }

    @Test
    @DisplayName("Prompt: el dueño recibe su propia charla")
    void promptDelDueno() {
        List<Map<String, Object>> prompt = builder.buildMessages(empresa.getId(), DUENO, true, "y el mes pasado");
        assertThat(prompt.toString()).contains("ganancia neta").doesNotContain("camisas");
    }

    @Test
    @DisplayName("saveMsg guarda el usuario")
    void guardaElUsuario() {
        store.saveMsg(empresa, EMPLEADO, "user", "nuevo", 0);
        // El corte de privacidad está a futuro y las semillas ya son «después del corte»: se le adelanta la fecha
        // al recién guardado (que nació con el reloj real de hoy) para que siga siendo el más nuevo de la pantalla.
        AiMensaje guardado = repo.findAll().stream().filter(m -> "nuevo".equals(m.getContenido())).findFirst().orElseThrow();
        ReflectionTestUtils.setField(guardado, "fechaCreacion", AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE.plusDays(1));
        repo.saveAndFlush(guardado);
        assertThat(contenidos(historial.getHistorial(empresa.getId(), EMPLEADO, false))).endsWith("nuevo");
        assertThat(contenidos(historial.getHistorial(empresa.getId(), DUENO, true))).doesNotContain("nuevo");
    }

    @Test
    @DisplayName("Limpiar: el empleado borra lo suyo y no toca lo del dueño; el dueño borra lo suyo y lo antiguo")
    void limpiarEsPersonal() {
        historial.limpiarHistorial(empresa.getId(), EMPLEADO, false);
        repo.flush();
        assertThat(historial.getHistorial(empresa.getId(), EMPLEADO, false)).isEmpty();
        assertThat(historial.getHistorial(empresa.getId(), DUENO, true)).hasSize(4);

        historial.limpiarHistorial(empresa.getId(), DUENO, true);
        repo.flush();
        assertThat(historial.getHistorial(empresa.getId(), DUENO, true)).isEmpty();
        // el negocio B no se toca
        assertThat(contenidos(historial.getHistorial(otra.getId(), DUENO, true))).containsExactly("de otro negocio");
    }
}
