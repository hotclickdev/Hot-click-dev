package com.hotclick.service.storage;

import com.hotclick.service.SupabaseStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("MiniaturaImagenService: miniatura WebP por convención de nombre")
class MiniaturaImagenServiceTest {

    static final String PREFIJO = "https://bucket.example/pub";
    static final String CLAVE = "productos/0a1b2c3d-1111-2222-3333-444455556666.webp";
    static final String CLAVE_MINI = "productos/0a1b2c3d-1111-2222-3333-444455556666_t.webp";

    SupabaseStorageService storage;
    MiniaturaImagenService servicio;
    byte[] foto;

    @BeforeEach
    void preparar() throws Exception {
        storage = mock(SupabaseStorageService.class);
        servicio = new MiniaturaImagenService(storage);
        foto = WebpInspectorTest.recurso("foto.webp");
        when(storage.prefijoUrlPublica()).thenReturn(PREFIJO);
        when(storage.claveDeUrlPublica(PREFIJO + "/" + CLAVE)).thenReturn(CLAVE);
        when(storage.leerPublico(CLAVE)).thenReturn(foto);
    }

    private MockMultipartFile thumb(byte[] b) {
        return new MockMultipartFile("thumb", "t.webp", "image/webp", b);
    }

    @Test
    @DisplayName("guarda la miniatura en <clave>_t.webp, sin cambiar el esquema")
    void guarda() throws Exception {
        String url = servicio.subir(PREFIJO + "/" + CLAVE, thumb(foto));
        assertThat(url).isEqualTo(PREFIJO + "/" + CLAVE_MINI);
        verify(storage).subirMiniaturaPublica(any(byte[].class), org.mockito.ArgumentMatchers.eq(CLAVE_MINI));
    }

    @Test
    @DisplayName("idempotente: si la miniatura ya existe no se sobrescribe")
    void idempotente() throws Exception {
        when(storage.existePublico(CLAVE_MINI)).thenReturn(true);
        assertThat(servicio.subir(PREFIJO + "/" + CLAVE, thumb(foto))).endsWith("_t.webp");
        verify(storage, never()).subirMiniaturaPublica(any(), anyString());
    }

    @Test
    @DisplayName("una foto vieja en JPG o una URL ajena no admite miniatura")
    void sinMiniatura() {
        when(storage.claveDeUrlPublica("https://otro.example/x.webp")).thenReturn(null);
        when(storage.claveDeUrlPublica(PREFIJO + "/productos/viejo.jpg")).thenReturn("productos/viejo.jpg");
        assertThatThrownBy(() -> servicio.subir("https://otro.example/x.webp", thumb(foto)))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(MiniaturaImagenService.MSG_SIN_MINIATURA);
        assertThatThrownBy(() -> servicio.subir(PREFIJO + "/productos/viejo.jpg", thumb(foto)))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(MiniaturaImagenService.MSG_SIN_MINIATURA);
        verify(storage, never()).subirMiniaturaPublica(any(), anyString());
    }

    @Test
    @DisplayName("rechaza miniaturas que no son WebP, son animadas o pesan de más")
    void rechazos() throws Exception {
        assertThatThrownBy(() -> servicio.subir(PREFIJO + "/" + CLAVE, thumb(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20})))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.subir(PREFIJO + "/" + CLAVE, thumb(WebpInspectorTest.recurso("animada.webp"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.subir(PREFIJO + "/" + CLAVE, thumb(new byte[MiniaturaImagenService.MAX_BYTES_MINIATURA + 1])))
            .isInstanceOf(IllegalArgumentException.class);
        verify(storage, never()).subirMiniaturaPublica(any(), anyString());
    }

    @Test
    @DisplayName("convención de nombre de la miniatura")
    void convencion() {
        assertThat(StorageUrlHelper.claveMiniatura(CLAVE)).isEqualTo(CLAVE_MINI);
        assertThat(StorageUrlHelper.claveMiniatura(CLAVE_MINI)).isNull();
        assertThat(StorageUrlHelper.claveMiniatura("productos/a.jpg")).isNull();
    }
}
