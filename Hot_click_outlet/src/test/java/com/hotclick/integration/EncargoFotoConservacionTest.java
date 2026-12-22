package com.hotclick.integration;

import com.hotclick.model.SolicitudServicio;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.service.TelegramService;
import com.hotclick.service.encargofoto.EncargoFotoRetencion;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Solicitudes por foto: plazos de conservación, borrado de la foto, consentimiento y aviso al administrador")
@TestPropertySource(properties = {
    "hotclick.foto.encargos.enabled=true",
    "hotclick.foto.encargos.retencion.enabled=true",
    "hotclick.foto.encargos.avisar-admin.enabled=true",
    "hotclick.foto.encargos.avisar-admin.correo=admin@negocio.example"
})
class EncargoFotoConservacionTest extends BaseIntegrationTest {

    private static final String DESCRIPCION = "[Búsqueda por foto] No había un producto parecido en el catálogo.";

    @Autowired private SolicitudServicioRepository solicitudes;
    @Autowired private EncargoFotoRetencion retencion;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private TelegramService telegram;

    @AfterEach
    void limpiar() {
        solicitudes.deleteAll();
    }

    @Test
    @DisplayName("Borra a los 90 días de resuelta y a los 180 sin atender, con la foto; lo demás se queda")
    void plazos() {
        long resueltaVieja = solicitud(1, "ENCONTRADO", 400, 91);
        long resueltaReciente = solicitud(2, "NO_ENCONTRADO", 400, 89);
        long olvidada = solicitud(3, "PENDIENTE", 181, null);
        long nueva = solicitud(4, "PENDIENTE", 179, null);
        long enGestion = solicitud(5, "EN_BUSQUEDA", 400, null);
        long deServicios = solicitud(6, "CANCELADO", 400, 200);
        jdbc.update("UPDATE hot_click_solicitud_servicio_tb SET origen = NULL WHERE id_solicitud_servicio = ?", deServicios);

        assertThat(retencion.limpiar()).isEqualTo(2);

        assertThat(solicitudes.findAll()).extracting(SolicitudServicio::getId)
            .containsExactlyInAnyOrder(resueltaReciente, nueva, enGestion, deServicios)
            .doesNotContain(resueltaVieja, olvidada);
        verify(supabaseStorageService).eliminarPrivado(clave(1));
        verify(supabaseStorageService).eliminarPrivado(clave(3));
        verify(supabaseStorageService, never()).eliminarPrivado(clave(2));
        verify(supabaseStorageService, never()).eliminarPrivado(clave(6));
    }

    @Test
    @DisplayName("Si la foto no se pudo borrar, la fila se queda y la siguiente corrida la termina")
    void falloDelAlmacenamiento() {
        solicitud(1, "CANCELADO", 100, 91);
        doThrow(new IllegalStateException("caído")).when(supabaseStorageService).eliminarPrivado(anyString());
        assertThat(retencion.limpiar()).isZero();
        assertThat(solicitudes.count()).isEqualTo(1);

        doNothing().when(supabaseStorageService).eliminarPrivado(anyString());
        assertThat(retencion.limpiar()).isEqualTo(1);
        assertThat(solicitudes.count()).isZero();
    }

    @Test
    @DisplayName("Un lote entero de fotos que no se pueden borrar no tapa a las solicitudes que siguen")
    void fotosAtascadasNoBloquean() {
        for (int i = 0; i < 20; i++) solicitud(1, "CANCELADO", 100, 91);
        long sana = solicitud(2, "CANCELADO", 100, 91);
        doThrow(new IllegalStateException("caído")).when(supabaseStorageService).eliminarPrivado(clave(1));

        assertThat(retencion.limpiar()).isEqualTo(1);

        assertThat(solicitudes.existsById(sana)).isFalse();
        assertThat(solicitudes.count()).isEqualTo(20);
    }

    @Test
    @DisplayName("Si el administrador la reabre mientras se borra la foto, la fila se queda")
    void reabiertaDuranteElBorrado() {
        long id = solicitud(1, "CANCELADO", 100, 91);
        doAnswer(inv -> jdbc.update("UPDATE hot_click_solicitud_servicio_tb SET estado = 'EN_BUSQUEDA', resuelto_en = NULL "
            + "WHERE id_solicitud_servicio = ?", id)).when(supabaseStorageService).eliminarPrivado(clave(1));

        assertThat(retencion.limpiar()).isZero();
        assertThat(solicitudes.existsById(id)).isTrue();
    }

