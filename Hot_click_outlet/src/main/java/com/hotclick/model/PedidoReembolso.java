package com.hotclick.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Reembolso de UN paquete (pedido) de una compra con varios negocios: un solo cobro de ONVO, varios pedidos.
 * Cada negocio se devuelve por separado con un reembolso parcial por el monto de ese pedido. Una fila por pedido
 * (índice único); un intento rechazado queda en RECHAZADO y se puede reintentar sobre la misma fila.
 */
@Entity
@Table(name = "hot_click_pedido_reembolso_tb")
public class PedidoReembolso {

    /** Reservado el monto y el estado del pedido; todavía no se llamó a ONVO (un reintento puede seguir). */
    public static final String RESERVADO = "RESERVADO";
    /** Se commiteó antes del POST a ONVO: si no hubo respuesta clara no se repite (puede haber un refund creado). */
    public static final String EN_VUELO = "EN_VUELO";
    /** ONVO creó el refund y sigue pending. */
    public static final String PENDIENTE = "PENDIENTE";
    /** Pago SINPE por ONVO: lo devuelve ONVO a mano y el admin lo registra. */
    public static final String MANUAL = "MANUAL";
    public static final String COMPLETADO = "COMPLETADO";
    /** ONVO rechazó o el admin registró que no se devolvió: no se movió dinero; se puede reintentar. */
    public static final String RECHAZADO = "RECHAZADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pedido_reembolso")
    private Long id;

    @Column(name = "fk_id_pedido", nullable = false, unique = true)
    private Long pedidoId;

    @Column(name = "fk_id_pago", nullable = false)
    private Long pagoId;

    /** Colones que se devuelven por este pedido (su total: productos, envío e IVA como se cobró). */
    @Column(name = "monto", nullable = false)
    private Integer monto;

    @Column(name = "estado", nullable = false, length = 12)
    private String estado = RESERVADO;

    @Column(name = "onvo_reembolso_id", length = 64)
    private String onvoReembolsoId;

    @Column(name = "idempotency_key", length = 80)
    private String idempotencyKey;

    @Column(name = "error", length = 300)
    private String error;

    /** Estado del pedido antes del reembolso, para restaurarlo si no se devuelve. */
    @Column(name = "estado_pedido_previo", length = 30)
    private String estadoPedidoPrevio;

    @Column(name = "solicitado_por", length = 120)
    private String solicitadoPor;

    @Column(name = "resuelto_por", length = 120)
    private String resueltoPor;

    @Column(name = "resolucion", length = 24)
    private String resolucion;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR);

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn = LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR);

    @PreUpdate
    void alActualizar() { this.actualizadoEn = LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR); }

    /** El monto cuenta contra lo cobrado mientras el reembolso no se haya descartado. */
    public boolean activo() {
        return RESERVADO.equals(estado) || EN_VUELO.equals(estado) || PENDIENTE.equals(estado) || MANUAL.equals(estado);
    }

    public Long getId() { return id; }
    public Long getPedidoId() { return pedidoId; }
    public void setPedidoId(Long v) { this.pedidoId = v; }
    public Long getPagoId() { return pagoId; }
    public void setPagoId(Long v) { this.pagoId = v; }
    public Integer getMonto() { return monto; }
    public void setMonto(Integer v) { this.monto = v; }
    public String getEstado() { return estado; }
    public void setEstado(String v) { this.estado = v; }
    public String getOnvoReembolsoId() { return onvoReembolsoId; }
    public void setOnvoReembolsoId(String v) { this.onvoReembolsoId = v; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String v) { this.idempotencyKey = v; }
    public String getError() { return error; }
    public void setError(String v) { this.error = v == null || v.length() <= 300 ? v : v.substring(0, 300); }
    public String getEstadoPedidoPrevio() { return estadoPedidoPrevio; }
    public void setEstadoPedidoPrevio(String v) { this.estadoPedidoPrevio = v; }
    public String getSolicitadoPor() { return solicitadoPor; }
    public void setSolicitadoPor(String v) { this.solicitadoPor = v == null || v.length() <= 120 ? v : v.substring(0, 120); }
    public String getResueltoPor() { return resueltoPor; }
    public void setResueltoPor(String v) { this.resueltoPor = v == null || v.length() <= 120 ? v : v.substring(0, 120); }
    public String getResolucion() { return resolucion; }
    public void setResolucion(String v) { this.resolucion = v; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public LocalDateTime getActualizadoEn() { return actualizadoEn; }
}
