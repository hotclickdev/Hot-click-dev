package com.hotclick.controller;

import com.hotclick.security.CompanyScope;
import com.hotclick.service.AdminUsuarioService;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.EmpresaPerfilService;
import com.hotclick.service.ocasion.OcasionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Las pantallas admin no filtran mensajes internos: propio se ve igual, nacido en una librería sale genérico. */
class MensajesAdminSegurosTest {

    private static final String GENERICO = com.hotclick.utils.ErrorPublico.GENERICO;

    private MockMvc mvc;

    /** NumberFormatException nacida en el JDK (creada dentro de Long.parseLong; el primer frame es del JDK). */
    private static RuntimeException numberFormatExceptionLibreria() {
        try { Long.parseLong("id_corrupto"); } catch (NumberFormatException e) { return e; }
        throw new AssertionError();
    }

    @Test
    void usuariosMensajePropioSeVe() throws Exception {
        AdminUsuarioController c = new AdminUsuarioController();
        AdminUsuarioService servicio = mock(AdminUsuarioService.class);
        doThrow(new IllegalStateException("El usuario ya está aprobado")).when(servicio).aprobar(any(), any());
        ReflectionTestUtils.setField(c, "adminUsuarioService", servicio);
        mvc = MockMvcBuilders.standaloneSetup(c).build();

        mvc.perform(put("/api/admin/usuarios/5/aprobar").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.message").value("El usuario ya está aprobado"));
    }

    @Test
    void usuariosMensajeDeLibreriaSaleGenerico() throws Exception {
        AdminUsuarioController c = new AdminUsuarioController();
        AdminUsuarioService servicio = mock(AdminUsuarioService.class);
        doThrow(new IllegalStateException("No se pudo leer el identificador", numberFormatExceptionLibreria()))
            .when(servicio).aprobar(any(), any());
        ReflectionTestUtils.setField(c, "adminUsuarioService", servicio);
        mvc = MockMvcBuilders.standaloneSetup(c).build();

        mvc.perform(put("/api/admin/usuarios/5/aprobar").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.message").value(GENERICO));
    }

    @Test
    void ocasionesMensajePropioSeVe() throws Exception {
        OcasionService servicio = mock(OcasionService.class);
        doThrow(new IllegalArgumentException("El nombre de la ocasión es requerido")).when(servicio).crear(any());
        mvc = MockMvcBuilders.standaloneSetup(new AdminOcasionesController(servicio, mock(AuditoriaAdminRegistroService.class))).build();

        mvc.perform(post("/api/admin/ocasiones").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slug\":\"navidad\",\"nombreEs\":\"Navidad\",\"nombreEn\":\"Christmas\",\"nombrePt\":\"Natal\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("El nombre de la ocasión es requerido"));
    }

    @Test
    void ocasionesMensajeDeLibreriaSaleGenerico() throws Exception {
        // NumberFormatException del JDK envuelta por nuestro código: el texto de la librería no llega al cliente.
        OcasionService servicio = mock(OcasionService.class);
        doThrow(new IllegalArgumentException("Error al procesar la ocasión", numberFormatExceptionLibreria()))
            .when(servicio).crear(any());
        mvc = MockMvcBuilders.standaloneSetup(new AdminOcasionesController(servicio, mock(AuditoriaAdminRegistroService.class))).build();

        mvc.perform(post("/api/admin/ocasiones").contentType(MediaType.APPLICATION_JSON)
                .content("{\"slug\":\"navidad\",\"nombreEs\":\"Navidad\",\"nombreEn\":\"Christmas\",\"nombrePt\":\"Natal\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value(GENERICO));
    }

    @Test
    void logoMensajePropioSeVe() throws Exception {
        EmpresaPerfilController c = new EmpresaPerfilController();
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        com.hotclick.security.PropietarioGuard guard = mock(com.hotclick.security.PropietarioGuard.class);
        when(guard.puedeGestionarEmpresa(1L)).thenReturn(true);
        EmpresaPerfilService servicio = mock(EmpresaPerfilService.class);
        doThrow(new IllegalArgumentException("La imagen está vacía")).when(servicio).subirLogo(any(), any());
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "propietarioGuard", guard);
        ReflectionTestUtils.setField(c, "empresaPerfilService", servicio);
        mvc = MockMvcBuilders.standaloneSetup(c).build();

        mvc.perform(multipart("/api/empresa/perfil/logo").file(new org.springframework.mock.web.MockMultipartFile(
                "file", "logo.png", "image/png", new byte[]{1})))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("La imagen está vacía"));
    }

    @Test
    void logoMensajeDeLibreriaSaleGenerico() throws Exception {
        EmpresaPerfilController c = new EmpresaPerfilController();
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        com.hotclick.security.PropietarioGuard guard = mock(com.hotclick.security.PropietarioGuard.class);
        when(guard.puedeGestionarEmpresa(1L)).thenReturn(true);
        EmpresaPerfilService servicio = mock(EmpresaPerfilService.class);
        doThrow(new IllegalArgumentException("Error al procesar la imagen", numberFormatExceptionLibreria()))
            .when(servicio).subirLogo(any(), any());
        ReflectionTestUtils.setField(c, "companyScope", scope);
        ReflectionTestUtils.setField(c, "propietarioGuard", guard);
        ReflectionTestUtils.setField(c, "empresaPerfilService", servicio);
        mvc = MockMvcBuilders.standaloneSetup(c).build();

        mvc.perform(multipart("/api/empresa/perfil/logo").file(new org.springframework.mock.web.MockMultipartFile(
                "file", "logo.png", "image/png", new byte[]{1})))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(GENERICO));
    }

    @Test
    void numberFormatExceptionDelJdkSaleGenerica() {
        // Sin envoltorio: el primer frame de la traza es java.lang.NumberFormatException.forInputString → genérica.
        assertThat(com.hotclick.utils.ErrorPublico.mensaje(numberFormatExceptionLibreria())).isEqualTo(GENERICO);
    }
}
