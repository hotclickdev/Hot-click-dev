package com.hotclick.service.contenido;

import com.hotclick.model.ContenidoSubida;
import com.hotclick.security.RateLimiter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContenidoLimitesYHuerfanasTest {

    @Test
    @DisplayName("A3: 5 videos cada 10 min y 30 fotos por minuto, por negocio y fail-closed; si se pasa, FrecuenciaExcedidaException")
    void limitesPorEmpresa() {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquireEstricto("contenido:video:7", 5, 600)).thenReturn(true, false);
        when(rl.tryAcquireEstricto("contenido:imagen:7", 30, 60)).thenReturn(false);
        var limites = new ContenidoLimites(rl);

        limites.exigirVideo(7L);
        assertThatThrownBy(() -> limites.exigirVideo(7L))
            .isInstanceOf(ContenidoLimites.FrecuenciaExcedidaException.class)
            .satisfies(e -> assertThat(((ContenidoLimites.FrecuenciaExcedidaException) e).getReintentarSegundos()).isEqualTo(600));
        assertThatThrownBy(() -> limites.exigirImagen(7L))
            .isInstanceOf(ContenidoLimites.FrecuenciaExcedidaException.class)
            .satisfies(e -> assertThat(((ContenidoLimites.FrecuenciaExcedidaException) e).getReintentarSegundos()).isEqualTo(60));
        // Otro negocio tiene su propia clave (no comparte el contador).
        verify(rl, never()).tryAcquireEstricto(org.mockito.ArgumentMatchers.eq("contenido:video:8"), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("A3: el job borra del bucket y de la tabla las subidas huérfanas; si una falla sigue con las demás")
    void jobBorraHuerfanas() {
        var subidas = mock(ContenidoSubidaService.class);
        var almacen = mock(AlmacenVideoContenido.class);
        var flag = mock(ContenidoFlag.class);
        var a = new ContenidoSubida(7L, "contenido/videos/7/a.mp4", ContenidoSubida.VIDEO, ContenidoSubida.EN_REVISION, null);
        var b = new ContenidoSubida(7L, "contenido/videos/7/b.mp4", ContenidoSubida.VIDEO, ContenidoSubida.APROBADA, null);
        var c = new ContenidoSubida(8L, "contenido/videos/8/c.mp4", ContenidoSubida.VIDEO, ContenidoSubida.APROBADA, null);
        when(subidas.huerfanas(any(LocalDateTime.class))).thenReturn(List.of(a, b, c));
        doThrow(new IllegalStateException("bucket")).when(almacen).eliminar("contenido/videos/7/b.mp4");
        var job = new ContenidoHuerfanasJob(subidas, almacen, flag);

        assertThat(job.limpiar(LocalDateTime.now())).isEqualTo(2);
        verify(almacen).eliminar("contenido/videos/7/a.mp4");
        verify(subidas).eliminar("contenido/videos/7/a.mp4");
        verify(subidas, never()).eliminar("contenido/videos/7/b.mp4"); // si el bucket falló, la fila queda para el próximo intento
        verify(subidas).eliminar("contenido/videos/8/c.mp4");
    }

    @Test
    @DisplayName("el job no hace nada con el interruptor apagado")
    void jobApagado() {
        var subidas = mock(ContenidoSubidaService.class);
        var flag = mock(ContenidoFlag.class);
        when(flag.habilitado()).thenReturn(false);
        new ContenidoHuerfanasJob(subidas, mock(AlmacenVideoContenido.class), flag).ejecutar();
        verify(subidas, never()).huerfanas(any());
        verify(subidas, never()).eliminar(anyString());
    }
}
