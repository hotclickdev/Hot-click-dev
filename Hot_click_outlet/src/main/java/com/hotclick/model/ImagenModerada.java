package com.hotclick.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Una imagen que pasó (o espera pasar) por el filtro de contenido. Ver {@code ImageModerationService}.
 * No guarda los bytes: solo dónde está (clave pública o de cuarentena) y el veredicto.
 */
@Entity
@Table(name = "hot_click_imagen_tb")
public class ImagenModerada {

    public static final String PENDIENTE_ANALISIS = "PENDIENTE_ANALISIS";
    public static final String APROBADA = "APROBADA";
    public static final String PENDIENTE_REVISION = "PENDIENTE_REVISION";
    public static final String RECHAZADA = "RECHAZADA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_imagen")
    private Long id;

    @Column(name = "uuid", nullable = false, unique = true, length = 36)
    private String uuid;

    @Column(name = "fk_id_empresa")
    private Long empresaId;

    @Column(name = "fk_id_usuario")
    private Long usuarioId;

    @Column(name = "origen", nullable = false, length = 30)
    private String origen;

    @Column(name = "carpeta", length = 120)
    private String carpeta;

    @Column(name = "extension", length = 10)
    private String extension;

    @Column(name = "clave_cuarentena", length = 300)
    private String claveCuarentena;

    @Column(name = "clave_publica", length = 300)
    private String clavePublica;

    @Column(name = "url_publica", length = 500)
    private String urlPublica;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "estado", nullable = false, length = 20)
    private String estado = PENDIENTE_ANALISIS;

    @Column(name = "modo", nullable = false, length = 10)
    private String modo;

    @Column(name = "motivo", length = 200)
    private String motivo;

    @Column(name = "puntajes", columnDefinition = "TEXT")
    private String puntajes;

    @Column(name = "version_politica", length = 20)
    private String versionPolitica;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now();

    @Column(name = "analizado_en")
    private LocalDateTime analizadoEn;

    @Column(name = "revisado_por")
    private Long revisadoPor;

    @Column(name = "revisado_en")
    private LocalDateTime revisadoEn;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }
    public Long getEmpresaId() { return empresaId; }
    public void setEmpresaId(Long empresaId) { this.empresaId = empresaId; }
    public Long getUsuarioId() { return usuarioId; }
    public void setUsuarioId(Long usuarioId) { this.usuarioId = usuarioId; }
    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }
    public String getCarpeta() { return carpeta; }
    public void setCarpeta(String carpeta) { this.carpeta = carpeta; }
    public String getExtension() { return extension; }
    public void setExtension(String extension) { this.extension = extension; }
    public String getClaveCuarentena() { return claveCuarentena; }
    public void setClaveCuarentena(String claveCuarentena) { this.claveCuarentena = claveCuarentena; }
    public String getClavePublica() { return clavePublica; }
    public void setClavePublica(String clavePublica) { this.clavePublica = clavePublica; }
    public String getUrlPublica() { return urlPublica; }
    public void setUrlPublica(String urlPublica) { this.urlPublica = urlPublica; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getModo() { return modo; }
    public void setModo(String modo) { this.modo = modo; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public String getPuntajes() { return puntajes; }
    public void setPuntajes(String puntajes) { this.puntajes = puntajes; }
    public String getVersionPolitica() { return versionPolitica; }
    public void setVersionPolitica(String versionPolitica) { this.versionPolitica = versionPolitica; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public void setCreadoEn(LocalDateTime creadoEn) { this.creadoEn = creadoEn; }
    public LocalDateTime getAnalizadoEn() { return analizadoEn; }
    public void setAnalizadoEn(LocalDateTime analizadoEn) { this.analizadoEn = analizadoEn; }
    public Long getRevisadoPor() { return revisadoPor; }
    public void setRevisadoPor(Long revisadoPor) { this.revisadoPor = revisadoPor; }
    public LocalDateTime getRevisadoEn() { return revisadoEn; }
    public void setRevisadoEn(LocalDateTime revisadoEn) { this.revisadoEn = revisadoEn; }
}
