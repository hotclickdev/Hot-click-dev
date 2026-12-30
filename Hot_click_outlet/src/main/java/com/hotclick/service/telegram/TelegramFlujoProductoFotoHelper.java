package com.hotclick.service.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.dto.TelegramFlujoEstado;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.service.TelegramClienteBotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

import static com.hotclick.dto.TelegramFlujoEstado.*;
import static com.hotclick.service.telegram.TelegramFlujoSupport.*;

/**
 * Resolución y subida de fotos del alta de producto — extraído bit-idéntico de {@link TelegramFlujoProductoConfirmHelper}.
 */
@Component
class TelegramFlujoProductoFotoHelper {

    private static final Logger log = LoggerFactory.getLogger(TelegramFlujoProductoFotoHelper.class);

    private static final com.hotclick.service.storage.StorageImageValidator VALIDADOR_MAGICOS =
            new com.hotclick.service.storage.StorageImageValidator();

    @Autowired private TelegramFlujoSupport          support;
    @Autowired private TelegramClienteBotService     bot;
    @Autowired private TelegramVinculacionRepository vinculacionRepository;
    @Autowired private com.hotclick.service.ImageModerationService moderacion;
    @Autowired private TelegramFlujoProductoUiHelper ui;

    String resolverFileId(JsonNode msg) {
        if (msg.has("photo")) {
            JsonNode sizes = msg.path("photo");
            for (int i = sizes.size() - 1; i >= 0; i--) {
                long fs = sizes.get(i).path("file_size").asLong(Long.MAX_VALUE);
                if (fs <= MAX_FOTO_BYTES) return sizes.get(i).path("file_id").asText(null);
            }
            return null;
        }
        if (msg.has("document")) {
            JsonNode doc = msg.path("document");
            long fs = doc.path("file_size").asLong(Long.MAX_VALUE);
            if (fs <= MAX_FOTO_BYTES) return doc.path("file_id").asText(null);
        }
        return null;
    }

    boolean subirFotoAlBorrador(TelegramVinculacion vl, TelegramFlujoEstado e, String fileId) {
        List<String> fotos = e.getDraftSeguro().getFotos();
        bot.enviarAccionEscribiendo(vl.getChatId());
        byte[] bytes = bot.descargarArchivo(fileId, MAX_FOTO_BYTES);
        if (bytes == null) {
            bot.enviarMensaje(vl.getChatId(), "No pude descargar la foto. Mandala de nuevo, por favor.");
            return true;
        }
        try {
            String nombre = "telegram.jpg";
            String mime = "image/jpeg";
            if (bytes.length >= 4) {
                if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
                    nombre = "telegram.png";
                    mime = "image/png";
                } else if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F') {
                    nombre = "telegram.webp";
                    mime = "image/webp";
                } else if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') {
                    nombre = "telegram.gif";
                    mime = "image/gif";
                }
            }
            if (!VALIDADOR_MAGICOS.tienesMagicBytesValidos(
                    nombre.substring(nombre.lastIndexOf('.') + 1), bytes)) {
                log.warn("[telegram-flujo] foto con contenido que no coincide con su formato detectado (chat {})",
                    com.hotclick.service.telegram.TelegramTexto.chatEnmascarado(vl.getChatId()));
                bot.enviarMensaje(vl.getChatId(), "No pude guardar la foto. Probá con otra imagen.");
                return true;
            }
            String url = moderacion.subirDescargada(bytes, nombre, mime, "productos/telegram", "TELEGRAM");
            fotos.add(url);
            support.guardar(vl, e);
            bot.enviarMensaje(vl.getChatId(),
                "Foto " + fotos.size() + " recibida ✅" + (fotos.size() < MAX_FOTOS
                    ? " Podés mandar otra (máx " + MAX_FOTOS + ") o tocar *Listo*."
                    : " Tocá *Listo* para continuar."),
                ui.tecladoFotos(fotos.size()));
        } catch (Exception ex) {
            log.error("[telegram-flujo] fallo subiendo foto de chat "
                + com.hotclick.service.telegram.TelegramTexto.chatEnmascarado(vl.getChatId()), com.hotclick.service.telegram.TelegramTexto.paraLog(ex));
            bot.enviarMensaje(vl.getChatId(), "No pude guardar la foto. Probá con otra imagen.");
        }
        return true;
    }

    Optional<TelegramVinculacion> obtenerConLock(long chatId) {
        return vinculacionRepository.findWithLockByChatIdAndEstado(chatId, TelegramVinculacion.ACTIVA);
    }
}
