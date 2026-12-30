package com.hotclick.repository;

import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Repository
public interface CodigoOtpRepository extends JpaRepository<CodigoOtp, Long> {

    Optional<CodigoOtp> findTopByUsuarioAndTipoOtpNombreAndActiveFlagTrueOrderByIdOtpCodeDesc(
            Usuario usuario, String tipoNombre);

    @Query("SELECT COUNT(o) FROM CodigoOtp o " +
           "WHERE o.usuario = :usuario AND o.tipoOtp.nombre = :tipo AND o.expiresAt > :desde")
    long countRecentOtps(@Param("usuario") Usuario usuario,
                         @Param("tipo") String tipo,
                         @Param("desde") LocalDateTime desde);

    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.activeFlag = false " +
           "WHERE o.usuario = :usuario AND o.tipoOtp.nombre = :tipo AND o.activeFlag = true")
    void invalidarOtpsAnteriores(@Param("usuario") Usuario usuario, @Param("tipo") String tipo);

    /** Apaga TODOS los OTP activos del usuario, de cualquier tipo (REGISTRO, RESET_PASSWORD, 2FA_LOGIN, ...). */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.activeFlag = false WHERE o.usuario = :usuario AND o.activeFlag = true")
    int invalidarTodosDeUsuario(@Param("usuario") Usuario usuario);

    /** Da de baja TODOS los OTP ya verificados y sin canjear del usuario, de cualquier tipo. */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.estado = :estadoCanjeado " +
           "WHERE o.usuario = :usuario AND o.usedAt IS NOT NULL AND o.estado = :estadoVigente")
    int darDeBajaTodosLosVerificados(@Param("usuario") Usuario usuario,
                                     @Param("estadoVigente") Integer estadoVigente,
                                     @Param("estadoCanjeado") Integer estadoCanjeado);

    /**
     * Reserva un intento antes de comparar. El filtro y la suma son una sola sentencia: por muchas peticiones que
     * lleguen a la vez, solo {@code maximo} consiguen fila. 0 = sin cupo o el código ya no está activo.
     */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.attempts = o.attempts + 1 " +
           "WHERE o.idOtpCode = :id AND o.activeFlag = true AND o.attempts < :maximo")
    int reservarIntento(@Param("id") Long id, @Param("maximo") int maximo);

    /** Igual que {@link #reservarIntento}, para el canje: código ya verificado y sin canjear. */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.attempts = o.attempts + 1 " +
           "WHERE o.idOtpCode = :id AND o.estado = :estadoVigente AND o.attempts < :maximo")
    int reservarIntentoCanje(@Param("id") Long id,
                             @Param("estadoVigente") Integer estadoVigente,
                             @Param("maximo") int maximo);

    /** Valor guardado del contador (la entidad en memoria puede estar atrasada). */
    @Query("SELECT o.attempts FROM CodigoOtp o WHERE o.idOtpCode = :id")
    int intentosDe(@Param("id") Long id);

    /** Consumo de un solo uso: 0 si otra petición ya lo consumió o se invalidó. */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.activeFlag = false, o.usedAt = :usadoEn " +
           "WHERE o.idOtpCode = :id AND o.activeFlag = true")
    int consumir(@Param("id") Long id, @Param("usadoEn") LocalDateTime usadoEn);

    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.activeFlag = false WHERE o.idOtpCode = :id")
    void invalidar(@Param("id") Long id);

    /**
     * OTPs ya verificados (paso 2) que todavía no se canjearon para cambiar la contraseña
     * (estado sigue en {@code estadoVigente}), del más nuevo al más viejo.
     */
    @Query("SELECT o FROM CodigoOtp o " +
           "WHERE o.usuario = :usuario AND o.tipoOtp.nombre = :tipo " +
           "AND o.usedAt IS NOT NULL AND o.activeFlag = false " +
           "AND o.estado = :estadoVigente AND o.usedAt > :desde " +
           "ORDER BY o.idOtpCode DESC")
    List<CodigoOtp> findVerificadosSinCanjear(@Param("usuario") Usuario usuario,
                                              @Param("tipo") String tipo,
                                              @Param("estadoVigente") Integer estadoVigente,
                                              @Param("desde") LocalDateTime desde);

    /** Canje atómico de un solo uso: devuelve 0 si otra petición ya lo canjeó. */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.estado = :estadoCanjeado " +
           "WHERE o.idOtpCode = :id AND o.estado = :estadoVigente")
    int canjear(@Param("id") Long id,
                @Param("estadoVigente") Integer estadoVigente,
                @Param("estadoCanjeado") Integer estadoCanjeado);

    /** Da de baja cualquier otro OTP verificado y sin canjear del usuario (no se pueden reutilizar). */
    @Modifying
    @Transactional
    @Query("UPDATE CodigoOtp o SET o.estado = :estadoCanjeado " +
           "WHERE o.usuario = :usuario AND o.tipoOtp.nombre = :tipo " +
           "AND o.usedAt IS NOT NULL AND o.estado = :estadoVigente")
    int darDeBajaVerificados(@Param("usuario") Usuario usuario,
                             @Param("tipo") String tipo,
                             @Param("estadoVigente") Integer estadoVigente,
                             @Param("estadoCanjeado") Integer estadoCanjeado);
}
