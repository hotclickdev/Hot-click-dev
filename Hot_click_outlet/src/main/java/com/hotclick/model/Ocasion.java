package com.hotclick.model;

import jakarta.persistence.*;

/** Ocasión de compra (regalar, celebrar, antojo...). Catálogo chico administrado por la plataforma. */
@Entity
@Table(name = "hot_click_ocasion_tb")
public class Ocasion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_ocasion")
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 60)
    private String slug;

    @Column(name = "nombre_es", nullable = false, length = 80)
    private String nombreEs;

    @Column(name = "nombre_en", nullable = false, length = 80)
    private String nombreEn;

    @Column(name = "nombre_pt", nullable = false, length = 80)
    private String nombrePt;

    @Column(name = "icono", length = 40)
    private String icono;

    @Column(name = "orden", nullable = false)
    private Integer orden = 0;

    @Column(name = "activo", nullable = false)
    private Boolean activo = true;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getNombreEs() { return nombreEs; }
    public void setNombreEs(String v) { this.nombreEs = v; }
    public String getNombreEn() { return nombreEn; }
    public void setNombreEn(String v) { this.nombreEn = v; }
    public String getNombrePt() { return nombrePt; }
    public void setNombrePt(String v) { this.nombrePt = v; }
    public String getIcono() { return icono; }
    public void setIcono(String icono) { this.icono = icono; }
    public Integer getOrden() { return orden; }
    public void setOrden(Integer orden) { this.orden = orden; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
}
