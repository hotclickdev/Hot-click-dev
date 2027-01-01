package com.hotclick.repository;

import com.hotclick.model.ContenidoSubida;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ContenidoSubidaRepository extends JpaRepository<ContenidoSubida, Long> {

    Optional<ContenidoSubida> findByEmpresaIdAndClave(Long empresaId, String clave);

    Optional<ContenidoSubida> findByClave(String clave);

    boolean existsByEmpresaIdAndSha256AndVeredicto(Long empresaId, String sha256, String veredicto);

    /** Videos que cuentan para el cupo del plan: todo menos lo rechazado (lo borrado ya no tiene fila). */
    long countByEmpresaIdAndTipoAndVeredictoNot(Long empresaId, String tipo, String veredicto);

    /** Videos subidos hace más de un día que ningún contenido usa: se borran del bucket y de la tabla. */
    @Query("SELECT s FROM ContenidoSubida s WHERE s.tipo = 'VIDEO' AND s.veredicto <> 'RECHAZADA' AND s.creadoEn < :limite "
        + "AND NOT EXISTS (SELECT 1 FROM Contenido c WHERE c.videoClave = s.clave) ORDER BY s.creadoEn")
    List<ContenidoSubida> huerfanasAntesDe(@Param("limite") LocalDateTime limite, Pageable pageable);
}
