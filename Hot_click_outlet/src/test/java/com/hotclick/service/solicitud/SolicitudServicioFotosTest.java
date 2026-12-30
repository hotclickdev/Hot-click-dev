package com.hotclick.service.solicitud;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.SupabaseStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Hallazgo 2: las fotos de solicitudes sin cuenta van a privado, pasan por el filtro y solo se sirven firmadas. */
class SolicitudServicioFotosTest {
    private static final String CLAVE_PRUEBA = "valor-de-prueba-sin-uso";

    private static final String NOMBRE = "123e4567-e89b-12d3-a456-426614174000.jpg";
    private ImageModerationService moderacion;
    private SupabaseStorageService storage;
    private SolicitudServicioFotos fotos;
    private long ahora = 1_000_000L;

    @BeforeEach
    void setUp() {
        moderacion = mock(ImageModerationService.class);
        storage = mock(SupabaseStorageService.class);
        fotos = new SolicitudServicioFotos(moderacion, storage);
        fotos.secret = CLAVE_PRUEBA;
        fotos.appUrl = "https://hotclick.test/";
        fotos.relojSegundos = () -> ahora;
    }

    @Test
    @DisplayName("la subida va al bucket privado por el filtro (origen SOLICITUD) y devuelve una referencia, no una URL pública")
    void subirVaAPrivadoYAlFiltro() throws Exception {
        var file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});
        when(moderacion.subirPrivadaModerada(any(), eq(SolicitudServicioFotos.CARPETA), eq(ImageModerationService.ORIGEN_SOLICITUD)))
            .thenReturn(SolicitudServicioFotos.CARPETA + "/" + NOMBRE);

        String ref = fotos.subir(file);

        assertThat(ref).isEqualTo("/api/servicios/fotos/" + NOMBRE);
        assertThat(SolicitudServicioFotos.esReferencia(ref)).isTrue();
        verify(storage, never()).subirImagen(any(), anyString());
    }

    @Test
    @DisplayName("URL firmada: abre con firma vigente; vencida, alterada o de otra foto no abre")
    void firma() {
        when(storage.leerPrivado(SolicitudServicioFotos.CARPETA + "/" + NOMBRE)).thenReturn(new byte[] {7});
        Map<String, String> q = query(fotos.urlFirmada(NOMBRE));
        assertThat(fotos.urlFirmada(NOMBRE)).startsWith("https://hotclick.test/api/servicios/fotos/" + NOMBRE + "?e=");

        assertThat(fotos.leerFirmada(NOMBRE, q.get("e"), q.get("s"))).containsExactly(7);
        assertThat(fotos.firmaValida("223e4567-e89b-12d3-a456-426614174000.jpg", q.get("e"), q.get("s"))).isFalse();
        assertThat(fotos.firmaValida(NOMBRE, String.valueOf(Long.parseLong(q.get("e")) + 60), q.get("s"))).isFalse();
        assertThat(fotos.firmaValida(NOMBRE, q.get("e"), q.get("s").replace('a', 'b').replace('1', '2'))).isFalse();
        assertThat(fotos.firmaValida(NOMBRE, q.get("e"), null)).isFalse();
        assertThat(fotos.firmaValida("../x.jpg", q.get("e"), q.get("s"))).isFalse();

        ahora += 16 * 60; // pasó la vida de 15 minutos
        assertThatThrownBy(() -> fotos.leerFirmada(NOMBRE, q.get("e"), q.get("s")))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("al listar: ADMIN recibe todas firmadas; el dueño no recibe las rechazadas; URLs viejas quedan igual")
    void firmarFotos() {
        String otra = "223e4567-e89b-12d3-a456-426614174000.png";
        ImagenModerada rechazada = new ImagenModerada();
        rechazada.setEstado(ImagenModerada.RECHAZADA);
        when(moderacion.porClavePrivada(SolicitudServicioFotos.CARPETA + "/" + otra)).thenReturn(Optional.of(rechazada));
        when(moderacion.porClavePrivada(SolicitudServicioFotos.CARPETA + "/" + NOMBRE)).thenReturn(Optional.empty());
        String json = "[\"/api/servicios/fotos/" + NOMBRE + "\",\"/api/servicios/fotos/" + otra
            + "\",\"https://viejo.test/a.jpg\"]";

        String admin = fotos.firmarFotos(json, true);
        String dueno = fotos.firmarFotos(json, false);

        assertThat(admin).contains(NOMBRE + "?e=").contains(otra + "?e=").contains("https://viejo.test/a.jpg");
        assertThat(dueno).contains(NOMBRE + "?e=").doesNotContain(otra).contains("https://viejo.test/a.jpg");
        assertThat(fotos.firmarFotos(null, true)).isNull();
    }

    @Test
    @DisplayName("al borrar: privada y pública vieja sí; rechazada por el filtro, URL ajena y otra carpeta no")
    void eliminarFotos() {
        String otra = "223e4567-e89b-12d3-a456-426614174000.png";
        ImagenModerada rechazada = new ImagenModerada();
        rechazada.setEstado(ImagenModerada.RECHAZADA);
        when(moderacion.porClavePrivada(SolicitudServicioFotos.CARPETA + "/" + otra)).thenReturn(Optional.of(rechazada));
        when(storage.claveDeUrlPublica("https://bucket.test/Servicios/Solicitudes/a.jpg")).thenReturn("Servicios/Solicitudes/a.jpg");
        when(storage.claveDeUrlPublica("https://bucket.test/productos/b.jpg")).thenReturn("productos/b.jpg");

        fotos.eliminarFotos("[\"/api/servicios/fotos/" + NOMBRE + "\",\"/api/servicios/fotos/" + otra
            + "\",\"https://bucket.test/Servicios/Solicitudes/a.jpg\",\"https://bucket.test/productos/b.jpg\",\"https://otro.test/c.jpg\"]");
        fotos.eliminarFotos(null);
        fotos.eliminarFotos("no es json");

        verify(storage, times(1)).eliminarPrivado(anyString());
        verify(storage).eliminarPrivado(SolicitudServicioFotos.CARPETA + "/" + NOMBRE);
        verify(moderacion).olvidarPrivada(SolicitudServicioFotos.CARPETA + "/" + NOMBRE);
        verify(storage, times(1)).eliminarPublico(anyString());
        verify(storage).eliminarPublico("Servicios/Solicitudes/a.jpg");
    }

    @Test
    @DisplayName("subida WebP: misma ruta privada con UUID, referencia válida y URL firmada que sirve la imagen")
    void subirWebp() throws Exception {
        String webp = NOMBRE.replace(".jpg", ".webp");
        var file = new MockMultipartFile("file", "a.webp", "image/webp", new byte[] {1});
        when(moderacion.subirPrivadaModerada(any(), eq(SolicitudServicioFotos.CARPETA), eq(ImageModerationService.ORIGEN_SOLICITUD)))
            .thenReturn(SolicitudServicioFotos.CARPETA + "/" + webp);
        when(storage.leerPrivado(SolicitudServicioFotos.CARPETA + "/" + webp)).thenReturn(new byte[] {9});

        String ref = fotos.subir(file);

        assertThat(ref).isEqualTo("/api/servicios/fotos/" + webp);
        assertThat(SolicitudServicioFotos.esReferencia(ref)).isTrue();
        Map<String, String> q = query(fotos.urlFirmada(webp));
        assertThat(fotos.leerFirmada(webp, q.get("e"), q.get("s"))).containsExactly(9);
    }

    private static Map<String, String> query(String url) {
        Map<String, String> m = new HashMap<>();
        for (String par : URI.create(url).getRawQuery().split("&")) {
            String[] kv = par.split("=", 2);
            m.put(kv[0], java.net.URLDecoder.decode(kv[1], java.nio.charset.StandardCharsets.UTF_8));
        }
        return m;
    }
}
