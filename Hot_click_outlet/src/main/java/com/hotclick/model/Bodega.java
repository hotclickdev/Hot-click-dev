package com.hotclick.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@org.hibernate.annotations.BatchSize(size = 50)
@Table(name = "hot_click_bodega_tb")
public class Bodega extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_bodega")
    private Long id;

    @Column(name = "nombre_bodega", nullable = false, length = 100)
    private String nombreBodega;

    @Column(name = "direccion_exacta", nullable = false)
    private String direccionExacta;

    @Column(name = "telefono", nullable = false, length = 20)
    private String telefono;

    @Column(name = "correo_contacto", length = 100)
    private String correoContacto;

    @Column(name = "horario_apertura")
    private LocalTime horarioApertura;

    @Column(name = "horario_cierre")
    private LocalTime horarioCierre;

    @Column(name = "latitud", precision = 10, scale = 8)
    private BigDecimal latitud;

    @Column(name = "longitud", precision = 11, scale = 8)
    private BigDecimal longitud;

    @Column(name = "capacidad_maxima")
    private Integer capacidadMaxima;

    @Column(name = "encargado_nombre", length = 100)
    private String encargadoNombre;

    @Column(name = "provincia", length = 50)
    private String provincia;

    @Column(name = "canton", length = 100)
    private String canton;

    @Column(name = "distrito", length = 100)
    private String distrito;

    /** Si el negocio habilita esta bodega como punto de retiro para clientes finales. */
    @Column(name = "permite_retiro_cliente", nullable = false)
    private Boolean permiteRetiroCliente = false;

    /** Si el negocio entrega él mismo los pedidos de esta bodega (envío propio). */
    @Column(name = "envio_propio", nullable = false)
    private Boolean envioPropio = false;

    /** Tarifa por viaje del envío propio, en colones. 0 = gratis. */
    @Column(name = "envio_propio_tarifa_crc", nullable = false)
    private Integer envioPropioTarifaCrc = 0;

    /** Si el negocio acepta pago en efectivo contra entrega para pedidos de esta bodega. */
    @Column(name = "acepta_efectivo", nullable = false)
    private Boolean aceptaEfectivo = false;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_admin_cliente", nullable = false)
    private Usuario adminCliente;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_empresa")
    private Empresa empresa;

    @Column(name = "fecha_creacion")
    private LocalDateTime fechaCreacion;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombreBodega() { return nombreBodega; }
    public void setNombreBodega(String nombreBodega) { this.nombreBodega = nombreBodega; }

    public String getDireccionExacta() { return direccionExacta; }
    public void setDireccionExacta(String direccionExacta) { this.direccionExacta = direccionExacta; }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }

    public String getCorreoContacto() { return correoContacto; }
    public void setCorreoContacto(String correoContacto) { this.correoContacto = correoContacto; }

    public LocalTime getHorarioApertura() { return horarioApertura; }
    public void setHorarioApertura(LocalTime horarioApertura) { this.horarioApertura = horarioApertura; }

    public LocalTime getHorarioCierre() { return horarioCierre; }
    public void setHorarioCierre(LocalTime horarioCierre) { this.horarioCierre = horarioCierre; }

    public BigDecimal getLatitud() { return latitud; }
    public void setLatitud(BigDecimal latitud) { this.latitud = latitud; }

    public BigDecimal getLongitud() { return longitud; }
    public void setLongitud(BigDecimal longitud) { this.longitud = longitud; }

    public Integer getCapacidadMaxima() { return capacidadMaxima; }
    public void setCapacidadMaxima(Integer capacidadMaxima) { this.capacidadMaxima = capacidadMaxima; }

    public String getEncargadoNombre() { return encargadoNombre; }
    public void setEncargadoNombre(String encargadoNombre) { this.encargadoNombre = encargadoNombre; }

    public String getProvincia() { return provincia; }
    public void setProvincia(String provincia) { this.provincia = provincia; }

    public String getCanton() { return canton; }
    public void setCanton(String canton) { this.canton = canton; }

    public String getDistrito() { return distrito; }
    public void setDistrito(String distrito) { this.distrito = distrito; }

    public Boolean getPermiteRetiroCliente() { return permiteRetiroCliente != null ? permiteRetiroCliente : false; }
    public void setPermiteRetiroCliente(Boolean permiteRetiroCliente) { this.permiteRetiroCliente = permiteRetiroCliente; }
    public Boolean getEnvioPropio() { return envioPropio != null ? envioPropio : false; }
    public void setEnvioPropio(Boolean envioPropio) { this.envioPropio = envioPropio; }
    public Integer getEnvioPropioTarifaCrc() { return envioPropioTarifaCrc != null ? envioPropioTarifaCrc : 0; }
    public void setEnvioPropioTarifaCrc(Integer envioPropioTarifaCrc) { this.envioPropioTarifaCrc = envioPropioTarifaCrc; }
    public Boolean getAceptaEfectivo() { return aceptaEfectivo != null ? aceptaEfectivo : false; }
    public void setAceptaEfectivo(Boolean aceptaEfectivo) { this.aceptaEfectivo = aceptaEfectivo; }

    public Usuario getAdminCliente() { return adminCliente; }
    public void setAdminCliente(Usuario adminCliente) { this.adminCliente = adminCliente; }

    public Empresa getEmpresa() { return empresa; }
    public void setEmpresa(Empresa empresa) { this.empresa = empresa; }
    public Long getEmpresaId() { return empresa != null ? empresa.getId() : null; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
}
