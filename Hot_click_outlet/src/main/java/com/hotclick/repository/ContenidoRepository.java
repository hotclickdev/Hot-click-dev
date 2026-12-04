package com.hotclick.repository;

import com.hotclick.model.Contenido;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ContenidoRepository extends JpaRepository<Contenido, Long> {

    /** Condición de "tienda visible al público" (la misma del catálogo, más tienda no pausada). */
    String TIENDA_VISIBLE = "e.estadoEmpresa = 'ACTIVO' AND e.visibilidadPublica = true AND e.esPrueba = false "
        + "AND e.tiendaPausada = false AND (e.estadoPlan IS NULL OR e.estadoPlan <> 'REQUIERE_MEMBRESIA')";

    // ── Vendedor: siempre acotado a su negocio ────────────────────────────────

    Optional<Contenido> findByIdAndEmpresaId(Long id, Long empresaId);

    Page<Contenido> findByEmpresaIdOrderByActualizadoEnDesc(Long empresaId, Pageable pageable);

    /** Videos de archivo que cuentan para el cupo del plan (todo menos lo rechazado). */
    @Query("SELECT COUNT(c) FROM Contenido c WHERE c.empresaId = :empresaId AND c.videoClave IS NOT NULL "
        + "AND c.estado <> 'RECHAZADO' AND c.id <> :excluirId")
    long contarVideosActivosExcepto(@Param("empresaId") Long empresaId, @Param("excluirId") Long excluirId);

    /** Igual, contando todos los contenidos del negocio ({@code excluirId} null = ninguno). */
    default long contarVideosActivos(Long empresaId, Long excluirId) {
        return contarVideosActivosExcepto(empresaId, excluirId == null ? -1L : excluirId);
    }

    // ── Público: solo PUBLICADO de tiendas visibles ───────────────────────────

    /** {@code tipo} y {@code grupo} ("" = sin filtro). {@code grupo} es la categoría del negocio, en minúsculas. */
    @Query(value = "SELECT c FROM Contenido c, Empresa e WHERE e.id = c.empresaId AND c.estado = 'PUBLICADO' AND "
        + TIENDA_VISIBLE + " AND (:tipo = '' OR c.tipo = :tipo) AND (:grupo = '' OR LOWER(e.categoriaNegocio) = :grupo) "
        + "ORDER BY c.publicadoEn DESC, c.id DESC",
        countQuery = "SELECT COUNT(c) FROM Contenido c, Empresa e WHERE e.id = c.empresaId AND c.estado = 'PUBLICADO' AND "
            + TIENDA_VISIBLE + " AND (:tipo = '' OR c.tipo = :tipo) AND (:grupo = '' OR LOWER(e.categoriaNegocio) = :grupo)")
    Page<Contenido> findPublicos(@Param("tipo") String tipo, @Param("grupo") String grupo, Pageable pageable);

    @Query("SELECT c FROM Contenido c, Empresa e WHERE e.id = c.empresaId AND c.id = :id AND c.estado = 'PUBLICADO' AND "
        + TIENDA_VISIBLE)
    Optional<Contenido> findPublicoPorId(@Param("id") Long id);

    @Query(value = "SELECT c FROM Contenido c, Empresa e WHERE e.id = c.empresaId AND c.empresaId = :empresaId "
        + "AND c.estado = 'PUBLICADO' AND " + TIENDA_VISIBLE + " ORDER BY c.publicadoEn DESC, c.id DESC",
        countQuery = "SELECT COUNT(c) FROM Contenido c, Empresa e WHERE e.id = c.empresaId AND c.empresaId = :empresaId "
            + "AND c.estado = 'PUBLICADO' AND " + TIENDA_VISIBLE)
    Page<Contenido> findPublicosDeEmpresa(@Param("empresaId") Long empresaId, Pageable pageable);

    @Modifying
    @Query("UPDATE Contenido c SET c.vistas = c.vistas + 1 WHERE c.id = :id AND c.estado = 'PUBLICADO'")
    int sumarVista(@Param("id") Long id);

    // ── Admin ─────────────────────────────────────────────────────────────────

    Page<Contenido> findByEstadoInOrderByActualizadoEnAsc(Collection<String> estados, Pageable pageable);

    long countByEstado(String estado);

    List<Contenido> findByEmpresaId(Long empresaId);

    /** Cuántos contenidos usan este archivo de video (para no borrar el archivo si otro contenido lo usa). */
    long countByVideoClave(String videoClave);
}
