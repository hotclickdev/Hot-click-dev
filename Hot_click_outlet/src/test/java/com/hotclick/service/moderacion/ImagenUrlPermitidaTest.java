package com.hotclick.service.moderacion;

import com.hotclick.service.ImageModerationService;
import com.hotclick.service.catalogo.CatalogoImageRelocationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ImagenUrlPermitidaTest {

    private static final String UUID_OK = "123e4567-e89b-12d3-a456-426614174000";
    private ImageModerationService moderacion;
    private CatalogoImageRelocationService reubicador;
    private ImagenUrlPermitida v;

    @BeforeEach
    void setUp() {
        moderacion = mock(ImageModerationService.class);
        reubicador = mock(CatalogoImageRelocationService.class);
        when(moderacion.clavePublicaUsable("productos/registrada.jpg")).thenReturn(true);
        when(moderacion.enRevisionUsable(UUID_OK)).thenReturn(true);
        v = new ImagenUrlPermitida("https://bucket.test/media/", moderacion, reubicador);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private static void como(String rol) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("u", null, List.of(new SimpleGrantedAuthority(rol))));
    }

    @Test
    @DisplayName("acepta solo fotos del bucket registradas y moderadas, y la URL 'en revisión' de una fila viva")
    void permitidas() {
        assertThat(v.validar("https://bucket.test/media/productos/registrada.jpg", (String) null))
            .isEqualTo("https://bucket.test/media/productos/registrada.jpg");
        assertThat(v.validar("/api/public/imagenes/" + UUID_OK, (String) null)).isNotNull();
        assertThat(v.validar(null, (String) null)).isNull();
        assertThat(v.validar("", (String) null)).isEmpty();
    }

    @Test
    @DisplayName("una URL del bucket con el prefijo correcto pero NO registrada por el sistema se rechaza")
    void bucketNoRegistradaSeRechaza() {
        String url = "https://bucket.test/media/Servicios/Solicitudes/subida-por-otra-via.jpg";
        assertThatThrownBy(() -> v.validar(url, (String) null)).isInstanceOf(IllegalArgumentException.class);
        verify(moderacion).clavePublicaUsable("Servicios/Solicitudes/subida-por-otra-via.jpg");
    }

    @Test
    @DisplayName("la URL 'en revisión' de una fila inexistente, privada o rechazada se rechaza")
    void enRevisionDesconocida() {
        assertThatThrownBy(() -> v.validar("/api/public/imagenes/223e4567-e89b-12d3-a456-426614174000", (String) null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("rechaza URLs externas y trucos de host")
    void externas() {
        for (String u : List.of("https://evil.test/a.jpg", "https://bucket.test/mediaX/a.jpg",
                "https://bucket.test/media.evil.test/a.jpg", "https://bucket.test/media/../x.jpg",
                "https://bucket.test/media@evil.test/a.jpg", "javascript:alert(1)",
                "https://bucket.test/media/productos/registrada.jpg?x=1",
                "/api/public/imagenes/no-es-uuid", "http://bucket.test/media/a.jpg")) {
            assertThatThrownBy(() -> v.validar(u, (String) null)).as(u).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(reubicador);
    }

    @Test
    @DisplayName("una URL vieja que el campo ya tenía se acepta (editar no se rompe)")
    void legado() {
        assertThat(v.validar("https://images.unsplash.com/x.jpg", "https://images.unsplash.com/x.jpg"))
            .isEqualTo("https://images.unsplash.com/x.jpg");
    }

    @Test
    @DisplayName("ADMIN con URL https externa: se descarga y pasa por la subida normal; nunca se guarda el enlace")
    void adminDescargaYModera() {
        como("ROLE_ADMIN");
        when(reubicador.reubicarImagenEnS3("https://images.test/x.jpg"))
            .thenReturn("https://bucket.test/media/productos/import/nueva.jpg");
        assertThat(v.validar("https://images.test/x.jpg", (String) null))
            .isEqualTo("https://bucket.test/media/productos/import/nueva.jpg");

        when(reubicador.reubicarImagenEnS3("https://images.test/rota.jpg")).thenReturn(null);
        assertThatThrownBy(() -> v.validar("https://images.test/rota.jpg", (String) null))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(ImagenUrlPermitida.MENSAJE_DESCARGA);
        assertThatThrownBy(() -> v.validar("http://images.test/x.jpg", (String) null))
            .isInstanceOf(IllegalArgumentException.class);
        // Una URL de nuestro bucket no registrada no se "re-descarga" para blanquearla.
        assertThatThrownBy(() -> v.validar("https://bucket.test/media/otra.jpg", (String) null))
            .isInstanceOf(IllegalArgumentException.class);
        verify(reubicador, never()).reubicarImagenEnS3("https://bucket.test/media/otra.jpg");
    }

    @Test
    @DisplayName("un vendedor no puede guardar URLs externas (ni se descargan)")
    void vendedorNoDescarga() {
        como("ROLE_EMPRENDEDOR");
        assertThatThrownBy(() -> v.validar("https://images.test/x.jpg", (String) null))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(ImagenUrlPermitida.MENSAJE);
        verify(reubicador, never()).reubicarImagenEnS3(anyString());
    }

    @Test
    @DisplayName("sin AWS_S3_PUBLIC_URL o sin servicio de moderación no acepta URLs absolutas (fail-closed)")
    void sinConfig() {
        assertThat(new ImagenUrlPermitida("", moderacion, reubicador).esPermitida("https://x.test/a.jpg")).isFalse();
        assertThat(new ImagenUrlPermitida("https://bucket.test/media", null, null)
            .esPermitida("https://bucket.test/media/productos/registrada.jpg")).isFalse();
    }
}
