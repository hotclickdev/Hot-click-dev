package com.hotclick.service;

import com.hotclick.service.GoogleVisionService.VisionResult;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Búsqueda por foto: elección del proveedor")
class BusquedaFotoVisionTest {

    private static final byte[] FOTO = png(2000, 1500);

    private static byte[] png(int ancho, int alto) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private final ClaudeVisionService claude = mock(ClaudeVisionService.class);
    private final GoogleVisionService google = mock(GoogleVisionService.class);
    private final VisionResult deClaude = new VisionResult();
    private final VisionResult deGoogle = new VisionResult();

    @BeforeEach
    void preparar() {
        when(claude.estaConfigurada()).thenReturn(true);
        when(google.estaConfigurada()).thenReturn(true);
        when(claude.analizar(any())).thenReturn(deClaude);
        when(google.analizar(anyString())).thenReturn(deGoogle);
    }

    private BusquedaFotoVision con(String proveedor, boolean respaldo) {
        return new BusquedaFotoVision(claude, google, proveedor, respaldo);
    }

    @ParameterizedTest
    @ValueSource(strings = { "claude", " CLAUDE ", "", "otro" })
    @DisplayName("Claude es el principal, también con un valor desconocido")
    void claudePorDefecto(String proveedor) {
        assertThat(con(proveedor, true).analizar(FOTO)).isSameAs(deClaude);
        verify(google, never()).analizar(anyString());
    }

    @Test
    @DisplayName("Si Claude falla, la foto no va a Google aunque exista su clave, salvo con el respaldo encendido")
    void respaldoSoloEncendido() {
        deClaude.fallo = true;
        assertThat(con("claude", false).analizar(FOTO)).isSameAs(deClaude);
        verify(google, never()).analizar(anyString());

        assertThat(con("claude", true).analizar(FOTO)).isSameAs(deGoogle);
    }

    @Test
    @DisplayName("Respaldo encendido sin clave de Google: queda el fallo de Claude")
    void respaldoSinClave() {
        deClaude.fallo = true;
        when(google.estaConfigurada()).thenReturn(false);
        assertThat(con("claude", true).analizar(FOTO)).isSameAs(deClaude);
        verify(google, never()).analizar(anyString());
    }

    @Test
    @DisplayName("Una foto ilegible no se reintenta con Google")
    void fotoIlegible() {
        when(claude.analizar(any())).thenThrow(new IllegalArgumentException("ilegible"));
        BusquedaFotoVision vision = con("claude", true);
        assertThatThrownBy(() -> vision.analizar(FOTO)).isInstanceOf(IllegalArgumentException.class);
        verify(google, never()).analizar(anyString());
    }

    @Test
    @DisplayName("Con proveedor=google no se llama a Claude")
    void soloGoogle() {
        assertThat(con("google", false).analizar(FOTO)).isSameAs(deGoogle);
        verify(claude, never()).analizar(any());
    }

    @Test
    @DisplayName("Está configurada solo si un proveedor habilitado tiene clave")
    void configurada() {
        assertThat(con("claude", false).estaConfigurada()).isTrue();
        when(claude.estaConfigurada()).thenReturn(false);
        assertThat(con("claude", false).estaConfigurada()).isFalse();
        assertThat(con("claude", true).estaConfigurada()).isTrue();
        assertThat(con("claude", true).analizar(FOTO)).isSameAs(deGoogle);
        assertThat(con("google", false).estaConfigurada()).isTrue();
    }

    @Test
    @DisplayName("Google recibe la foto reducida (JPEG de hasta 768 px), nunca los bytes originales")
    void googleRecibeLaFotoReducida() throws Exception {
        con("google", false).analizar(FOTO);
        ArgumentCaptor<String> enviado = ArgumentCaptor.forClass(String.class);
        verify(google).analizar(enviado.capture());
        byte[] bytes = Base64.getDecoder().decode(enviado.getValue());
        assertThat(bytes).isNotEqualTo(FOTO);
        assertThat(bytes[0]).isEqualTo((byte) 0xFF);
        assertThat(bytes[1]).isEqualTo((byte) 0xD8);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(Math.max(img.getWidth(), img.getHeight())).isLessThanOrEqualTo(768);
    }

    @Test
    @DisplayName("Con el respaldo, Google también recibe la foto reducida")
    void respaldoRecibeLaFotoReducida() {
        deClaude.fallo = true;
        con("claude", true).analizar(FOTO);
        ArgumentCaptor<String> enviado = ArgumentCaptor.forClass(String.class);
        verify(google).analizar(enviado.capture());
        assertThat(Base64.getDecoder().decode(enviado.getValue())).isNotEqualTo(FOTO);
    }

    @Test
    @DisplayName("Una foto ilegible con proveedor=google no llega a Google")
    void fotoIlegibleNoVaAGoogle() {
        BusquedaFotoVision vision = con("google", false);
        assertThatThrownBy(() -> vision.analizar(new byte[] { 1, 2, 3 })).isInstanceOf(IllegalArgumentException.class);
        verify(google, never()).analizar(anyString());
    }
}
