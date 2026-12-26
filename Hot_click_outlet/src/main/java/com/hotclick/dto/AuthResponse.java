package com.hotclick.dto;

import java.util.List;

public class AuthResponse {

    private String       accessToken;
    private String       refreshToken;
    private String       tipo = "Bearer";
    private Long         id;
    private String       correo;
    private String       rol;
    private String       nombre;
    private Long         empresaId;
    private String       empresaSlug;
    private String       empresaNombre;
    private List<String> permisos;
    private Boolean      correoVerificado;
    /** Rol de equipo en el negocio activo (PROPIETARIO, ADMIN, EDITOR, LECTOR, CAJERO). No es el rol Spring ({@code rol}). */
    private String       rolEquipo;
    /** Permisos reales del miembro en el negocio activo (CAJERO: solo POS). Aditivo; {@code permisos} no cambia. */
    private List<String> permisosEquipo;
    /**
     * Partes del panel que el miembro puede usar (modelo Dueño + Empleado), calculadas en el servidor con
     * {@link com.hotclick.security.CapacidadesEquipo}. Informativo para el menú; null sin membresía activa.
     */
    private List<String> capacidades;
    /**
     * Solo en la sesión de comprador que da el login social a una cuenta elevada: ADMIN (plataforma) o NEGOCIO.
     * Informativo para que Mi cuenta ofrezca entrar a administrar con contraseña; no da ningún permiso.
     */
    private String       cuentaElevada;
    /**
     * true solo cuando una cuenta ADMIN sin segundo factor fuerte entró con contraseña y la política la dejó como
     * comprador: el front la lleva a Mi cuenta a activar la app. Informativo; no da ningún permiso.
     */
    private Boolean      requiere2faAdmin;

    public AuthResponse() {}

    public AuthResponse(String accessToken, String refreshToken,
                        Long id, String correo, String rol, String nombre) {
        this.accessToken  = accessToken;
        this.refreshToken = refreshToken;
        this.id           = id;
        this.correo       = correo;
        this.rol          = rol;
        this.nombre       = nombre;
    }

    public String getAccessToken()               { return accessToken; }
    public void setAccessToken(String t)         { this.accessToken = t; }
    public String getRefreshToken()              { return refreshToken; }
    public void setRefreshToken(String t)        { this.refreshToken = t; }
    public String getTipo()                      { return tipo; }
    public void setTipo(String tipo)             { this.tipo = tipo; }
    public Long getId()                          { return id; }
    public void setId(Long id)                   { this.id = id; }
    public String getCorreo()                    { return correo; }
    public void setCorreo(String correo)         { this.correo = correo; }
    public String getRol()                       { return rol; }
    public void setRol(String rol)               { this.rol = rol; }
    public String getNombre()                         { return nombre; }
    public void setNombre(String nombre)              { this.nombre = nombre; }
    public Long getEmpresaId()                        { return empresaId; }
    public void setEmpresaId(Long empresaId)          { this.empresaId = empresaId; }
    public String getEmpresaSlug()                    { return empresaSlug; }
    public void setEmpresaSlug(String empresaSlug)    { this.empresaSlug = empresaSlug; }
    public String getEmpresaNombre()                  { return empresaNombre; }
    public void setEmpresaNombre(String empresaNombre){ this.empresaNombre = empresaNombre; }
    public List<String> getPermisos()                 { return permisos; }
    public void setPermisos(List<String> permisos)    { this.permisos = permisos; }
    public Boolean getCorreoVerificado()                        { return correoVerificado; }
    public void setCorreoVerificado(Boolean correoVerificado)   { this.correoVerificado = correoVerificado; }
    public String getRolEquipo()                      { return rolEquipo; }
    public void setRolEquipo(String rolEquipo)        { this.rolEquipo = rolEquipo; }
    public List<String> getPermisosEquipo()           { return permisosEquipo; }
    public void setPermisosEquipo(List<String> p)     { this.permisosEquipo = p; }
    public List<String> getCapacidades()              { return capacidades; }
    public void setCapacidades(List<String> c)        { this.capacidades = c; }
    public String getCuentaElevada()                  { return cuentaElevada; }
    public void setCuentaElevada(String c)            { this.cuentaElevada = c; }
    public Boolean getRequiere2faAdmin()              { return requiere2faAdmin; }
    public void setRequiere2faAdmin(Boolean r)        { this.requiere2faAdmin = r; }
}
