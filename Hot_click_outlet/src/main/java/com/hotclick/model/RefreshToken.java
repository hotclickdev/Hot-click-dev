package com.hotclick.model;
import com.hotclick.utils.Constants;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "hot_click_refresh_token_tb")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    /** SHA-256 hex del token opaco. Nunca guardar el valor en claro. */
    @Column(nullable = false, unique = true, length = 255)
    private String token;

    /** Valor en claro recién emitido; no se persiste (solo para Set-Cookie / AuthResponse). */
    @Transient
    private String rawToken;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_usuario", nullable = false)
    private Usuario usuario;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    /** P1-03: negocio activo elegido por el usuario (null = el principal de la cuenta). */
    @Column(name = "fk_id_empresa_activa")
    private Long empresaActivaId;

    /**
     * H-41: por qué se revocó (ROTADO, LOGOUT, LIMITE_DISPOSITIVOS, TODAS). Null en filas viejas. Solo un token
     * ROTADO (o viejo sin motivo) presentado otra vez cuenta como reuso; uno cerrado por el límite de dispositivos
     * no dispara la alarma, se informa al usuario.
     */
    @Column(name = "motivo_revocacion", length = 30)
    private String motivoRevocacion;

    /** Nombre corto del equipo ("Chrome · Android"). Null en sesiones anteriores a V311. */
    @Column(name = "dispositivo", length = 60)
    private String dispositivo;

    public String getDispositivo()               { return dispositivo; }
    public void setDispositivo(String v)         { this.dispositivo = v; }

    public String getMotivoRevocacion()          { return motivoRevocacion; }
    public void setMotivoRevocacion(String v)    { this.motivoRevocacion = v; }

    public Long getEmpresaActivaId()             { return empresaActivaId; }
    public void setEmpresaActivaId(Long v)       { this.empresaActivaId = v; }

    public boolean isExpired()  { return LocalDateTime.now(Constants.ZONA_CR).isAfter(expiresAt); }
    public boolean isRevoked()  { return revokedAt != null; }
    public boolean isValid()    { return !isExpired() && !isRevoked(); }

    public Long getId()                          { return id; }
    public void setId(Long id)                   { this.id = id; }
    public String getToken()                     { return token; }
    public void setToken(String token)           { this.token = token; }
    public String getRawToken()                  { return rawToken; }
    public void setRawToken(String rawToken)     { this.rawToken = rawToken; }
    public Usuario getUsuario()                  { return usuario; }
    public void setUsuario(Usuario usuario)      { this.usuario = usuario; }
    public LocalDateTime getExpiresAt()          { return expiresAt; }
    public void setExpiresAt(LocalDateTime e)    { this.expiresAt = e; }
    public LocalDateTime getRevokedAt()          { return revokedAt; }
    public void setRevokedAt(LocalDateTime r)    { this.revokedAt = r; }
}
