package com.hotclick.repository;

import com.hotclick.model.Plugin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PluginRepository extends JpaRepository<Plugin, Long> {

    List<Plugin> findByEmpresaIdOrderByFechaCreacionDesc(Long empresaId);

    @Query("SELECT p FROM Plugin p JOIN FETCH p.empresa WHERE p.empresa.id = :empresaId AND p.activo = true ORDER BY p.nombre ASC")
    List<Plugin> findByEmpresaIdAndActivoTrueOrderByNombreAsc(@Param("empresaId") Long empresaId);
}
