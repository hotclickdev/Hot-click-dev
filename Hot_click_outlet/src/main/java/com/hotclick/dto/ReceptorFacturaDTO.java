package com.hotclick.dto;

import jakarta.validation.constraints.Size;

/**
 * Receptor de la factura electrónica que el cajero captura en la caja. Solo estos cuatro datos viajan;
 * la validación de formato por tipo vive en {@link com.hotclick.service.pos.ReceptorFactura#validar}.
 */
public class ReceptorFacturaDTO {

    @Size(max = 20)
    private String tipoIdentificacion;
    @Size(max = 40)
    private String identificacion;
    @Size(max = 200)
    private String nombre;
    @Size(max = 200)
    private String correo;

    public String getTipoIdentificacion() { return tipoIdentificacion; }
    public void setTipoIdentificacion(String v) { this.tipoIdentificacion = v; }
    public String getIdentificacion() { return identificacion; }
    public void setIdentificacion(String v) { this.identificacion = v; }
    public String getNombre() { return nombre; }
    public void setNombre(String v) { this.nombre = v; }
    public String getCorreo() { return correo; }
    public void setCorreo(String v) { this.correo = v; }
}
