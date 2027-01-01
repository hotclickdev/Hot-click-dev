package com.hotclick.repository;

import com.hotclick.model.MiembroEmpresa;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MiembroEmpresaRepository extends JpaRepository<MiembroEmpresa, Long> {

    /** Fetch join empresa para evitar N+1 cuando se itera los negocios del usuario. */
    @EntityGraph(attributePaths = {"empresa"})
    List<MiembroEmpresa> findByUsuarioIdAndEstado(Long usuarioId, Integer estado);

    /** Fetch join usuario para evitar N+1 cuando se lista el equipo de una empresa. */
    @EntityGraph(attributePaths = {"usuario"})
    List<MiembroEmpresa> findByEmpresaIdAndEstado(Long empresaId, Integer estado);

    Optional<MiembroEmpresa> findByUsuarioIdAndEmpresaId(Long usuarioId, Long empresaId);

    /** Todas las filas del negocio, activas o no. */
    List<MiembroEmpresa> findByEmpresaId(Long empresaId);

    Optional<MiembroEmpresa> findByUsuarioIdAndEmpresaIdAndEstado(Long usuarioId, Long empresaId, Integer estado);

    boolean existsByUsuarioIdAndEstado(Long usuarioId, Integer estado);

    boolean existsByUsuarioIdAndEmpresaIdAndEstado(Long usuarioId, Long empresaId, Integer estado);

    boolean existsByUsuarioIdAndEmpresaIdAndEstadoNot(Long usuarioId, Long empresaId, Integer estado);

    /**
     * true si la persona fue miembro de ese negocio y ya no lo es (hay fila y no está activa). Sin fila es false: los
     * dueños antiguos solo tienen {@code usuario.empresa}. Misma regla que {@code PropietarioGuard.esPropietario}.
     */
    default boolean salioDelNegocio(Long usuarioId, Long empresaId) {
        return existsByUsuarioIdAndEmpresaIdAndEstadoNot(usuarioId, empresaId, 1);
    }

    @Query("SELECT COUNT(m) FROM MiembroEmpresa m WHERE m.usuario.id = :usuarioId AND m.estado = 1")
    long countEmpresasByUsuarioId(@Param("usuarioId") Long usuarioId);

    @Query("""
        SELECT m.empresa.id, u.nombre, u.apellidoPaterno, u.telefono, u.correo
        FROM MiembroEmpresa m JOIN m.usuario u
        WHERE m.rolEnEmpresa = 'PROPIETARIO' AND m.estado = 1
        """)
    List<Object[]> propietariosParaConsola();
}
