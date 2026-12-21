package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;

/**
 * Escrituras y lecturas paginadas de las obligaciones, aparte de la lógica del ciclo y de la vista (que recorren listas
 * ya cargadas). Sin bucles acá: cada método es una sola llamada al repositorio. Clase simple, la crean los servicios
 * con su propio repositorio.
 */
final class ObligacionFacturaAcceso {

    private final ObligacionFacturaPedidoRepository repo;

    ObligacionFacturaAcceso(ObligacionFacturaPedidoRepository repo) { this.repo = repo; }

    ObligacionFacturaPedido guardar(ObligacionFacturaPedido o) { return repo.save(o); }

    /** Las más recientemente tocadas, con tope. */
    List<ObligacionFacturaPedido> recientes(int max) {
        return repo.findAll(PageRequest.of(0, max, Sort.by("actualizadoEn").descending())).getContent();
    }
}
