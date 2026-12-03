package com.hotclick.service.incident;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Hallazgo 1 (auditoría 2026-12-01): borradores internos del bot de incidentes. Nada sale a GitHub:
 * un ADMIN los lee en {@code /api/admin/observabilidad/incidentes/propuestas} y, si sirven, crea la
 * rama y el PR a mano. Solo memoria (se pierden al reiniciar) y con tope para no crecer sin límite.
 * Todo el texto viene de un evento externo y de un modelo: es no confiable y nunca se ejecuta.
 */
@Component
public class IncidentPropuestaStore {

    static final int MAX_PROPUESTAS = 20;

    public record Propuesta(long id, LocalDateTime creada, String titulo, String archivo,
                            String analisis, String causaRaiz, String descripcionFix,
                            String codigoPropuesto, String sentryUrl) {}

    private final Deque<Propuesta> propuestas = new ArrayDeque<>();
    private final AtomicLong secuencia = new AtomicLong();

    public synchronized Propuesta guardar(String titulo, String archivo, String analisis, String causaRaiz,
                                          String descripcionFix, String codigoPropuesto, String sentryUrl) {
        Propuesta p = new Propuesta(secuencia.incrementAndGet(), LocalDateTime.now(), titulo, archivo,
            analisis, causaRaiz, descripcionFix, codigoPropuesto, sentryUrl);
        propuestas.addFirst(p);
        while (propuestas.size() > MAX_PROPUESTAS) propuestas.removeLast();
        return p;
    }

    public synchronized List<Propuesta> listar() {
        return new ArrayList<>(propuestas);
    }
}
