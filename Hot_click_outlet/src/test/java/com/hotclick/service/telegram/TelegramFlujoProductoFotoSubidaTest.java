package com.hotclick.service.telegram;

import com.hotclick.dto.TelegramFlujoEstado;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.TelegramClienteBotService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * subirFotoAlBorrador: detecta la extensión/MIME real por magic bytes (JPEG/PNG/WebP)
 * antes de subir — no todo lo que llega es telegram.jpg.
 */
@DisplayName("Telegram: subida de foto del borrador con formato real")
class TelegramFlujoProductoFotoSubidaTest {

    private static final long CHAT_ID = 900_000_002L;

    private static TelegramFlujoProductoFotoHelper helperConMocks(TelegramClienteBotService bot,
                                                                 ImageModerationService moderacion) {
        TelegramFlujoProductoFotoHelper helper = new TelegramFlujoProductoFotoHelper();
        org.springframework.test.util.ReflectionTestUtils.setField(helper, "bot", bot);
        org.springframework.test.util.ReflectionTestUtils.setField(helper, "moderacion", moderacion);
        org.springframework.test.util.ReflectionTestUtils.setField(helper, "support",
                mock(TelegramFlujoSupport.class));
        org.springframework.test.util.ReflectionTestUtils.setField(helper, "ui",
                mock(TelegramFlujoProductoUiHelper.class));
        return helper;
    }

    private static TelegramFlujoEstado estadoYVinculacion(TelegramVinculacion vl) {
        when(vl.getChatId()).thenReturn(CHAT_ID);
        return new TelegramFlujoEstado();
    }

    private static byte[] jpegBytes()  { return new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2}; }
    private static byte[] pngBytes()   { return new byte[] {(byte) 0x89, 'P', 'N', 'G', 1, 2}; }
    private static byte[] webpBytes()  { return new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 1}; }
    private static byte[] gifBytes()   { return new byte[] {'G', 'I', 'F', '8', '9', 'a', 1, 2}; }

    @Test
    @DisplayName("JPEG sube como telegram.jpg image/jpeg")
    void subeJpeg() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(jpegBytes());
        when(moderacion.subirDescargada(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("https://supabase/productos/telegram/x.jpg");
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        verify(moderacion).subirDescargada(any(), eq("telegram.jpg"), eq("image/jpeg"),
                eq("productos/telegram"), eq("TELEGRAM"));
    }

    @Test
    @DisplayName("PNG enviado como documento sube como telegram.png image/png")
    void pngComoDocumento() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(pngBytes());
        when(moderacion.subirDescargada(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("https://supabase/productos/telegram/x.png");
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        verify(moderacion).subirDescargada(any(), eq("telegram.png"), eq("image/png"),
                eq("productos/telegram"), eq("TELEGRAM"));
    }

    @Test
    @DisplayName("WebP sube como telegram.webp image/webp")
    void subeWebp() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(webpBytes());
        when(moderacion.subirDescargada(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("https://supabase/productos/telegram/x.webp");
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        verify(moderacion).subirDescargada(any(), eq("telegram.webp"), eq("image/webp"),
                eq("productos/telegram"), eq("TELEGRAM"));
    }

    @Test
    @DisplayName("GIF sube como telegram.gif image/gif")
    void subeGif() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(gifBytes());
        when(moderacion.subirDescargada(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("https://supabase/productos/telegram/x.gif");
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        verify(moderacion).subirDescargada(any(), eq("telegram.gif"), eq("image/gif"),
                eq("productos/telegram"), eq("TELEGRAM"));
    }

    @Test
    @DisplayName("La URL subida se agrega a las fotos del borrador")
    void urlSeAgregaAlBorrador() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(pngBytes());
        when(moderacion.subirDescargada(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("https://supabase/productos/telegram/x.png");
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        org.junit.jupiter.api.Assertions.assertEquals(1, e.getDraftSeguro().getFotos().size());
    }

    @Test
    @DisplayName("Contenido que no coincide con ningún formato conocido se rechaza sin subir")
    void contenidoDesconocido() throws Exception {
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        ImageModerationService moderacion = mock(ImageModerationService.class);
        when(bot.descargarArchivo(anyString(), anyLong())).thenReturn(new byte[] {1, 2, 3, 4, 5});
        TelegramVinculacion vl = mock(TelegramVinculacion.class);
        TelegramFlujoEstado e = estadoYVinculacion(vl);
        TelegramFlujoProductoFotoHelper helper = helperConMocks(bot, moderacion);

        helper.subirFotoAlBorrador(vl, e, "fid");

        verify(moderacion, never()).subirDescargada(any(), anyString(), anyString(), anyString(), anyString());
        org.junit.jupiter.api.Assertions.assertTrue(e.getDraftSeguro().getFotos().isEmpty());
    }
}
