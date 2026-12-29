package com.hotclick.controller;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.OrdenCompraDTO;
import com.hotclick.model.Proveedor;
import com.hotclick.repository.ProveedorRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.AdminUsuarioService;
import com.hotclick.service.CrmClientesService;
import com.hotclick.service.OrdenCompraService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.service.auth.PasskeyRegistroPolitica;
import com.hotclick.utils.ErrorPublico;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ESC-3: los RuntimeException que llegan al catch del controlador no deben llevar su texto crudo
 * (SQL, tablas, JDBC, rutas) al cliente; deben salir por ErrorPublico.mensaje(e) o literal fijo.
 */
@DisplayName("Errores de runtime nunca exponen el texto crudo de la excepción")
class ErroresPublicosRuntimeTest {

    private static final String MSG_JDBC =
        "could not execute statement; SQL []; jdbc:mysql://localhost:3306/hot_click_tabla";

    private void assertSinTextoCrudo(ResponseEntity<?> r) {
        Object body = r.getBody();
        String mensaje = body instanceof ResponseDTO ? ((ResponseDTO) body).getMessage() : String.valueOf(body);
        assertThat(mensaje).doesNotContain("jdbc");
        assertThat(mensaje).doesNotContain("hot_click_");
        assertThat(mensaje).doesNotContain("localhost");
        assertThat(mensaje).isEqualTo(ErrorPublico.GENERICO);
    }

    @Test
    @DisplayName("CrmController: RuntimeException del servicio → mensaje genérico")
    void crmNoExponeSql() {
        CrmController c = new CrmController();
        CrmClientesService service = mock(CrmClientesService.class);
        when(service.actualizar(any(), any(), any())).thenThrow(new RuntimeException(MSG_JDBC));
        when(service.ajustarPuntos(any(), any(), org.mockito.ArgumentMatchers.anyInt()))
            .thenThrow(new RuntimeException(MSG_JDBC));
        when(service.enviarWhatsApp(any(), any(), any(), any())).thenThrow(new RuntimeException(MSG_JDBC));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.requireEmpresaIdOrAdmin()).thenReturn(24L);
        CrmAccessGuard guard = mock(CrmAccessGuard.class);
        when(guard.sinAccesoCrm()).thenReturn(false);
        ReflectionTestUtils.setField(c, "crmClientesService", service);
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "crmAccessGuard", guard);

        assertSinTextoCrudo(c.actualizar(1L, Map.of("nombre", "Ana")));
        assertSinTextoCrudo(c.ajustarPuntos(1L, Map.of("delta", "1")));
        assertSinTextoCrudo(c.enviarWhatsApp(1L, Map.of()));
    }

    @Test
    @DisplayName("OrdenCompraController: RuntimeException del servicio → mensaje genérico")
    void ordenCompraNoExponeSql() {
        OrdenCompraController c = new OrdenCompraController();
        OrdenCompraService service = mock(OrdenCompraService.class);
        when(service.cancelarRespuesta(any())).thenThrow(new RuntimeException(MSG_JDBC));
        when(service.crearRespuesta(any(), any(), any())).thenThrow(new RuntimeException(MSG_JDBC));
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(24L);
        when(scope.isAdminIT()).thenReturn(true);
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.extractUserId(any())).thenReturn(1L);
        ReflectionTestUtils.setField(c, "ordenCompraService", service);
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "jwtUtil", jwt);

        assertSinTextoCrudo(c.cancelar(1L));

        OrdenCompraDTO dto = mock(OrdenCompraDTO.class);
        when(dto.getItems()).thenReturn(List.of(new OrdenCompraDTO.Item()));
        var request = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(request.getHeader("Authorization")).thenReturn("Bearer token");
        assertSinTextoCrudo(c.crear(dto, request));
    }

    @Test
    @DisplayName("ProveedorController: RuntimeException al guardar → mensaje genérico")
    void proveedorNoExponeSql() {
        ProveedorController c = new ProveedorController();
        ProveedorRepository repo = mock(ProveedorRepository.class);
        when(repo.findById(1L)).thenReturn(java.util.Optional.of(mock(Proveedor.class)));
        when(repo.save(any(Proveedor.class))).thenThrow(new RuntimeException(MSG_JDBC));
        CompanyScope scope = mock(CompanyScope.class);
        ReflectionTestUtils.setField(c, "proveedorRepository", repo);
        ReflectionTestUtils.setField(c, "companyScope", scope);

        assertSinTextoCrudo(c.eliminar(1L));
    }

    @Test
    @DisplayName("WebAuthnController: RuntimeException al registrar llave → mensaje genérico")
    void webAuthnNoExponeSql() throws Exception {
        WebAuthnService service = mock(WebAuthnService.class);
        when(service.startRegistration(any(), any())).thenThrow(new RuntimeException(MSG_JDBC));
        org.mockito.Mockito.doThrow(new RuntimeException(MSG_JDBC))
            .when(service).finishRegistration(any(), any(), any());
        WebAuthnController c = new WebAuthnController(service,
            mock(com.hotclick.repository.UsuarioRepository.class),
            mock(com.hotclick.security.JwtUtil.class),
            mock(com.hotclick.service.RefreshTokenService.class),
            mock(com.hotclick.repository.PermisoRepository.class),
            mock(com.hotclick.service.auth.AuthSupport.class));
        ReflectionTestUtils.setField(c, "passkeyPolitica", mock(PasskeyRegistroPolitica.class));
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn("admin@hotclick.cr");

        ResponseEntity<?> r1 = c.registerStart(Map.of(), auth, mock(jakarta.servlet.http.HttpServletRequest.class));
        String cuerpo1 = String.valueOf(r1.getBody());
        assertThat(cuerpo1).doesNotContain("jdbc").doesNotContain("hot_click_");
        assertThat(cuerpo1).contains(ErrorPublico.GENERICO);

        ResponseEntity<?> r2 = c.registerFinish(Map.of("response", "x"), auth,
            mock(jakarta.servlet.http.HttpServletRequest.class));
        String cuerpo2 = String.valueOf(r2.getBody());
        assertThat(cuerpo2).doesNotContain("jdbc").doesNotContain("hot_click_");
        assertThat(cuerpo2).contains(ErrorPublico.GENERICO);
    }

    @Test
    @DisplayName("AdminUsuarioController: IllegalStateException al aprobar → mensaje fijo, sin detalle")
    void adminAprobarNoExponeSql() {
        AdminUsuarioController c = new AdminUsuarioController();
        AdminUsuarioService service = mock(AdminUsuarioService.class);
        when(service.aprobar(any(), any())).thenThrow(new IllegalStateException(MSG_JDBC));
        ReflectionTestUtils.setField(c, "adminUsuarioService", service);

        ResponseEntity<ResponseDTO> r = c.aprobar(1L, Map.of());
        assertThat(r.getStatusCode().value()).isEqualTo(500);
        assertThat(r.getBody().getMessage()).isEqualTo("No se pudo aprobar el usuario");
        assertThat(String.valueOf(r.getBody())).doesNotContain("jdbc").doesNotContain("hot_click_");
    }
}
