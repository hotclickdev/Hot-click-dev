package com.hotclick.repository;

import com.hotclick.model.SolicitudServicio;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SolicitudServicioRepository extends JpaRepository<SolicitudServicio, Long> {
    List<SolicitudServicio> findByUsuarioIdOrderByFechaCreacionDesc(Long usuarioId);
    List<SolicitudServicio> findAllByOrderByFechaCreacionDesc();
    List<SolicitudServicio> findByEstadoOrderByFechaCreacionDesc(String estado);

    /** Bandeja de encargos del administrador: siempre paginada y con el usuario ya cargado. */
    @EntityGraph(attributePaths = "usuario")
    Page<SolicitudServicio> findByOrigenAndEstadoIn(String origen, Collection<String> estados, Pageable pageable);

    @EntityGraph(attributePaths = "usuario")
    Optional<SolicitudServicio> findByIdAndOrigen(Long id, String origen);
}
