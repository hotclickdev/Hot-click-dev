package com.hotclick.service.contenido;

import com.hotclick.model.Contenido;
import com.hotclick.repository.ContenidoRepository;
import org.springframework.stereotype.Component;

/** Escrituras puntuales de un contenido (una fila por llamada, nunca en lote). */
@Component
class ContenidoPersistencia {

    private final ContenidoRepository repo;

    ContenidoPersistencia(ContenidoRepository repo) {
        this.repo = repo;
    }

    Contenido guardar(Contenido c) {
        return repo.save(c);
    }

    void eliminar(Contenido c) {
        repo.delete(c);
    }
}
