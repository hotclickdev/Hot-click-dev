package com.hotclick.repository;

import com.hotclick.model.AiMensaje;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AiMensajeRepository extends JpaRepository<AiMensaje, Long> {

    /**
     * Los mensajes MÁS RECIENTES primero (desempate por id) de UN usuario del negocio. Quien arma historial debe
     * invertir la lista. {@code incluirSinUsuario} (solo el dueño) suma los mensajes anteriores a V305, que no
     * tienen autor.
     */
    @Query("select m from AiMensaje m where m.empresa.id = :empresaId "
        + "and (m.usuarioId = :usuarioId or (:incluirSinUsuario = true and m.usuarioId is null)) "
        + "order by m.fechaCreacion desc, m.id desc")
    List<AiMensaje> recientesDelUsuario(@Param("empresaId") Long empresaId,
                                        @Param("usuarioId") Long usuarioId,
                                        @Param("incluirSinUsuario") boolean incluirSinUsuario,
                                        Pageable pageable);

    @Modifying
    @Query("delete from AiMensaje m where m.empresa.id = :empresaId "
        + "and (m.usuarioId = :usuarioId or (:incluirSinUsuario = true and m.usuarioId is null))")
    void borrarDelUsuario(@Param("empresaId") Long empresaId,
                          @Param("usuarioId") Long usuarioId,
                          @Param("incluirSinUsuario") boolean incluirSinUsuario);

    void deleteByEmpresaId(Long empresaId);
}
