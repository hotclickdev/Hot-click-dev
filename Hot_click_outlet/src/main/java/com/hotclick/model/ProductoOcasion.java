package com.hotclick.model;

import jakarta.persistence.*;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/** Relación producto-ocasión. {@code origen}: MANUAL (la fijó el administrador) o IA (la propuso la IA). */
@Entity
@Table(name = "hot_click_producto_ocasion_tb")
@IdClass(ProductoOcasion.Pk.class)
public class ProductoOcasion {

    public static final String ORIGEN_MANUAL = "MANUAL";
    public static final String ORIGEN_IA = "IA";

    @Id
    @Column(name = "fk_id_producto")
    private Long productoId;

    @Id
    @Column(name = "fk_id_ocasion")
    private Long ocasionId;

    @Column(name = "origen", nullable = false, length = 10)
    private String origen = ORIGEN_MANUAL;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now();

    public ProductoOcasion() {}

    public ProductoOcasion(Long productoId, Long ocasionId, String origen) {
        this.productoId = productoId;
        this.ocasionId = ocasionId;
        this.origen = origen;
    }

    public Long getProductoId() { return productoId; }
    public Long getOcasionId() { return ocasionId; }
    public String getOrigen() { return origen; }

    public static class Pk implements Serializable {
        private Long productoId;
        private Long ocasionId;

        public Pk() {}
        public Pk(Long productoId, Long ocasionId) { this.productoId = productoId; this.ocasionId = ocasionId; }

        @Override public boolean equals(Object o) {
            return o instanceof Pk p && Objects.equals(productoId, p.productoId) && Objects.equals(ocasionId, p.ocasionId);
        }
        @Override public int hashCode() { return Objects.hash(productoId, ocasionId); }
    }
}
