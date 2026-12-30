package com.hotclick.controller.security;

import com.hotclick.model.SecurityAuditLog;
import com.hotclick.model.Usuario;
import com.hotclick.repository.SecurityAuditLogRepository;
import com.hotclick.repository.SecurityUsuarioResumenRepository;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Lista de usuarios del Security Center: los conteos de ingresos se calculan con UNA sola consulta
 * agrupada por correo para toda la página (antes eran tres consultas por usuario). La parte unitaria
 * usa simulaciones; la parte {@code ConsultaContraBase} corre la consulta real contra una H2 en modo
 * PostgreSQL, igual que las demás pruebas de repositorio.
 */
@DisplayName("SecurityUsuariosHandler — lista de usuarios con conteo agrupado")
class SecurityUsuariosHandlerTest {

    private static Usuario usuario(String correo) {
        Usuario u = new Usuario();
        u.setCorreo(correo);
        u.setNombre("Ana");
        u.setApellidoPaterno("Prueba");
        return u;
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("Lista con conteos en una sola consulta (simulada)")
    class ListaSimulada {

        @Mock UsuarioRepository usuarios;
        @Mock SecurityAuditLogRepository auditRepo;
        @Mock SecurityUsuarioResumenRepository resumenRepo;
        @InjectMocks SecurityUsuariosHandler handler;

        @SuppressWarnings("unchecked")
        private static Map<String, Object> fila(Map<String, Object> resp, String correo) {
            List<Map<String, Object>> content = (List<Map<String, Object>>) resp.get("content");
            return content.stream().filter(m -> Objects.equals(m.get("correo"), correo)).findFirst().orElseThrow();
        }

        @Test
        @DisplayName("Usuario con eventos: recibe sus conteos y no se consulta el repositorio antiguo")
        void usuarioConEventos() {
            when(usuarios.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(usuario("a@b.c"))));
            when(resumenRepo.resumenPorCorreos(List.of("a@b.c"))).thenReturn(
                List.<Object[]>of(new Object[]{"a@b.c", 5L, 2L, 3L}));

            Map<String, Object> resp = handler.getUsuariosSeguridadLista(0, 10).getBody();

            Map<String, Object> fila = fila(resp, "a@b.c");
            assertThat(fila.get("loginsExitosos")).isEqualTo(5L);
            assertThat(fila.get("loginsFallidos")).isEqualTo(2L);
            assertThat(fila.get("ipsDistintas")).isEqualTo(3);
            verifyNoInteractions(auditRepo);
        }

        @Test
        @DisplayName("Usuario sin eventos: queda en cero")
        void usuarioSinEventos() {
            when(usuarios.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(usuario("calma@b.c"))));
            when(resumenRepo.resumenPorCorreos(List.of("calma@b.c"))).thenReturn(List.of());

            Map<String, Object> resp = handler.getUsuariosSeguridadLista(0, 10).getBody();

            Map<String, Object> fila = fila(resp, "calma@b.c");
            assertThat(fila.get("loginsExitosos")).isEqualTo(0L);
            assertThat(fila.get("loginsFallidos")).isEqualTo(0L);
            assertThat(fila.get("ipsDistintas")).isEqualTo(0);
        }

        @Test
        @DisplayName("Usuario sin correo: no se consulta nada y queda en cero")
        void usuarioSinCorreo() {
            when(usuarios.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(usuario(null))));

            Map<String, Object> resp = handler.getUsuariosSeguridadLista(0, 10).getBody();

