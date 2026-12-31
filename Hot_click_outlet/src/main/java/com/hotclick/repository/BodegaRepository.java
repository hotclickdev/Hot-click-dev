package com.hotclick.repository;

import com.hotclick.model.Bodega;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Collection;
import java.util.List;

@Repository
public interface BodegaRepository extends JpaRepository<Bodega, Long> {

    List<Bodega> findByEstado(Integer estado);

    List<Bodega> findByAdminClienteIdAndEstado(Long adminId, Integer estado);

    List<Bodega> findByNombreBodegaContainingIgnoreCaseAndEstado(String nombre, Integer estado);

    @Query("SELECT b FROM Bodega b WHERE b.empresa.id = :empresaId AND b.estado = :estado")
    List<Bodega> findByEmpresaIdAndEstado(@Param("empresaId") Long empresaId, @Param("estado") Integer estado);

    @Query("SELECT b FROM Bodega b WHERE b.empresa.id IN :empresaIds AND b.estado = :estado")
    List<Bodega> findByEmpresaIdInAndEstado(@Param("empresaIds") Collection<Long> empresaIds, @Param("estado") Integer estado);

    @Query("SELECT b FROM Bodega b WHERE b.estado = :estado AND (b.empresa.id = :empresaId OR b.empresa IS NULL)")
    List<Bodega> findByEmpresaIdOrNoEmpresaAndEstado(@Param("empresaId") Long empresaId, @Param("estado") Integer estado);

    @Query("SELECT COUNT(b) FROM Bodega b WHERE b.empresa.id = :empresaId AND b.estado = :estado")
    long countByEmpresaIdAndEstado(@Param("empresaId") Long empresaId, @Param("estado") Integer estado);

    @Query("SELECT b FROM Bodega b WHERE b.empresa.id = :empresaId AND b.estado = :estado ORDER BY b.fechaCreacion ASC")
    List<Bodega> findByEmpresaIdAndEstadoOrderByFechaCreacionAsc(@Param("empresaId") Long empresaId, @Param("estado") Integer estado);
}
