package com.hotclick.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.hotclick.dto.json.CantidadEnteraDeserializer;

import java.util.List;

public class PosVentaDTO {

    private Long    clienteId;
    private Long    bodegaId;
    private String  metodoPago;
    private Integer montoRecibido;
    private String  confirmacionSinpe;
    private Integer descuentoGlobal;
    private String  notas;
    private List<Item> items;
    /** M4: venta con factura electrónica (en régimen simplificado suma el IVA al cobro). */
    private Boolean facturaElectronica;
    public boolean isFacturaElectronica() { return Boolean.TRUE.equals(facturaElectronica); }
    public Boolean getFacturaElectronica() { return facturaElectronica; }
    public void setFacturaElectronica(Boolean v) { this.facturaElectronica = v; }

    /** Receptor de la factura electrónica (opcional). Solo se usa si {@code facturaElectronica} es true. */
    private ReceptorFacturaDTO receptorFactura;
    public ReceptorFacturaDTO getReceptorFactura() { return receptorFactura; }
    public void setReceptorFactura(ReceptorFacturaDTO v) { this.receptorFactura = v; }

    public Long getClienteId() { return clienteId; }
    public void setClienteId(Long clienteId) { this.clienteId = clienteId; }

    public Long getBodegaId() { return bodegaId; }
    public void setBodegaId(Long bodegaId) { this.bodegaId = bodegaId; }

    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }

    public Integer getMontoRecibido() { return montoRecibido; }
    public void setMontoRecibido(Integer montoRecibido) { this.montoRecibido = montoRecibido; }

    public String getConfirmacionSinpe() { return confirmacionSinpe; }
    public void setConfirmacionSinpe(String confirmacionSinpe) { this.confirmacionSinpe = confirmacionSinpe; }

    public Integer getDescuentoGlobal() { return descuentoGlobal; }
    public void setDescuentoGlobal(Integer descuentoGlobal) { this.descuentoGlobal = descuentoGlobal; }

    public String getNotas() { return notas; }
    public void setNotas(String notas) { this.notas = notas; }

    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }

    public static class Item {
        private Long    productoId;
        @JsonDeserialize(using = CantidadEnteraDeserializer.class)
        private Integer cantidad;
        private Integer precioUnitario;

        public Long getProductoId() { return productoId; }
        public void setProductoId(Long productoId) { this.productoId = productoId; }

        public Integer getCantidad() { return cantidad; }
        public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

        public Integer getPrecioUnitario() { return precioUnitario; }
        public void setPrecioUnitario(Integer precioUnitario) { this.precioUnitario = precioUnitario; }
    }
}
