package com.hotclick.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Producto que el filtro de imágenes ocultó porque rechazó una de sus fotos (modo activo).
 * Mientras {@code restauradoEn} sea null el ocultamiento sigue vigente. Guarda el motivo para poder revertirlo.
 */
@Entity
@Table(name = "hot_click_producto_oculto_foto_tb")
public class ProductoOcultoFoto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_oculto")
    private Long id;

    @Column(name = "fk_id_producto", nullable = false)
    private Long productoId;

    @Column(name = "fk_id_imagen", nullable = false)
    private Long imagenId;

    @Column(name = "motivo", length = 200)
    private String motivo;

    @Column(name = "oculto_en", nullable = false)
    private LocalDateTime ocultoEn = LocalDateTime.now();

    @Column(name = "restaurado_en")
    private LocalDateTime restauradoEn;

    @Column(name = "restaurado_por", length = 40)
    private String restauradoPor;

    public ProductoOcultoFoto() {}

    public ProductoOcultoFoto(Long productoId, Long imagenId, String motivo) {
        this.productoId = productoId;
        this.imagenId = imagenId;
        this.motivo = motivo;
    }

    /** Cierra el ocultamiento (la foto se aprobó o el vendedor la cambió). */
    public void cerrar(String actor) {
        this.restauradoEn = LocalDateTime.now();
        this.restauradoPor = actor;
    }

    public Long getId() { return id; }
    public Long getProductoId() { return productoId; }
    public Long getImagenId() { return imagenId; }
    public String getMotivo() { return motivo; }
    public LocalDateTime getOcultoEn() { return ocultoEn; }
    public LocalDateTime getRestauradoEn() { return restauradoEn; }
    public String getRestauradoPor() { return restauradoPor; }
}
