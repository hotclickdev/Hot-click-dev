package com.hotclick.model;

import com.hotclick.utils.Constants;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Una pieza de contenido de una tienda (detrás de cámaras, consejo, idea o historia).
 * El negocio dueño sale siempre del token del vendedor, nunca del cuerpo de la petición.
 */
@Entity
@Table(name = "hot_click_contenido_tb")
public class Contenido {

    public static final String BORRADOR = "BORRADOR";
    public static final String EN_REVISION = "EN_REVISION";
    public static final String PUBLICADO = "PUBLICADO";
    public static final String RECHAZADO = "RECHAZADO";

    public static final String TIPO_DETRAS = "DETRAS";
    public static final String TIPO_CONSEJO = "CONSEJO";
    public static final String TIPO_USO = "USO";
    public static final String TIPO_HISTORIA = "HISTORIA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "empresa_id", nullable = false, updatable = false)
    private Long empresaId;

    @Column(name = "tipo", nullable = false, length = 20)
    private String tipo;

    @Column(name = "titulo", nullable = false, length = 80)
    private String titulo;

    @Column(name = "intro", length = 600)
    private String intro;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "pasos", nullable = false, columnDefinition = "jsonb")
    private List<String> pasos = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "imagenes", nullable = false, columnDefinition = "jsonb")
    private List<String> imagenes = new ArrayList<>();

    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "video_clave", length = 300)
    private String videoClave;

    @Column(name = "video_en_revision", nullable = false)
    private boolean videoEnRevision = false;

    @Column(name = "poster_url", length = 500)
    private String posterUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "producto_ids", nullable = false, columnDefinition = "jsonb")
    private List<Long> productoIds = new ArrayList<>();

    @Column(name = "estado", nullable = false, length = 20)
    private String estado = BORRADOR;

    @Column(name = "motivo", length = 300)
    private String motivo;

    @Column(name = "vistas", nullable = false)
    private long vistas = 0;

    @Column(name = "publicado_en")
    private LocalDateTime publicadoEn;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn = LocalDateTime.now(Constants.ZONA_CR);

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn = LocalDateTime.now(Constants.ZONA_CR);

    @PreUpdate
    void alActualizar() {
        actualizadoEn = LocalDateTime.now(Constants.ZONA_CR);
    }

    public boolean tieneVideoArchivo() {
        return videoClave != null && !videoClave.isBlank();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getEmpresaId() { return empresaId; }
    public void setEmpresaId(Long empresaId) { this.empresaId = empresaId; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getIntro() { return intro; }
    public void setIntro(String intro) { this.intro = intro; }
    public List<String> getPasos() { return pasos; }
    public void setPasos(List<String> pasos) { this.pasos = pasos == null ? new ArrayList<>() : new ArrayList<>(pasos); }
    public List<String> getImagenes() { return imagenes; }
    public void setImagenes(List<String> imagenes) { this.imagenes = imagenes == null ? new ArrayList<>() : new ArrayList<>(imagenes); }
    public String getVideoUrl() { return videoUrl; }
    public void setVideoUrl(String videoUrl) { this.videoUrl = videoUrl; }
    public String getVideoClave() { return videoClave; }
    public void setVideoClave(String videoClave) { this.videoClave = videoClave; }
    public boolean isVideoEnRevision() { return videoEnRevision; }
    public void setVideoEnRevision(boolean videoEnRevision) { this.videoEnRevision = videoEnRevision; }
    public String getPosterUrl() { return posterUrl; }
    public void setPosterUrl(String posterUrl) { this.posterUrl = posterUrl; }
    public List<Long> getProductoIds() { return productoIds; }
    public void setProductoIds(List<Long> productoIds) { this.productoIds = productoIds == null ? new ArrayList<>() : new ArrayList<>(productoIds); }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public long getVistas() { return vistas; }
    public void setVistas(long vistas) { this.vistas = vistas; }
    public LocalDateTime getPublicadoEn() { return publicadoEn; }
    public void setPublicadoEn(LocalDateTime publicadoEn) { this.publicadoEn = publicadoEn; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public void setCreadoEn(LocalDateTime creadoEn) { this.creadoEn = creadoEn; }
    public LocalDateTime getActualizadoEn() { return actualizadoEn; }
    public void setActualizadoEn(LocalDateTime actualizadoEn) { this.actualizadoEn = actualizadoEn; }
}