            Map<String, Object> fila = fila(resp, null);
            assertThat(fila.get("loginsExitosos")).isEqualTo(0L);
            assertThat(fila.get("loginsFallidos")).isEqualTo(0L);
            assertThat(fila.get("ipsDistintas")).isEqualTo(0);
            verify(resumenRepo, never()).resumenPorCorreos(any());
            verifyNoInteractions(auditRepo);
        }

        @Test
        @DisplayName("Página vacía: sin contenido y sin consulta de eventos")
        void paginaVacia() {
            when(usuarios.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.<Usuario>of()));

            Map<String, Object> resp = handler.getUsuariosSeguridadLista(3, 10).getBody();

            assertThat((List<?>) resp.get("content")).isEmpty();
            assertThat(resp.get("totalElements")).isEqualTo(0L);
            verify(resumenRepo, never()).resumenPorCorreos(any());
            verifyNoInteractions(auditRepo);
        }

        @ParameterizedTest(name = "tamaño pedido {0} se ajusta a {1}")
        @CsvSource({"0,1", "-5,1", "500,50"})
        @DisplayName("El tamaño de página queda entre 1 y 50")
        void tamanoAjustado(int pedido, int esperado) {
            when(usuarios.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.<Usuario>of()));

            handler.getUsuariosSeguridadLista(0, pedido);

            var captor = ArgumentCaptor.forClass(Pageable.class);
            verify(usuarios).findAll(captor.capture());
            assertThat(captor.getValue().getPageSize()).isEqualTo(esperado);
        }
    }

    @Nested
    @DisplayName("Consulta agrupada contra la base H2 de pruebas de repositorio")
    @DataJpaTest
    @ActiveProfiles("test")
    @AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
    @TestPropertySource(properties = "spring.datasource.url=" + ConsultaContraBase.URL)
    @DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
    @Import(SecurityUsuariosHandler.class)
    static class ConsultaContraBase {

        static final String URL =
            "jdbc:h2:mem:seguridad_resumen_usuarios;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

        @Autowired SecurityUsuariosHandler handler;
        @Autowired UsuarioRepository usuarios;
        @Autowired SecurityAuditLogRepository auditRepo;

        private Usuario crearUsuario(String correo) {
            Usuario u = new Usuario();
            u.setCorreo(correo);
            u.setNombre("Ana");
            u.setApellidoPaterno("Prueba");
            u.setIdentificacion("id-" + System.nanoTime());
            u.setTelefono("00000000");
            u.setContrasenaHash("hash-de-prueba");
            return usuarios.saveAndFlush(u);
        }

        private void log(String correo, String tipo, String ip) {
            SecurityAuditLog l = new SecurityAuditLog();
            l.setEmail(correo);
            l.setEventType(tipo);
            l.setSeverity("INFO");
            l.setIpAddress(ip);
            l.setTimestamp(LocalDateTime.now());
            auditRepo.saveAndFlush(l);
        }

        @BeforeEach
        void limpiar() {
            auditRepo.deleteAll();
            usuarios.deleteAll();
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> fila(Map<String, Object> resp, String correo) {
            List<Map<String, Object>> content = (List<Map<String, Object>>) resp.get("content");
            return content.stream().filter(m -> Objects.equals(m.get("correo"), correo)).findFirst().orElseThrow();
        }

        @Test
        @DisplayName("La página completa sale de una consulta: ingresos, fallidos e IPs distintas (nula no cuenta)")
        void cuentaIngresosDeLaPagina() {
            var conEventos = crearUsuario("con-eventos@prueba.test");
            crearUsuario("sin-eventos@prueba.test");
            log(conEventos.getCorreo(), "LOGIN_SUCCESS", "10.0.0.1");
            log(conEventos.getCorreo(), "LOGIN_SUCCESS", "10.0.0.1");   // IP repetida
            log(conEventos.getCorreo(), "LOGIN_FAILED", "10.0.0.1");
            log(conEventos.getCorreo(), "LOGIN_FAILED", null);          // IP nula: no se cuenta
            log(conEventos.getCorreo(), "DATA_EXPORT", "10.0.0.9");     // otra IP, pero no es login

            Map<String, Object> resp = handler.getUsuariosSeguridadLista(0, 50).getBody();

            Map<String, Object> con = fila(resp, "con-eventos@prueba.test");
            assertThat(con.get("loginsExitosos")).isEqualTo(2L);
            assertThat(con.get("loginsFallidos")).isEqualTo(2L);
            assertThat(con.get("ipsDistintas")).isEqualTo(2);

            Map<String, Object> sin = fila(resp, "sin-eventos@prueba.test");
            assertThat(sin.get("loginsExitosos")).isEqualTo(0L);
            assertThat(sin.get("loginsFallidos")).isEqualTo(0L);
            assertThat(sin.get("ipsDistintas")).isEqualTo(0);
        }
    }
}
