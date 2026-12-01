package com.hotclick.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Bitácora de solo escritura del filtro de imágenes: quién o qué decidió y con qué puntajes. */
@Entity
@Table(name = "hot_click_imagen_moderacion_evento_tb")
public class ImagenModeracionEvento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_evento")
    private Long id;

    @Column(name = "fk_id_imagen", nullable = false)
    private Long imagenId;

    @Column(name = "actor", nullable = false, length = 40)
    private String actor;

    @Column(name = "accion", nullable = false, length = 30)
    private String accion;

    @Column(name = "detalle", length = 300)
    private String detalle;

    @Column(name = "puntajes", columnDefinition = "TEXT")
    private String puntajes;

    @Column(name = "latencia_ms")
    private Integer latenciaMs;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now();

    public ImagenModeracionEvento() {}

    public ImagenModeracionEvento(Long imagenId, String actor, String accion, String detalle,
                                  String puntajes, Integer latenciaMs) {
        this.imagenId = imagenId;
        this.actor = actor;
        this.accion = accion;
        this.detalle = detalle;
        this.puntajes = puntajes;
        this.latenciaMs = latenciaMs;
    }

    public Long getId() { return id; }
    public Long getImagenId() { return imagenId; }
    public String getActor() { return actor; }
    public String getAccion() { return accion; }
    public String getDetalle() { return detalle; }
    public String getPuntajes() { return puntajes; }
    public Integer getLatenciaMs() { return latenciaMs; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
}
