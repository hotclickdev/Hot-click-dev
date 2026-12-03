package com.hotclick.model;

import jakarta.persistence.*;

/**
 * V269: cuántas fotos con "fondo blanco" usó un negocio en un mes (cupo por plan).
 * Una fila por empresa y mes. El contador se sube y se baja con UPDATE condicionales del repositorio.
 */
@Entity
@Table(name = "hot_click_fondo_blanco_uso_tb",
    uniqueConstraints = @UniqueConstraint(name = "uq_fondo_blanco_uso_empresa_mes",
        columnNames = {"fk_id_empresa", "anio", "mes"}))
public class FondoBlancoUso {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_uso")
    private Long id;

    @Column(name = "fk_id_empresa", nullable = false)
    private Long empresaId;

    @Column(name = "anio", nullable = false)
    private Integer anio;

    @Column(name = "mes", nullable = false)
    private Integer mes;

    @Column(name = "usados", nullable = false)
    private Integer usados = 0;

    protected FondoBlancoUso() {
    }

    public FondoBlancoUso(Long empresaId, int anio, int mes) {
        this.empresaId = empresaId;
        this.anio = anio;
        this.mes = mes;
        this.usados = 0;
    }

    public Long getId() { return id; }
    public Long getEmpresaId() { return empresaId; }
    public Integer getAnio() { return anio; }
    public Integer getMes() { return mes; }
    public Integer getUsados() { return usados; }
}
