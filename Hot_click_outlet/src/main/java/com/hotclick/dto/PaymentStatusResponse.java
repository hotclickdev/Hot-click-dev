package com.hotclick.dto;

public class PaymentStatusResponse {

    private Long   pagoId;
    private String estadoPago;
    private String numeroPedido;
    private String metodoPago;
    private String cardLast4;
    private String cardBrand;
    private String fechaTransaccion;
    private Integer total;
    private String proveedor;

    public PaymentStatusResponse() {}

    public Long getPagoId() { return pagoId; }
    public void setPagoId(Long pagoId) { this.pagoId = pagoId; }

    public String getEstadoPago() { return estadoPago; }
    public void setEstadoPago(String estadoPago) { this.estadoPago = estadoPago; }

    public String getNumeroPedido() { return numeroPedido; }
    public void setNumeroPedido(String numeroPedido) { this.numeroPedido = numeroPedido; }

    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }

    public String getCardLast4() { return cardLast4; }
    public void setCardLast4(String cardLast4) { this.cardLast4 = cardLast4; }

    public String getCardBrand() { return cardBrand; }
    public void setCardBrand(String cardBrand) { this.cardBrand = cardBrand; }

    public String getFechaTransaccion() { return fechaTransaccion; }
    public void setFechaTransaccion(String fechaTransaccion) { this.fechaTransaccion = fechaTransaccion; }

    public Integer getTotal() { return total; }
    public void setTotal(Integer total) { this.total = total; }

    public String getProveedor() { return proveedor; }
    public void setProveedor(String proveedor) { this.proveedor = proveedor; }

    /**
     * SINPE por ONVO: true si ONVO ya rechazó el cobro (intent en requires_payment_method con error) aunque el
     * pago siga PENDIENTE hasta el plazo interno. Solo informa al comprador; no cambia el estado. null = no aplica.
     */
    private Boolean sinpeRechazado;

    public Boolean getSinpeRechazado() { return sinpeRechazado; }
    public void setSinpeRechazado(Boolean sinpeRechazado) { this.sinpeRechazado = sinpeRechazado; }
}
