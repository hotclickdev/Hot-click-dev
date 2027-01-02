package com.hotclick.repository;

import com.hotclick.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /**
     * Carga empresa + roles con JOIN FETCH (crítico para autenticación y CompanyScope con open-in-view=false).
     * IGNORA las filas ELIMINADAS (estado 3): el índice único parcial permite una ELIMINADA y una viva con el mismo
     * correo, y sin este filtro la consulta devolvía 2 filas (500). La reactivación por SALIDA_EQUIPO usa
     * {@link #findEliminadoByCorreo}.
     */
    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.empresa LEFT JOIN FETCH u.roles "
         + "WHERE u.correo = :correo AND u.estado <> 3")
    Optional<Usuario> findByCorreo(@Param("correo") String correo);

    /** Fila ELIMINADA más reciente de ese correo (puede haber varias). Solo para el camino de reactivación. */
    Optional<Usuario> findFirstByCorreoAndEstadoOrderByIdDesc(String correo, Integer estado);

    default Optional<Usuario> findEliminadoByCorreo(String correo) {
        return findFirstByCorreoAndEstadoOrderByIdDesc(correo, 3);
    }

    /** G1b: busqueda del correo sin distinguir mayusculas (sin indice nuevo; solo en el checkout manual). */
    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.empresa WHERE LOWER(u.correo) = LOWER(:correo)")
    List<Usuario> findAllByCorreoIgnoreCase(@Param("correo") String correo);

    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.empresa WHERE u.identificacion = :identificacion")
    Optional<Usuario> findByIdentificacion(@Param("identificacion") String identificacion);

    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.empresa LEFT JOIN FETCH u.roles WHERE u.clerkUserId = :clerkUserId")
    Optional<Usuario> findByClerkUserId(@Param("clerkUserId") String clerkUserId);

    /** Para endpoints que serializan el usuario con sus roles (evita LazyInitializationException). */
    @Query("SELECT u FROM Usuario u LEFT JOIN FETCH u.roles WHERE u.id = :id")
    Optional<Usuario> findByIdWithRoles(@Param("id") Long id);

    boolean existsByCorreo(String correo);

    boolean existsByIdentificacion(String identificacion);

    boolean existsByCorreoAndEstadoNot(String correo, Integer estado);

    boolean existsByIdentificacionAndEstadoNot(String identificacion, Integer estado);

    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.fechaUltimoAcceso = :fecha WHERE u.id = :id")
    void updateUltimoAcceso(@Param("id") Long id, @Param("fecha") LocalDateTime fecha);

    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.intentosFallidos = u.intentosFallidos + 1 WHERE u.id = :id")
    void incrementarIntentosFallidos(@Param("id") Long id);

    @Query("SELECT u.intentosFallidos FROM Usuario u WHERE u.id = :id")
    Optional<Integer> findIntentosFallidos(@Param("id") Long id);

    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.intentosFallidos = 0 WHERE u.id = :id")
    void resetearIntentosFallidos(@Param("id") Long id);

    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.bloqueadoHasta = :fecha WHERE u.id = :id")
    void bloquearUsuario(@Param("id") Long id, @Param("fecha") LocalDateTime fecha);

    List<Usuario> findByEstadoOrderByIdDesc(Integer estado);

    List<Usuario> findAllByOrderByIdDesc();

    List<Usuario> findTop500ByOrderByIdDesc();

    @Query("SELECT u FROM Usuario u WHERE u.empresa.id = :empresaId ORDER BY u.id DESC LIMIT 500")
    List<Usuario> findTop500ByEmpresaIdOrderByIdDesc(@Param("empresaId") Long empresaId);

    /** Para listados admin — carga roles en JOIN para evitar N+1 con roles LAZY. */
    @Query("SELECT DISTINCT u FROM Usuario u LEFT JOIN FETCH u.roles ORDER BY u.id DESC")
    List<Usuario> findAllWithRolesOrderByIdDesc();

    @Query("SELECT DISTINCT u FROM Usuario u JOIN FETCH u.roles r WHERE r.nombreRol = 'ADMIN' ORDER BY u.id DESC")
    List<Usuario> findOperadores();

    /** Cuentas con alguno de esos roles, en cualquier estado. Sin FETCH: filtrar un FETCH traería los roles incompletos. */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r WHERE r.nombreRol IN :roles")
    List<Usuario> findConAlgunRol(@Param("roles") java.util.Collection<String> roles);

    /** Solo marca el corte de sesiones, sin guardar la entidad completa: no pisa cambios simultáneos de la cuenta. */
    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.sesionesInvalidadasEn = :fecha WHERE u.id = :id")
    void marcarSesionesInvalidadas(@Param("id") Long id, @Param("fecha") java.time.LocalDateTime fecha);

    /** F3a-004: cuántos ADMIN activos hay (guarda de último admin). */
    @Query("SELECT COUNT(DISTINCT u.id) FROM Usuario u JOIN u.roles r WHERE r.nombreRol = 'ADMIN' AND u.estado = 1")
    long countAdminsActivos();

    /** F3a-004: 1 si ese usuario es ADMIN activo, 0 si no. */
    @Query("SELECT COUNT(DISTINCT u.id) FROM Usuario u JOIN u.roles r WHERE u.id = :id AND r.nombreRol = 'ADMIN' AND u.estado = 1")
    long countAdminActivoPorId(@Param("id") Long id);

    @Query("SELECT COUNT(u) FROM Usuario u WHERE u.estado = 1")
    long countUsuariosActivos();

    @Query("SELECT COUNT(u) FROM Usuario u WHERE u.estado = 0")
    long countUsuariosPendientes();

    @Query("SELECT COUNT(u) FROM Usuario u WHERE u.empresa.id = :empresaId AND u.estado = 1")
    long countActivosByEmpresaId(@Param("empresaId") Long empresaId);

    /**
     * QA3-P03: miembros activos del equipo, igual que la lista de /api/equipo. Cuenta por membresía
     * (miembro_empresa.estado = 1), no solo por usuario.empresa_id: un usuario que ya existía y se agregó al
     * equipo conserva su propia empresa y no se contaba. Un usuario con empresa_id = :empresaId y sin ninguna
     * fila de membresía (cuentas anteriores a la tabla) sigue contando; un miembro dado de baja no.
     */
    @Query("""
        SELECT COUNT(u) FROM Usuario u WHERE u.estado = 1 AND (
          EXISTS (SELECT 1 FROM MiembroEmpresa m WHERE m.usuario = u AND m.empresa.id = :empresaId AND m.estado = 1)
          OR (u.empresa.id = :empresaId AND NOT EXISTS
              (SELECT 1 FROM MiembroEmpresa m2 WHERE m2.usuario = u AND m2.empresa.id = :empresaId)))
        """)
    long countMiembrosActivosByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT u FROM Usuario u WHERE u.empresa.id = :empresaId ORDER BY u.id DESC")
    List<Usuario> findByEmpresaIdOrderByIdDesc(@Param("empresaId") Long empresaId);

    /** F30 — Carga roles con JOIN FETCH para evitar N+1 en SolicitudAprobacionController. */
    @Query("SELECT DISTINCT u FROM Usuario u LEFT JOIN FETCH u.roles WHERE u.empresa.id = :empresaId ORDER BY u.id DESC")
    List<Usuario> findByEmpresaIdConRoles(@Param("empresaId") Long empresaId);

    /**
     * Correo y nombre del emprendedor activo de varios negocios en una sola consulta: [empresaId, correo, nombre].
     * Para avisos en lote (recordatorio de la factura a HotClick); sin N+1.
     */
    @Query("""
        SELECT u.empresa.id, u.correo, u.nombre FROM Usuario u JOIN u.roles r
        WHERE u.empresa.id IN :empresaIds AND r.nombreRol = 'EMPRENDEDOR' AND u.estado = 1
        ORDER BY u.id ASC
        """)
    List<Object[]> contactosEmprendedor(@Param("empresaIds") java.util.Collection<Long> empresaIds);

    @Query("SELECT COUNT(u) FROM Usuario u WHERE u.twoFactorEnabled = true AND u.estado = 1")
    long countWith2FAEnabled();

    /** Clientes con rol USUARIO_FINAL — para CRM global (ADMIN). */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 ORDER BY u.id DESC")
    List<Usuario> findClientes();

    /** F29 — Clientes que han comprado en una empresa específica, o que la empresa registró manualmente (CRM). */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 " +
           "AND (EXISTS (SELECT p FROM Pedido p WHERE p.usuarioFinal = u AND p.empresa.id = :empresaId AND (p.origen IS NULL OR p.origen <> 'ONLINE' OR p.clienteNombre IS NULL OR (u.identificacion LIKE 'GUEST-%' AND u.clerkUserId IS NULL))) " +
           "     OR u.empresaRegistro.id = :empresaId) " +
           "ORDER BY u.id DESC")
    List<Usuario> findClientesByEmpresa(@Param("empresaId") Long empresaId);

    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 AND (" +
           "LOWER(u.nombre) LIKE LOWER(CONCAT('%',:q,'%')) OR " +
           "LOWER(u.correo) LIKE LOWER(CONCAT('%',:q,'%')) OR " +
           "u.telefono LIKE CONCAT('%',:q,'%')) ORDER BY u.nombre ASC")
    List<Usuario> buscarClientes(@Param("q") String q);

    /** P9-01: misma búsqueda global, paginada (solo ADMIN de plataforma). */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 AND (" +
           "LOWER(u.nombre) LIKE LOWER(CONCAT('%',:q,'%')) OR " +
           "LOWER(u.correo) LIKE LOWER(CONCAT('%',:q,'%')) OR " +
           "u.telefono LIKE CONCAT('%',:q,'%')) ORDER BY u.nombre ASC")
    List<Usuario> buscarClientes(@Param("q") String q, org.springframework.data.domain.Pageable pageable);

    /** F29 — Búsqueda de clientes acotada a una empresa (tenant-scoped CRM), incluye registrados manualmente. */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 " +
           "AND (EXISTS (SELECT p FROM Pedido p WHERE p.usuarioFinal = u AND p.empresa.id = :empresaId AND (p.origen IS NULL OR p.origen <> 'ONLINE' OR p.clienteNombre IS NULL OR (u.identificacion LIKE 'GUEST-%' AND u.clerkUserId IS NULL))) " +
           "     OR u.empresaRegistro.id = :empresaId) " +
           "AND (LOWER(u.nombre) LIKE LOWER(CONCAT('%',:q,'%')) " +
           " OR LOWER(u.correo) LIKE LOWER(CONCAT('%',:q,'%')) " +
           " OR (u.telefono LIKE CONCAT('%',:q,'%') AND u.identificacion NOT LIKE 'GUEST-%')) ORDER BY u.nombre ASC")
    List<Usuario> buscarClientesByEmpresa(@Param("q") String q, @Param("empresaId") Long empresaId);

    /** P9-01: el usuario es comprador de la empresa (compró ahí o la empresa lo registró). */
    @Query("SELECT COUNT(u) > 0 FROM Usuario u WHERE u.id = :usuarioId AND (" +
           "EXISTS (SELECT p FROM Pedido p WHERE p.usuarioFinal = u AND p.empresa.id = :empresaId AND (p.origen IS NULL OR p.origen <> 'ONLINE' OR p.clienteNombre IS NULL OR (u.identificacion LIKE 'GUEST-%' AND u.clerkUserId IS NULL))) " +
           "OR u.empresaRegistro.id = :empresaId)")
    boolean esClienteDeEmpresa(@Param("usuarioId") Long usuarioId, @Param("empresaId") Long empresaId);

    /** P9-01: búsqueda del vendedor, acotada a su empresa y paginada. */
    @Query("SELECT DISTINCT u FROM Usuario u JOIN u.roles r " +
           "WHERE r.nombreRol = 'USUARIO_FINAL' AND u.estado = 1 " +
           "AND (EXISTS (SELECT p FROM Pedido p WHERE p.usuarioFinal = u AND p.empresa.id = :empresaId AND (p.origen IS NULL OR p.origen <> 'ONLINE' OR p.clienteNombre IS NULL OR (u.identificacion LIKE 'GUEST-%' AND u.clerkUserId IS NULL))) " +
           "     OR u.empresaRegistro.id = :empresaId) " +
           "AND (LOWER(u.nombre) LIKE LOWER(CONCAT('%',:q,'%')) " +
           " OR LOWER(u.correo) LIKE LOWER(CONCAT('%',:q,'%')) " +
           " OR (u.telefono LIKE CONCAT('%',:q,'%') AND u.identificacion NOT LIKE 'GUEST-%')) ORDER BY u.nombre ASC")
    List<Usuario> buscarClientesByEmpresa(@Param("q") String q, @Param("empresaId") Long empresaId,
                                          org.springframework.data.domain.Pageable pageable);

    /**
     * Gasta un código TOTP ya validado: 1 si quedó registrado, 0 si ese mismo código ya se usó después de {@code limite}.
     * La condición va en el UPDATE para que dos peticiones simultáneas se ordenen por el bloqueo de la fila: la segunda
     * la reevalúa con lo que guardó la primera.
     */
    @Modifying
    @Transactional
    @Query("""
        UPDATE Usuario u SET u.totpLastUsedOtp = :code, u.totpLastUsedAt = :usedAt
        WHERE u.id = :id AND (u.totpLastUsedOtp IS NULL OR u.totpLastUsedOtp <> :code
          OR u.totpLastUsedAt IS NULL OR u.totpLastUsedAt <= :limite)
        """)
    int consumirCodigoTotp(@Param("id") Long id, @Param("code") String code,
                           @Param("usedAt") LocalDateTime usedAt, @Param("limite") LocalDateTime limite);

    /**
     * Gasta un código de recuperación ya reconocido: guarda la lista sin él solo si la fila sigue con la lista que se
     * leyó. 1 si esta petición la cambió; 0 si otra se adelantó (el mismo código ya se gastó). La condición va en el
     * UPDATE para que dos peticiones simultáneas se ordenen por el bloqueo de la fila.
     */
    @Modifying
    @Transactional
    @Query("UPDATE Usuario u SET u.recoveryCodes = :nuevo WHERE u.id = :id AND u.recoveryCodes = :previo")
    int consumirCodigoRecuperacion(@Param("id") Long id, @Param("previo") String previo, @Param("nuevo") String nuevo);

    /**
     * Reclama el secreto pendiente de TOTP: en una sola sentencia lo guarda como vigente, limpia el pendiente, activa
     * el método y {@code twoFactorEnabled}, fija los códigos de recuperación (null: la fila conserva los suyos) y registra el último código usado. Solo
     * aplica si el pendiente de la fila sigue siendo el que se validó: de varias activaciones simultáneas del mismo
     * pendiente, la primera que llega cambia la fila (1) y las demás ven 0.
     */
    @Modifying
    @Transactional
    @Query("""
        UPDATE Usuario u SET u.twoFactorSecret = :pendiente, u.twoFactorPendingSecret = NULL,
          u.twoFactorEnabled = true, u.twoFactorMethods = :metodos, u.recoveryCodes = COALESCE(:codigos, u.recoveryCodes),
          u.totpLastUsedOtp = :code, u.totpLastUsedAt = :usedAt
        WHERE u.id = :id AND u.twoFactorPendingSecret = :pendiente
        """)
    int activarTotpPendiente(@Param("id") Long id, @Param("pendiente") String pendiente,
                             @Param("metodos") String metodos, @Param("codigos") String codigos,
                             @Param("code") String code, @Param("usedAt") LocalDateTime usedAt);
}