    @Test
    @DisplayName("PUT estado: solo la lista cerrada (400) y solo ADMIN (403)")
    void estadoValidado() throws Exception {
        long id = solicitud(1, "PENDIENTE", 1, null);
        cambiarEstado(id, "RESUELTO", adminToken).andExpect(status().isBadRequest());
        cambiarEstado(id, "CANCELADO", userToken).andExpect(status().isForbidden());
        assertThat(solicitudes.findById(id).orElseThrow().getEstado()).isEqualTo("PENDIENTE");
        cambiarEstado(id, "en_busqueda", adminToken).andExpect(status().isOk());
        assertThat(solicitudes.findById(id).orElseThrow().getEstado()).isEqualTo("EN_BUSQUEDA");
    }

    @Test
    @DisplayName("DELETE /api/servicios/{id} borra la foto; si no puede, responde 503 y conserva la solicitud")
    void borrarSolicitud() throws Exception {
        long id = solicitud(1, "PENDIENTE", 1, null);
        doThrow(new IllegalStateException("caído")).when(supabaseStorageService).eliminarPrivado(clave(1));
        borrar(id).andExpect(status().isServiceUnavailable());
        assertThat(solicitudes.existsById(id)).isTrue();

        doNothing().when(supabaseStorageService).eliminarPrivado(clave(1));
        borrar(id).andExpect(status().isOk());
        assertThat(solicitudes.existsById(id)).isFalse();
    }

    @Test
    @DisplayName("La solicitud simple por foto exige permiso, entra a la bandeja y avisa al administrador sin datos personales")
    void consentimientoYAviso() throws Exception {
        crear("").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message", containsString("Aceptá")));
        crear(",\"aceptaPrivacidad\":false").andExpect(status().isBadRequest());
        assertThat(solicitudes.count()).isZero();

        crear(",\"aceptaPrivacidad\":true").andExpect(status().isOk());

        SolicitudServicio guardada = solicitudes.findAll().get(0);
        assertThat(guardada.getOrigen()).isEqualTo(SolicitudServicio.ORIGEN_FOTO);
        assertThat(guardada.getConsentimientoEn()).isNotNull();
        String numero = "#" + guardada.getId();
        verify(telegram, timeout(5000)).enviar(argThat(m -> m.contains(numero) && !m.contains("Ana")));
        verify(resendEmailService, timeout(5000)).send(eq("admin@negocio.example"), anyString(),
            argThat(html -> html.contains(numero) && !html.contains("Ana") && !html.contains("50600000000")));
    }

    @Test
    @DisplayName("El plazo cuenta desde el cierre: cambiar entre cierres no lo mueve y reabrir lo borra")
    void fechaDeCierre() {
        SolicitudServicio s = new SolicitudServicio();
        assertThat(s.getResueltoEn()).isNull();
        s.setEstado("ENCONTRADO");
        LocalDateTime cierre = s.getResueltoEn();
        assertThat(cierre).isNotNull();
        s.setEstado("CANCELADO");
        assertThat(s.getResueltoEn()).isEqualTo(cierre);
        s.setEstado("EN_BUSQUEDA");
        assertThat(s.getResueltoEn()).isNull();
    }

    private ResultActions crear(String extra) throws Exception {
        return mockMvc.perform(post("/api/servicios").contentType(MediaType.APPLICATION_JSON)
            .content("{\"descripcion\":\"" + DESCRIPCION + "\",\"nombreContacto\":\"Ana\",\"telefonoContacto\":\"+50600000000\""
                + extra + "}"));
    }

    private ResultActions cambiarEstado(long id, String estado, String token) throws Exception {
        return mockMvc.perform(put("/api/servicios/" + id + "/estado").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"" + estado + "\"}"));
    }

    private ResultActions borrar(long id) throws Exception {
        return mockMvc.perform(delete("/api/servicios/" + id).header("Authorization", adminToken));
    }

    private static String clave(int n) {
        return SolicitudServicioFotos.CARPETA + "/" + nombre(n);
    }

    private static String nombre(int n) {
        return "123e4567-e89b-12d3-a456-42661417400" + n + ".jpg";
    }

    private long solicitud(int foto, String estado, int diasDeCreada, Integer diasDeResuelta) {
        SolicitudServicio s = new SolicitudServicio();
        s.setOrigen(SolicitudServicio.ORIGEN_FOTO);
        s.setDescripcion(DESCRIPCION);
        s.setEstado(estado);
        s.setFotosUrls("[\"" + SolicitudServicioFotos.RUTA + nombre(foto) + "\"]");
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        s.setFechaCreacion(ahora.minusDays(diasDeCreada));
        long id = solicitudes.saveAndFlush(s).getId();
        if (diasDeResuelta != null) {
            jdbc.update("UPDATE hot_click_solicitud_servicio_tb SET resuelto_en = ? WHERE id_solicitud_servicio = ?",
                ahora.minusDays(diasDeResuelta), id);
        }
        return id;
    }
}
