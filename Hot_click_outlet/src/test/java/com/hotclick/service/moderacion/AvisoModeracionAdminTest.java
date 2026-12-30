package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import com.hotclick.service.TelegramService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Aviso al admin por rechazos graves: solo datos internos, nunca la foto ni su URL, y con limitación. */
class AvisoModeracionAdminTest {

    private static final String URL_PUBLICA = "https://cdn.test/storage/v1/object/public/productos/abc-123.png";
    private static final String CLAVE_PUBLICA = "productos/abc-123.png";
    private static final String CLAVE_CUARENTENA = "cuarentena/def-456.png";
    private static final String UUID_FILA = "11111111-2222-3333-4444-555555555555";
    private static final byte[] BYTES = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3, 4, 5, 6, 7, 8};

    private TelegramService telegram;
    private RelojMovil reloj;
    private AvisoModeracionAdmin aviso;

    @BeforeEach
    void setUp() {
        telegram = mock(TelegramService.class);
        reloj = new RelojMovil(Instant.parse("2026-12-01T12:00:00Z"));
        aviso = new AvisoModeracionAdmin(telegram, "https://hotclick.lat/", 3, Duration.ofMinutes(15), reloj);
    }

    private static ImagenModerada fila(long id, String motivo, String modo) {
        ImagenModerada f = new ImagenModerada();
        f.setId(id);
        f.setUuid(UUID_FILA);
        f.setEstado(ImagenModerada.RECHAZADA);
        f.setMotivo(motivo);
        f.setModo(modo);
        f.setEmpresaId(42L);
        f.setUsuarioId(77L);
        f.setUrlPublica(URL_PUBLICA);
        f.setClavePublica(CLAVE_PUBLICA);
        f.setClaveCuarentena(CLAVE_CUARENTENA);
        f.setSha256("a".repeat(64));
        f.setAnalizadoEn(LocalDateTime.of(2026, 12, 1, 6, 30));
        return f;
    }

    private List<String> enviados() {
        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(telegram, atLeast(0)).enviar(cap.capture());
        return cap.getAllValues();
    }

    /** Ningún mensaje lleva la imagen, su URL, sus claves de storage, su uuid público ni sus bytes. */
    private static void sinImagen(String m) {
        assertThat(m)
            .doesNotContain(URL_PUBLICA)
            .doesNotContain(CLAVE_PUBLICA)
            .doesNotContain(CLAVE_CUARENTENA)
            .doesNotContain(UUID_FILA)
            .doesNotContain("cdn.test")
            .doesNotContain("/api/public/imagenes")
            .doesNotContain("/archivo")
            .doesNotContain("storage")
            .doesNotContain(".png")
            .doesNotContain(".jpg")
            .doesNotContain("data:image")
            .doesNotContain(Base64.getEncoder().encodeToString(BYTES))
            .doesNotContain(new String(BYTES, java.nio.charset.StandardCharsets.ISO_8859_1));
        // la única URL es la del panel "Imágenes"
        assertThat(m.split("https?://", -1)).hasSize(2);
        assertThat(m).contains("https://hotclick.lat/plataforma/moderacion/imagenes");
    }

    @Test
    @DisplayName("posible menor (modo real): tipo, fecha, id de registro, empresa, usuario y enlace al panel; sin imagen ni URL")
    void menorActivo() {
        aviso.avisar(fila(9L, PoliticaModeracionImagen.MOTIVO_MENOR, "activo"));

        List<String> m = enviados();
        assertThat(m).hasSize(1);
        String texto = m.get(0);
        sinImagen(texto);
        assertThat(texto)
            .contains("Posible menor en contexto sexual")
            .contains("2026-12-01 06:30")
            .contains("#9")
            .contains("Empresa: 42")
            .contains("Usuario: 77")
            .contains("No se envió a nadie")
            .doesNotContain("modo prueba");
        // solo se usa el canal de texto; no hay otra forma de envío
        verifyNoMoreInteractions(telegram);
    }

    @Test
    @DisplayName("modo sombra también avisa, marcado como (modo prueba)")
    void sombraMarcaPrueba() {
        aviso.avisar(fila(5L, PoliticaModeracionImagen.MOTIVO_SEXUAL, "sombra"));
        String texto = enviados().get(0);
        sinImagen(texto);
        assertThat(texto).contains("(modo prueba)").contains("Desnudez");
    }

    @Test
    @DisplayName("gore y drogas avisan; armas, odio, dudas o fotos aprobadas no")
    void soloGraves() {
        aviso.avisar(fila(1L, PoliticaModeracionImagen.MOTIVO_GORE, "activo"));
        aviso.avisar(fila(2L, PoliticaModeracionImagen.MOTIVO_DROGAS, "activo"));
        aviso.avisar(fila(3L, PoliticaModeracionImagen.MOTIVO_ARMAS, "activo"));
        aviso.avisar(fila(4L, PoliticaModeracionImagen.MOTIVO_ODIO, "activo"));
        ImagenModerada duda = fila(6L, PoliticaModeracionImagen.MOTIVO_SEXUAL, "activo");
        duda.setEstado(ImagenModerada.PENDIENTE_REVISION);
        aviso.avisar(duda);
        aviso.avisar(null);

        List<String> m = enviados();
        assertThat(m).hasSize(2);
        m.forEach(AvisoModeracionAdminTest::sinImagen);
    }

    @Test
    @DisplayName("muchos casos en poco tiempo: 3 avisos sueltos y el resto se agrupa en un resumen al cerrar la ventana")
    void agrupa() {
        for (long i = 1; i <= 10; i++) aviso.avisar(fila(i, PoliticaModeracionImagen.MOTIVO_SEXUAL, "activo"));
        aviso.avisar(fila(11L, PoliticaModeracionImagen.MOTIVO_MENOR, "sombra"));
        verify(telegram, times(3)).enviar(anyString());

        aviso.vaciarAgrupados(); // ventana todavía abierta
        verify(telegram, times(3)).enviar(anyString());

        reloj.avanzar(Duration.ofMinutes(16));
        aviso.vaciarAgrupados();
        List<String> m = enviados();
        assertThat(m).hasSize(4);
        String resumen = m.get(3);
        sinImagen(resumen);
        assertThat(resumen)
            .contains("8 rechazos graves más")
            .contains("Desnudez o contenido sexual explícito: 7")
            .contains("Posible menor en contexto sexual: 1")
            .contains("#4").contains("#11")
            .contains("(modo prueba)");

        // ventana nueva: vuelve a avisar suelto
        aviso.avisar(fila(12L, PoliticaModeracionImagen.MOTIVO_GORE, "activo"));
        assertThat(enviados()).hasSize(5);
        aviso.vaciarAgrupados();
        assertThat(enviados()).hasSize(5);
    }

    @Test
    @DisplayName("si Telegram falla, el aviso no rompe la subida")
    void fallaTelegramNoLanza() {
        doThrow(new RuntimeException("x")).when(telegram).enviar(anyString());
        aviso.avisar(fila(1L, PoliticaModeracionImagen.MOTIVO_MENOR, "activo"));
        verify(telegram).enviar(anyString());
    }

    @Test
    @DisplayName("si el envío del resumen falla, el aviso nuevo igual sale")
    void fallaResumenNoBloqueaAvisoNuevo() {
        doThrow(new RuntimeException("x")).doNothing().when(telegram).enviar(anyString());
        for (long i = 1; i <= 4; i++) aviso.avisar(fila(i, PoliticaModeracionImagen.MOTIVO_SEXUAL, "activo"));
        reloj.avanzar(Duration.ofMinutes(16));
        aviso.avisar(fila(5L, PoliticaModeracionImagen.MOTIVO_GORE, "activo"));

        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(5)).enviar(cap.capture()); // 3 sueltos + resumen (falló) + aviso suelto
        List<String> m = cap.getAllValues();
        assertThat(m.get(3)).contains("agrupados").contains("#4");
        assertThat(m.get(4)).contains("Violencia o gore");
    }

    /** Reloj de prueba que se puede adelantar. */
    private static final class RelojMovil extends Clock {
        private Instant ahora;

        RelojMovil(Instant inicio) { this.ahora = inicio; }

        void avanzar(Duration d) { ahora = ahora.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return ahora; }
    }
}
