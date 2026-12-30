package com.hotclick.service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Retos pendientes en memoria (uno por clave): cada uno vence a los {@code ttl} de guardarse y el total tiene un
 * tope; al llegar al tope se descartan los más viejos. De un solo uso: {@link #sacar} lo entrega y lo borra.
 *
 * Todos los retos duran lo mismo y el mapa conserva el orden de guardado, así que los más viejos (y los primeros en
 * vencer) están siempre al principio: limpiar es recorrer solo esa punta, sin barrer el mapa entero.
 */
public final class RetosPendientes<V> {

    private record Entrada<V>(V valor, long venceNs) {}

    private final Map<String, Entrada<V>> mapa = new LinkedHashMap<>();
    private final long ttlNs;
    private final int maximo;
    private final LongSupplier relojNs;
    private long descartadosPorTope;

    public RetosPendientes(Duration ttl, int maximo) {
        this(ttl, maximo, System::nanoTime);
    }

    /** El reloj es monótono (nanosegundos); se inyecta para probar el vencimiento sin esperar. */
    RetosPendientes(Duration ttl, int maximo, LongSupplier relojNs) {
        if (ttl.isZero() || ttl.isNegative() || maximo < 1) throw new IllegalArgumentException("ttl y tope deben ser positivos");
        this.ttlNs = ttl.toNanos();
        this.maximo = maximo;
        this.relojNs = relojNs;
    }

    /** Guarda el reto (reemplaza el que hubiera con la misma clave). Antes limpia los vencidos y, si hace falta, los más viejos. */
    public synchronized void guardar(String clave, V valor) {
        long ahora = relojNs.getAsLong();
        purgarVencidos(ahora);
        mapa.remove(clave);
        while (mapa.size() >= maximo) {
            var viejo = mapa.keySet().iterator();
            viejo.next();
            viejo.remove();
            descartadosPorTope++;
        }
        mapa.put(clave, new Entrada<>(valor, ahora + ttlNs));
    }

    /** Entrega y borra el reto; null si no hay o ya venció (el vencido se borra igual). */
    public synchronized V sacar(String clave) {
        Entrada<V> e = mapa.remove(clave);
        if (e == null || relojNs.getAsLong() - e.venceNs() >= 0) return null;
        return e.valor();
    }

    /** Borra los vencidos y devuelve cuántos eran. */
    public synchronized int purgarVencidos() {
        return purgarVencidos(relojNs.getAsLong());
    }

    public synchronized int tamano() {
        return mapa.size();
    }

    /** Cuántos retos vigentes se descartaron por llegar al tope (para ver si alguien está inundando). */
    public synchronized long descartadosPorTope() {
        return descartadosPorTope;
    }

    private int purgarVencidos(long ahora) {
        int n = 0;
        var it = mapa.values().iterator();
        while (it.hasNext() && ahora - it.next().venceNs() >= 0) {
            it.remove();
            n++;
        }
        return n;
    }
}
