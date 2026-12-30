package com.hotclick.repository;

import com.hotclick.model.SecurityAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * Resumen de eventos de seguridad agrupado por correo: una sola consulta para toda la página
 * de usuarios del Security Center (ver SecurityUsuariosHandler) en vez de tres por usuario.
 * COUNT(DISTINCT ip) ignora las IPs nulas por definición de SQL; el correo sin eventos no
 * aparece en el resultado y quien consulta queda en cero.
 */
@Repository
public interface SecurityUsuarioResumenRepository extends JpaRepository<SecurityAuditLog, Long> {

    @Query("SELECT s.email, " +
           "SUM(CASE WHEN s.eventType = 'LOGIN_SUCCESS' THEN 1 ELSE 0 END), " +
           "SUM(CASE WHEN s.eventType = 'LOGIN_FAILED' THEN 1 ELSE 0 END), " +
           "COUNT(DISTINCT s.ipAddress) " +
           "FROM SecurityAuditLog s WHERE s.email IN :correos GROUP BY s.email")
    List<Object[]> resumenPorCorreos(@Param("correos") Collection<String> correos);
}
