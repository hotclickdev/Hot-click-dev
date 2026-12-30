package com.hotclick.repository;

import com.hotclick.model.Proveedor;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ProveedorRepository extends JpaRepository<Proveedor, Long> {

    List<Proveedor> findByEmpresa_IdAndEstadoOrderByNombreAsc(Long empresaId, Integer estado);

    List<Proveedor> findByEstadoOrderByNombreAsc(Integer estado);

    /** Proveedor solo si es del negocio indicado (de otro negocio = no encontrado). */
    Optional<Proveedor> findByIdAndEmpresa_Id(Long id, Long empresaId);
}
