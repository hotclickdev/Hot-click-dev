package com.hotclick.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class EncargoCheckoutRequest {

    @NotBlank(message = "El método de envío es requerido")
    private String metodoEnvio;

    /** Proveedor de pago; el checkout público solo acepta ONVO. */
    private String provider = "ONVO";

    @Size(max = 500)
    private String notas;

    /**
     * H-80: destino del envío, mismos límites que {@link PaymentCheckoutRequest}. Con retiro en tienda se ignoran.
     * No hay campos de monto: el envío y el total los calcula siempre el servidor.
     */
    @Size(max = 500, message = "La dirección es demasiado larga")
    private String direccionEntrega;

    @Size(max = 60, message = "La provincia es demasiado larga")
    private String provincia;

    @Size(max = 80, message = "El cantón es demasiado largo")
    private String canton;

    public String getMetodoEnvio() { return metodoEnvio; }
    public void setMetodoEnvio(String metodoEnvio) { this.metodoEnvio = metodoEnvio; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getNotas() { return notas; }
    public void setNotas(String notas) { this.notas = notas; }

    public String getDireccionEntrega() { return direccionEntrega; }
    public void setDireccionEntrega(String direccionEntrega) { this.direccionEntrega = direccionEntrega; }

    public String getProvincia() { return provincia; }
    public void setProvincia(String provincia) { this.provincia = provincia; }

    public String getCanton() { return canton; }
    public void setCanton(String canton) { this.canton = canton; }
}
