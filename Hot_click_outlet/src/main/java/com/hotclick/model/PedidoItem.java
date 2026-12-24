package com.hotclick.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

@Entity
@Table(name = "hot_click_pedido_item_tb")
public class PedidoItem extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "pedido_item_seq")
    @SequenceGenerator(name = "pedido_item_seq", sequenceName = "hot_click_pedido_item_seq", allocationSize = 50)
    @Column(name = "id_pedido_item")
    private Long id;

    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;

    @Column(name = "precio_unitario_momento", nullable = false)
    private Integer precioUnitarioMomento;

    @Column(name = "costo_unitario_momento", nullable = false)
    private Integer costoUnitarioMomento;

    @Column(name = "descuento_aplicado")
    private Integer descuentoAplicado = 0;

    @Column(name = "subtotal_item", nullable = false)
    private Integer subtotalItem;

    @Column(name = "utilidad_item", nullable = false)
    private Integer utilidadItem;

    @Column(name = "sin_inventario", nullable = false)
    private boolean sinInventario = false;

    /** Regla de devolución vigente al comprar (V306). La fija el servidor; null en pedidos anteriores. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Enumerated(EnumType.STRING)
    @Column(name = "regla_devolucion", length = 20, columnDefinition = "VARCHAR(20)")
    private PoliticaDevolucion.Regla reglaDevolucion;

    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "fk_id_pedido", nullable = false)
    private Pedido pedido;

    @ManyToOne
    @JoinColumn(name = "fk_id_producto", nullable = false)
    private Producto producto;

    /** Siempre desde el producto del catálogo, sin mirar lo que traiga la línea. */
    @PrePersist
    void fijarReglaDevolucion() { reglaDevolucion = PoliticaDevolucion.reglaDelProducto(producto); }

    public PoliticaDevolucion.Regla getReglaDevolucion() { return reglaDevolucion; }
    public void setReglaDevolucion(PoliticaDevolucion.Regla v) { this.reglaDevolucion = v; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

    public Integer getPrecioUnitarioMomento() { return precioUnitarioMomento; }
    public void setPrecioUnitarioMomento(Integer precioUnitarioMomento) { this.precioUnitarioMomento = precioUnitarioMomento; }

    public Integer getCostoUnitarioMomento() { return costoUnitarioMomento; }
    public void setCostoUnitarioMomento(Integer costoUnitarioMomento) { this.costoUnitarioMomento = costoUnitarioMomento; }

    public Integer getDescuentoAplicado() { return descuentoAplicado; }
    public void setDescuentoAplicado(Integer descuentoAplicado) { this.descuentoAplicado = descuentoAplicado; }

    public Integer getSubtotalItem() { return subtotalItem; }
    public void setSubtotalItem(Integer subtotalItem) { this.subtotalItem = subtotalItem; }

    public Integer getUtilidadItem() { return utilidadItem; }
    public void setUtilidadItem(Integer utilidadItem) { this.utilidadItem = utilidadItem; }

    public Pedido getPedido() { return pedido; }
    public void setPedido(Pedido pedido) { this.pedido = pedido; }

    public Producto getProducto() { return producto; }
    public void setProducto(Producto producto) { this.producto = producto; }
    public boolean isSinInventario() { return sinInventario; }
    public void setSinInventario(boolean sinInventario) { this.sinInventario = sinInventario; }
}
