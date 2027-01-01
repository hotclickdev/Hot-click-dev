package com.hotclick.service.copilot;

import com.hotclick.security.RateLimiter;

import java.util.HashMap;
import java.util.Map;

/** Limitador de prueba: contadores en memoria, sin ventanas de tiempo (cada prueba arranca de cero). */
class RateLimiterEnMemoria extends RateLimiter {
    final Map<String, Integer> cuentas = new HashMap<>();

    RateLimiterEnMemoria() { super(null); }

    @Override public boolean tryAcquire(String key, int max, int ventana) { return cuentas.merge(key, 1, Integer::sum) <= max; }
    @Override public boolean tryAcquireEstricto(String key, int max, int ventana) { return tryAcquire(key, max, ventana); }
    @Override public int registrar(String key, int ventana) { return cuentas.merge(key, 1, Integer::sum); }
    @Override public boolean alcanzoLimite(String key, int max, int ventana) { return cuentas.getOrDefault(key, 0) >= max; }
    @Override public boolean alcanzoLimiteEstricto(String key, int max, int ventana) { return alcanzoLimite(key, max, ventana); }
    @Override public int registrarEstricto(String key, int ventana) { return registrar(key, ventana); }
    @Override public void liberar(String key) { cuentas.remove(key); }
}
