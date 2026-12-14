package com.hotclick.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Parada de una {@link RutaEntrega} (V276): un pedido, su orden y lo que reportó el repartidor. */
@Entity
@Table(name = "hot_click_ruta_entrega_pedido",
    uniqueConstraints = @UniqueConstraint(name = "uq_ruta_entrega_pedido", columnNames = {"ruta_id", "pedido_id"}))
public class RutaEntregaPedido {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String ENTREGADO = "ENTREGADO";
    public static final String NO_ENTREGADO = "NO_ENTREGADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ruta_id", nullable = false)
    private RutaEntrega ruta;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pedido_id", nullable = false)
    private Pedido pedido;

    @Column(name = "orden", nullable = false)
    private Integer orden;

    @Column(name = "resultado", nullable = false, length = 20)
    private String resultado = PENDIENTE;

    @Column(name = "efectivo_reportado")
    private Integer efectivoReportado;

    @Column(name = "motivo", length = 200)
    private String motivo;

    @Column(name = "actualizado_en")
    private LocalDateTime actualizadoEn;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public RutaEntrega getRuta() { return ruta; }
    public void setRuta(RutaEntrega ruta) { this.ruta = ruta; }

    public Pedido getPedido() { return pedido; }
    public void setPedido(Pedido pedido) { this.pedido = pedido; }

    public Integer getOrden() { return orden; }
    public void setOrden(Integer orden) { this.orden = orden; }

    public String getResultado() { return resultado; }
    public void setResultado(String resultado) { this.resultado = resultado; }

    public Integer getEfectivoReportado() { return efectivoReportado; }
    public void setEfectivoReportado(Integer efectivoReportado) { this.efectivoReportado = efectivoReportado; }

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public LocalDateTime getActualizadoEn() { return actualizadoEn; }
    public void setActualizadoEn(LocalDateTime actualizadoEn) { this.actualizadoEn = actualizadoEn; }
}
