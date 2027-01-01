package com.hotclick.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code @DynamicUpdate}: una cuenta cargada en la transacción actual solo reescribe las columnas que cambió. Para
 * las copias separadas (leídas antes y guardadas enteras después) ver {@link #noRetrocederAccesoUsado()}.
 */
@Entity
@DynamicUpdate
@Table(name = "hot_click_usuario_tb")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Usuario extends BaseEntity {

    /** Cantidad de códigos de recuperación que se generan juntos (ver {@code TwoFactorService}). */
    private static final int CODIGOS_POR_TANDA = 8;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_usuario")
    private Long id;

    @Column(name = "identificacion", nullable = false, unique = true, length = 20)
    private String identificacion;

    @Column(name = "nombre", nullable = false, length = 50)
    private String nombre;

    @Column(name = "apellido_paterno", nullable = false, length = 50)
    private String apellidoPaterno;

    @Column(name = "apellido_materno", length = 50)
    private String apellidoMaterno;

    @Column(name = "correo", nullable = false, unique = true, length = 100)
    private String correo;

    @Column(name = "telefono", nullable = false, length = 20)
    private String telefono;

    /** Por qué está ELIMINADA (SALIDA_EQUIPO, ADMIN, BORRADO_DATOS). NULL = desconocido: fail-closed, no se reactiva. */
    @Column(name = "motivo_eliminacion", length = 40)
    private String motivoEliminacion;

    @Column(name = "telefono_alterno", length = 20)
    private String telefonoAlterno;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "contrasena_hash", nullable = false, length = 255)
    private String contrasenaHash;

    @Column(name = "foto_perfil_url", length = 500)
    private String fotoPerfilUrl;

    /** Clerk user ID for social OAuth login (Google, Apple, Microsoft, etc.) */
    @Column(name = "clerk_user_id", length = 50)
    private String clerkUserId;

    @Column(name = "fecha_registro")
    private LocalDateTime fechaRegistro;

    @Column(name = "fecha_ultimo_acceso")
    private LocalDateTime fechaUltimoAcceso;

    @Column(name = "intentos_fallidos")
    private Integer intentosFallidos = 0;

    @Column(name = "bloqueado_hasta")
    private LocalDateTime bloqueadoHasta;

    // Access tokens JWT emitidos antes de este instante se tratan como revocados
    // aunque no hayan expirado — ver JwtRequestFilter. Se actualiza al cambiar
    // contraseña o resetearla.
    @Column(name = "sesiones_invalidadas_en")
    private LocalDateTime sesionesInvalidadasEn;

    @Column(name = "correo_verificado")
    private Boolean correoVerificado = true;

    @Column(name = "two_factor_enabled")
    private Boolean twoFactorEnabled = false;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "two_factor_secret", length = 200)
    private String twoFactorSecret;

    /** Secreto TOTP nuevo (cifrado) a la espera de /2fa/activate; no reemplaza al vigente hasta validar un código. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "two_factor_pending_secret", length = 200)
    private String twoFactorPendingSecret;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "recovery_codes", columnDefinition = "TEXT")
    private String recoveryCodes;

    /** Comma-separated active 2FA methods: "TOTP", "EMAIL_OTP", or "TOTP,EMAIL_OTP". */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "two_factor_methods", length = 50)
    private String twoFactorMethods;

    /** Last TOTP code used — stored to detect replay within the tolerance window. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "totp_last_used_otp", length = 10)
    private String totpLastUsedOtp;

    /** Timestamp of the last TOTP code use — paired with totpLastUsedOtp. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "totp_last_used_at")
    private java.time.LocalDateTime totpLastUsedAt;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_empresa")
    private Empresa empresa;

    /** Empresa que registró manualmente este contacto como cliente (CRM). Null si el usuario se registró solo. */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_empresa_registro")
    private Empresa empresaRegistro;

    // ── CRM / Fidelidad ───────────────────────────────────────────────────────
    @Column(name = "puntos_fidelidad", nullable = false)
    private Integer puntosFidelidad = 0;

    @Column(name = "limite_credito", nullable = false)
    private Integer limiteCredito = 0;

    @Column(name = "saldo_credito", nullable = false)
    private Integer saldoCredito = 0;

    @Column(name = "segmento", length = 30)
    private String segmento;

    @Column(name = "notas_internas", columnDefinition = "TEXT")
    private String notasInternas;

    @Column(name = "total_compras_hist", nullable = false)
    private Integer totalComprasHist = 0;

    @Column(name = "num_pedidos_hist", nullable = false)
    private Integer numPedidosHist = 0;

    /** Solo llega en el JSON de registro. No se persiste ni se pide fecha de nacimiento. */
    @Transient
    private Boolean declaraMayoriaEdad;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "hot_click_usuario_rol_tb",
        joinColumns = @JoinColumn(name = "fk_id_usuario"),
        inverseJoinColumns = @JoinColumn(name = "fk_id_rol")
    )
    private List<Rol> roles = new ArrayList<>();

    // ── Estado de acceso tal como está en la fila (no se persiste ni se serializa) ──
    @Transient private String secretoEnFila;
    @Transient private String codigoUsadoEnFila;
    @Transient private LocalDateTime usadoEnFila;
    @Transient private String recuperacionEnFila;

    @PostLoad
    @PostPersist
    @PostUpdate
    void recordarAccesoEnFila() {
        secretoEnFila = twoFactorSecret;
        codigoUsadoEnFila = totpLastUsedOtp;
        usadoEnFila = totpLastUsedAt;
        recuperacionEnFila = recoveryCodes;
    }

    /**
     * Guardar una copia separada reescribe todas las columnas. Al hacer merge, Hibernate carga la fila (y ahí corre
     * {@link #recordarAccesoEnFila()}), copia la copia vieja encima y antes del UPDATE llega acá: el registro del
     * último código usado no retrocede y la lista de recuperación no recupera códigos ya gastados. Borrarlos a
     * propósito (quitar la app: el secreto queda en null) y generar una tanda nueva siguen funcionando.
     */
    @PreUpdate
    void noRetrocederAccesoUsado() {
        if (usoRetrocede()) {
            totpLastUsedOtp = codigoUsadoEnFila;
            totpLastUsedAt = usadoEnFila;
        }
        if (vuelvenCodigosGastados()) recoveryCodes = recuperacionEnFila;
    }

    private boolean usoRetrocede() {
        if (usadoEnFila == null) return false;
        if (totpLastUsedAt != null) return totpLastUsedAt.isBefore(usadoEnFila);
        return twoFactorSecret != null && Objects.equals(twoFactorSecret, secretoEnFila);
    }

    /** Una tanda nueva no comparte códigos con la anterior: si trae todos los que quedaban y más, es una copia vieja. */
    private boolean vuelvenCodigosGastados() {
        if (recuperacionEnFila == null || recoveryCodes == null) return false;
        Set<String> quedaban = codigosDe(recuperacionEnFila);
        Set<String> llegan = codigosDe(recoveryCodes);
        if (quedaban.isEmpty()) return !llegan.isEmpty() && llegan.size() < CODIGOS_POR_TANDA;
        return llegan.size() > quedaban.size() && llegan.containsAll(quedaban);
    }

    private static Set<String> codigosDe(String json) {
        return Arrays.stream(json.replace("[", "").replace("]", "").replace("\"", "").split(","))
            .map(String::trim)
            .filter(c -> !c.isEmpty())
            .collect(Collectors.toSet());
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getIdentificacion() { return identificacion; }
    public void setIdentificacion(String identificacion) { this.identificacion = identificacion; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellidoPaterno() { return apellidoPaterno; }
    public void setApellidoPaterno(String apellidoPaterno) { this.apellidoPaterno = apellidoPaterno; }

    public String getApellidoMaterno() { return apellidoMaterno; }
    public void setApellidoMaterno(String apellidoMaterno) { this.apellidoMaterno = apellidoMaterno; }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getTelefonoAlterno() { return telefonoAlterno; }
    public void setTelefonoAlterno(String telefonoAlterno) { this.telefonoAlterno = telefonoAlterno; }

    public String getContrasenaHash() { return contrasenaHash; }
    public void setContrasenaHash(String contrasenaHash) { this.contrasenaHash = contrasenaHash; }

    public String getFotoPerfilUrl() { return fotoPerfilUrl; }
    public void setFotoPerfilUrl(String fotoPerfilUrl) { this.fotoPerfilUrl = fotoPerfilUrl; }

    /** Cuenta creada por una compra sin sesión y sin login social: una por correo, compartida entre negocios. */
    public boolean esInvitadoSinLoginSocial() {
        return clerkUserId == null && identificacion != null && identificacion.startsWith("GUEST-");
    }
    public String getClerkUserId() { return clerkUserId; }
    public void setClerkUserId(String clerkUserId) { this.clerkUserId = clerkUserId; }

    public LocalDateTime getFechaRegistro() { return fechaRegistro; }
    public void setFechaRegistro(LocalDateTime fechaRegistro) { this.fechaRegistro = fechaRegistro; }

    public LocalDateTime getFechaUltimoAcceso() { return fechaUltimoAcceso; }
    public void setFechaUltimoAcceso(LocalDateTime fechaUltimoAcceso) { this.fechaUltimoAcceso = fechaUltimoAcceso; }

    public Integer getIntentosFallidos() { return intentosFallidos; }
    public void setIntentosFallidos(Integer intentosFallidos) { this.intentosFallidos = intentosFallidos; }

    public LocalDateTime getBloqueadoHasta() { return bloqueadoHasta; }
    public void setBloqueadoHasta(LocalDateTime bloqueadoHasta) { this.bloqueadoHasta = bloqueadoHasta; }

    public LocalDateTime getSesionesInvalidadasEn() { return sesionesInvalidadasEn; }
    public void setSesionesInvalidadasEn(LocalDateTime sesionesInvalidadasEn) { this.sesionesInvalidadasEn = sesionesInvalidadasEn; }

    public Empresa getEmpresa() { return empresa; }
    public void setEmpresa(Empresa empresa) { this.empresa = empresa; }

    public Long getEmpresaId() { return empresa != null ? empresa.getId() : null; }

    public Empresa getEmpresaRegistro() { return empresaRegistro; }
    public void setEmpresaRegistro(Empresa empresaRegistro) { this.empresaRegistro = empresaRegistro; }

    public Integer getPuntosFidelidad() { return puntosFidelidad; }
    public void setPuntosFidelidad(Integer p) { this.puntosFidelidad = p; }

    public Integer getLimiteCredito() { return limiteCredito; }
    public void setLimiteCredito(Integer l) { this.limiteCredito = l; }

    public Integer getSaldoCredito() { return saldoCredito; }
    public void setSaldoCredito(Integer s) { this.saldoCredito = s; }

    public String getSegmento() { return segmento; }
    public void setSegmento(String segmento) { this.segmento = segmento; }

    public String getNotasInternas() { return notasInternas; }
    public void setNotasInternas(String n) { this.notasInternas = n; }

    public Integer getTotalComprasHist() { return totalComprasHist; }
    public void setTotalComprasHist(Integer t) { this.totalComprasHist = t; }

    public Integer getNumPedidosHist() { return numPedidosHist; }
    public void setNumPedidosHist(Integer n) { this.numPedidosHist = n; }

    /**
     * Fuera del JSON (lectura y escritura: el ignore en un accesor quita la propiedad entera). Con
     * open-in-view=false, cualquier {@code Usuario} que llegara a Jackson sin {@code roles} cargado daba 500
     * (patrón LAZY del QA 2026-12-11). Ninguna pantalla lee {@code roles} de un Usuario serializado (el rol
     * del front sale del AuthResponse), y así un cuerpo JSON tampoco puede traer roles (el alta ya los
     * limpiaba en {@code UsuarioService.registrarPendiente}).
     */
    @JsonIgnore
    public List<Rol> getRoles() { return roles; }
    public void setRoles(List<Rol> roles) { this.roles = roles; }

    public Boolean getCorreoVerificado() { return correoVerificado; }
    public void setCorreoVerificado(Boolean correoVerificado) { this.correoVerificado = correoVerificado; }

    public String getMotivoEliminacion() { return motivoEliminacion; }
    public void setMotivoEliminacion(String motivoEliminacion) { this.motivoEliminacion = motivoEliminacion; }

    public Boolean getTwoFactorEnabled() { return twoFactorEnabled; }
    public void setTwoFactorEnabled(Boolean twoFactorEnabled) { this.twoFactorEnabled = twoFactorEnabled; }

    public String getTwoFactorSecret() { return twoFactorSecret; }
    public void setTwoFactorSecret(String twoFactorSecret) { this.twoFactorSecret = twoFactorSecret; }

    public String getTwoFactorPendingSecret() { return twoFactorPendingSecret; }
    public void setTwoFactorPendingSecret(String twoFactorPendingSecret) { this.twoFactorPendingSecret = twoFactorPendingSecret; }

    public String getRecoveryCodes() { return recoveryCodes; }
    public void setRecoveryCodes(String recoveryCodes) { this.recoveryCodes = recoveryCodes; }

    public String getTwoFactorMethods() { return twoFactorMethods; }
    public void setTwoFactorMethods(String twoFactorMethods) { this.twoFactorMethods = twoFactorMethods; }

    public String getTotpLastUsedOtp() { return totpLastUsedOtp; }
    public void setTotpLastUsedOtp(String totpLastUsedOtp) { this.totpLastUsedOtp = totpLastUsedOtp; }

    public java.time.LocalDateTime getTotpLastUsedAt() { return totpLastUsedAt; }
    public void setTotpLastUsedAt(java.time.LocalDateTime totpLastUsedAt) { this.totpLastUsedAt = totpLastUsedAt; }

    // ── 2FA method helpers ────────────────────────────────────────────────────

    public boolean hasTotpEnabled() {
        return Boolean.TRUE.equals(twoFactorEnabled)
            && twoFactorMethods != null
            && twoFactorMethods.contains(com.hotclick.utils.Constants.METODO_2FA_TOTP);
    }

    public boolean hasEmailOtpEnabled() {
        return Boolean.TRUE.equals(twoFactorEnabled)
            && twoFactorMethods != null
            && twoFactorMethods.contains(com.hotclick.utils.Constants.METODO_2FA_EMAIL_OTP);
    }

    public java.util.List<String> getActiveMethods() {
        if (!Boolean.TRUE.equals(twoFactorEnabled) || twoFactorMethods == null) return java.util.List.of();
        return java.util.Arrays.stream(twoFactorMethods.split(","))
            .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** Adds a method to the set if not already present, sets twoFactorEnabled=true. */
    public void addMethod(String method) {
        if (twoFactorMethods == null || twoFactorMethods.isBlank()) {
            twoFactorMethods = method;
        } else if (!twoFactorMethods.contains(method)) {
            twoFactorMethods = twoFactorMethods + "," + method;
        }
        twoFactorEnabled = true;
    }

    /** Removes a method. If no methods remain, sets twoFactorEnabled=false. */
    public void removeMethod(String method) {
        if (twoFactorMethods == null) return;
        String updated = java.util.Arrays.stream(twoFactorMethods.split(","))
            .map(String::trim)
            .filter(m -> !m.equals(method))
            .collect(java.util.stream.Collectors.joining(","));
        twoFactorMethods = updated.isBlank() ? null : updated;
        if (twoFactorMethods == null) twoFactorEnabled = false;
    }

    public Boolean getDeclaraMayoriaEdad() { return declaraMayoriaEdad; }
    public void setDeclaraMayoriaEdad(Boolean declaraMayoriaEdad) { this.declaraMayoriaEdad = declaraMayoriaEdad; }
}
