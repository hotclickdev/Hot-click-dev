package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EncargoFotoAvisoRepository;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Encargos desde la foto: acceso, privacidad y avisos a negocios")
@TestPropertySource(properties = {
    "hotclick.foto.encargos.enabled=true",
    "hotclick.foto.encargos.avisar-negocios.enabled=true",
    "hotclick.foto.encargos.avisar-negocios.tope-diario=1"
})
class EncargoFotoHttpTest extends BaseIntegrationTest {

    private static final String PUBLICO = "/api/public/encargos-foto";
    private static final String ADMIN = "/api/admin/encargos-foto";
    private static final String INVITADO = """
        {"descripcion":"Silla verde, escribime a comprador@correo.example","cantidad":2,"presupuesto":25000,
         "correo":"comprador@correo.example","aceptaPrivacidad":true%s}""";

    @Autowired private SolicitudServicioRepository solicitudes;
    @Autowired private EncargoFotoAvisoRepository avisos;
    @Autowired private EmpresaRepository empresas;
    @Autowired private SolicitudServicioFotos fotosServicio;

    @AfterEach
    void limpiar() {
        avisos.deleteAll();
        solicitudes.deleteAll();
        empresas.deleteAll();
    }

    @Test
    @DisplayName("La foto firmada carga en el SPA con las cabeceras de imagen segura, incluida CORP same-origin")
    void fotoFirmadaConCabeceras() throws Exception {
        String nombre = "123e4567-e89b-12d3-a456-426614174009.jpg";
        byte[] imagen = {1, 2, 3};
        when(supabaseStorageService.leerPrivado(SolicitudServicioFotos.CARPETA + "/" + nombre)).thenReturn(imagen);
        String url = com.jayway.jsonpath.JsonPath.read(
            fotosServicio.firmarFotos("[\"" + SolicitudServicioFotos.RUTA + nombre + "\"]", true), "$[0]");
        mockMvc.perform(get(url)).andExpect(status().isOk())
            .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().exists("Content-Security-Policy"))
            .andExpect(content().contentType(MediaType.IMAGE_JPEG))
            .andExpect(content().bytes(imagen));
    }

    @Test
    @DisplayName("Un invitado deja un encargo; la respuesta solo trae el número y nadie recibe correos")
    void invitadoDejaEncargo() throws Exception {
        crear(null, INVITADO.formatted("")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").isNumber())
            .andExpect(content().string(not(containsString("comprador@"))));
        verify(resendEmailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("La bandeja es solo del administrador: sin sesión y comprador quedan afuera")
    void bandejaSoloAdmin() throws Exception {
        long id = crearId(INVITADO.formatted(""));
        for (MockHttpServletRequestBuilder r : new MockHttpServletRequestBuilder[] {
            get(ADMIN), put(ADMIN + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{}"),
            post(ADMIN + "/" + id + "/responder").contentType(MediaType.APPLICATION_JSON).content("{}"),
            post(ADMIN + "/" + id + "/avisar-negocios") }) {
            mockMvc.perform(r).andExpect(status().is4xxClientError()).andExpect(content().string(not(containsString("Silla"))));
            mockMvc.perform(r.header("Authorization", userToken)).andExpect(status().isForbidden());
        }
        admin(get(ADMIN).param("filtro", "nuevo")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content", hasSize(1)))
            .andExpect(jsonPath("$.data.content[0].correo", is("comprador@correo.example")))
            .andExpect(jsonPath("$.data.content[0].presupuesto", containsString("25")));
    }

    @Test
    @DisplayName("El comprador ve solo sus encargos y nunca la nota interna")
    void compradorSoloVeLosSuyos() throws Exception {
        crearId(INVITADO.formatted(""));
        crear(userToken, "{\"descripcion\":\"Taza azul\",\"aceptaPrivacidad\":true}").andExpect(status().isOk());
        long propio = solicitudes.findByUsuarioIdOrderByFechaCreacionDesc(testUser.getId()).get(0).getId();
        admin(put(ADMIN + "/" + propio).contentType(MediaType.APPLICATION_JSON)
            .content("{\"estado\":\"EN_BUSQUEDA\",\"notaInterna\":\"proveedor caro\"}")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.notaInterna", is("proveedor caro")));

        mockMvc.perform(get("/api/servicios/mis-solicitudes").header("Authorization", userToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].descripcion", is("Taza azul")))
            .andExpect(content().string(not(containsString("proveedor caro"))));
    }

    @Test
    @DisplayName("Responder guarda el mensaje, pasa a gestión y sale por correo al comprador")
    void responder() throws Exception {
        long id = crearId(INVITADO.formatted(""));
        admin(post(ADMIN + "/" + id + "/responder").contentType(MediaType.APPLICATION_JSON)
            .content("{\"mensaje\":\"La conseguimos\"}")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.correoEnviado", is(true)))
            .andExpect(jsonPath("$.data.encargo.estado", is("EN_BUSQUEDA")));
        verify(resendEmailService).send(eq("comprador@correo.example"), anyString(), containsHtml("La conseguimos"));
    }

    @Test
    @DisplayName("Avisar: solo negocios públicos autorizados, sin contacto del comprador, sin repetir y con tope diario")
    void avisarNegocios() throws Exception {
        empresa("casa-uno", true);
        empresa("casa-dos", true);
        empresa("oculta", false);
        long id = crearId(INVITADO.formatted(",\"autorizaAvisar\":true,\"negocios\":[\"casa-uno\",\"casa-dos\",\"oculta\"]"));
        assertThat(avisos.count()).isEqualTo(2);
        verify(resendEmailService, never()).send(anyString(), anyString(), anyString());

        // Tope diario 1: sale uno y el otro queda pendiente. Repetir no manda nada más.
        admin(post(ADMIN + "/" + id + "/avisar-negocios")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.enviados", is(1))).andExpect(jsonPath("$.data.pendientes", is(1)));
        admin(post(ADMIN + "/" + id + "/avisar-negocios")).andExpect(jsonPath("$.data.enviados", is(0)));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailService, times(1)).send(eq("casa-uno@negocio.example"), anyString(), html.capture());
        assertThat(html.getValue()).contains("Silla verde").doesNotContain("comprador@correo.example");
    }

    @Test
    @DisplayName("Sin autorización del comprador no se puede avisar a nadie")
    void sinAutorizacion() throws Exception {
        empresa("casa-uno", true);
        long id = crearId(INVITADO.formatted(",\"negocios\":[\"casa-uno\"]"));
        admin(post(ADMIN + "/" + id + "/avisar-negocios")).andExpect(status().isBadRequest());
        verify(resendEmailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Datos inválidos: 400; y más de 5 por minuto desde la misma IP: 429")
    void validacionYTope() throws Exception {
        crear(null, "{\"descripcion\":\"Silla verde\",\"aceptaPrivacidad\":true}").andExpect(status().isBadRequest());
        crear(null, "{\"descripcion\":\"Silla verde\",\"correo\":\"a@b.cr\"}").andExpect(status().isBadRequest());
        for (int i = 0; i < 3; i++) crear(null, INVITADO.formatted("")).andExpect(status().isOk());
        crear(null, INVITADO.formatted("")).andExpect(status().isTooManyRequests());
    }

    private static String containsHtml(String texto) {
        return org.mockito.ArgumentMatchers.contains(texto);
    }

    private ResultActions crear(String token, String cuerpo) throws Exception {
        MockHttpServletRequestBuilder r = post(PUBLICO).contentType(MediaType.APPLICATION_JSON).content(cuerpo);
        return mockMvc.perform(token == null ? r : r.header("Authorization", token));
    }

    private long crearId(String cuerpo) throws Exception {
        String json = crear(null, cuerpo).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.data.id")).longValue();
    }

    private ResultActions admin(MockHttpServletRequestBuilder r) throws Exception {
        return mockMvc.perform(r.header("Authorization", adminToken));
    }

    private void empresa(String slug, boolean visible) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@negocio.example");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(visible);
        e.setEstado(Constants.ESTADO_ACTIVO);
        e.setFechaRegistro(LocalDateTime.now());
        empresas.saveAndFlush(e);
    }
}
