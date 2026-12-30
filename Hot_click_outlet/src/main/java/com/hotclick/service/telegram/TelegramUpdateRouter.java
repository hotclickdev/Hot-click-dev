package com.hotclick.service.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.repository.TelegramVinculacionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.locks.ReentrantLock;


@Service
public class TelegramUpdateRouter {

    @Autowired private TelegramMessageHandler  messageHandler;
    @Autowired private TelegramCallbackHandler callbackHandler;
    @Autowired private TelegramVinculacionRepository vinculacionRepository;
    @Autowired private TelegramUpdateDedup dedup;

    /** TG3: candados por franjas (memoria acotada, sin purga): mismo chat → mismo candado.
     *  Candado explícito: esperar la red/BD no retiene el hilo portador (hilos virtuales). */
    static final int FRANJAS = 256;
    private final ReentrantLock[] candados = new ReentrantLock[FRANJAS];

    {
        for (int i = 0; i < FRANJAS; i++) candados[i] = new ReentrantLock();
    }

    ReentrantLock candado(long chatId) {
        return candados[Math.floorMod(Long.hashCode(chatId), FRANJAS)];
    }

    public void procesarUpdate(JsonNode update) {
        if (update == null) return;
        if (update.hasNonNull("update_id") && !dedup.esNuevo(update.get("update_id").asLong())) return;
        Long chatId = chatDe(update);
        if (chatId == null) {
            despachar(update);
            return;
        }
        ReentrantLock lock = candado(chatId);
        lock.lock();
        try {
            despachar(update);
        } finally {
            lock.unlock();
        }
    }

    private void despachar(JsonNode update) {
        try {
            if (update.hasNonNull("callback_query")) {
                callbackHandler.procesarCallback(update.get("callback_query"));
            } else if (update.hasNonNull("message")) {
                messageHandler.procesarMensaje(update.get("message"));
            }
        } finally {
            TelegramVinculacion v = TelegramTurno.cerrarYTomarSiDirty();
            if (v != null && v.getId() != null) {
                vinculacionRepository.save(v);
            }
        }
    }

    private static Long chatDe(JsonNode update) {
        JsonNode msg = update.hasNonNull("callback_query")
            ? update.get("callback_query").path("message")
            : update.path("message");
        long id = msg.path("chat").path("id").asLong(0);
        return id == 0 ? null : id;
    }
}
