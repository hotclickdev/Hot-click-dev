package com.hotclick.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * M-QR (V278): enlace de pago de ONVO que el repartidor muestra como QR en una parada con efectivo pendiente.
 * El comprador paga directo a ONVO; el pago lo confirma una relectura por GET (webhook o conciliación).
 * Ids internos y el id de la sesión nunca salen en la respuesta pública.
 */
@Entity
@Table(name = "hot_click_cobro_qr_parada")
public class CobroQrParada {

    public static final String CREADO = "CREADO";
    public static final String PAGADO = "PAGADO";
    public static final String CANCELADO = "CANCELADO";
    public static final String EXPIRADO = "EXPIRADO";
    /** ONVO cobró pero el pedido ya estaba pagado o cancelado: queda para reembolso manual del admin. */
    public static final String PAGADO_CONFLICTO = "PAGADO_CONFLICTO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "pedido_id", nullable = false)
    private Long pedidoId;

    @Column(name = "ruta_id", nullable = false)
    private Long rutaId;

    @Column(name = "monto_crc", nullable = false)
    private Integer montoCrc;

    @Column(name = "onvo_session_id", nullable = false, unique = true, length = 100)
    private String onvoSessionId;

    @Column(name = "url", nullable = false, length = 500)
    private String url;

    @Column(name = "estado", nullable = false, length = 20)
    private String estado = CREADO;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn;

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "cerrado_en")
    private LocalDateTime cerradoEn;

    public boolean abierto() { return CREADO.equals(estado); }

    /** Abierto y sin vencer a la hora dada. */
    public boolean vigenteEn(LocalDateTime ahora) {
        return abierto() && expiraEn != null && ahora.isBefore(expiraEn);
    }

    public boolean pagado() { return PAGADO.equals(estado) || PAGADO_CONFLICTO.equals(estado); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getPedidoId() { return pedidoId; }
    public void setPedidoId(Long pedidoId) { this.pedidoId = pedidoId; }

    public Long getRutaId() { return rutaId; }
    public void setRutaId(Long rutaId) { this.rutaId = rutaId; }

    public Integer getMontoCrc() { return montoCrc; }
    public void setMontoCrc(Integer montoCrc) { this.montoCrc = montoCrc; }

    public String getOnvoSessionId() { return onvoSessionId; }
    public void setOnvoSessionId(String onvoSessionId) { this.onvoSessionId = onvoSessionId; }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public LocalDateTime getCreadoEn() { return creadoEn; }
    public void setCreadoEn(LocalDateTime creadoEn) { this.creadoEn = creadoEn; }

    public LocalDateTime getExpiraEn() { return expiraEn; }
    public void setExpiraEn(LocalDateTime expiraEn) { this.expiraEn = expiraEn; }

    public LocalDateTime getCerradoEn() { return cerradoEn; }
    public void setCerradoEn(LocalDateTime cerradoEn) { this.cerradoEn = cerradoEn; }
}
