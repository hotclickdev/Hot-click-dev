package com.hotclick.model;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hotclick.utils.Constants;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Set;

@Entity
@Table(name = "hot_click_solicitud_servicio_tb")
public class SolicitudServicio {

    /** Origen de las solicitudes que nacen en /buscar/foto. */
    public static final String ORIGEN_FOTO = "FOTO";

    /** Estados que cierran una solicitud: desde ese momento corre el plazo de conservación. */
    public static final Set<String> RESUELTOS = Set.of("ENCONTRADO", "NO_ENCONTRADO", "CANCELADO");

    /** Todos los estados válidos. Con otro valor la solicitud sale de la bandeja y no le corre ningún plazo. */
    public static final Set<String> ESTADOS =
        Set.of("PENDIENTE", "EN_BUSQUEDA", "ENCONTRADO", "NO_ENCONTRADO", "CANCELADO");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_solicitud_servicio")
    private Long id;

    @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.hotclick.model.json.UsuarioContactoSerializer.class)
    @ManyToOne
    @JoinColumn(name = "fk_id_usuario")
    private Usuario usuario;

    @Column(name = "nombre_contacto", length = 100)
    private String nombreContacto;

    @Column(name = "telefono_contacto", length = 30)
    private String telefonoContacto;

    @Column(name = "descripcion", nullable = false, columnDefinition = "TEXT")
    private String descripcion;

    @Column(name = "presupuesto", length = 100)
    private String presupuesto;

    @Column(name = "fotos_urls", columnDefinition = "TEXT")
    private String fotosUrls;

    @Column(name = "estado", nullable = false, length = 30)
    private String estado = "PENDIENTE";

    @Column(name = "notas_admin", columnDefinition = "TEXT")
    private String notasAdmin;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now(Constants.ZONA_CR);

    // V303, encargo desde la foto. Fuera del JSON de la entidad: la nota interna y el contacto solo los ve
    // el administrador, por EncargoFotoAdminDTO.

    @JsonIgnore
    @Column(name = "origen", length = 20)
    private String origen;

    @JsonIgnore
    @Column(name = "correo_contacto", length = 150)
    private String correoContacto;

    @JsonIgnore
    @Column(name = "cantidad")
    private Integer cantidad;

    @JsonIgnore
    @Column(name = "nota_interna", columnDefinition = "TEXT")
    private String notaInterna;

    @JsonIgnore
    @Column(name = "respondido_en")
    private LocalDateTime respondidoEn;

    @JsonIgnore
    @Column(name = "consentimiento_en")
    private LocalDateTime consentimientoEn;

    @JsonIgnore
    @Column(name = "autoriza_avisar")
    private Boolean autorizaAvisar;

    /** V304: cuándo se cerró. Null mientras siga abierta o si se reabre. */
    @JsonIgnore
    @Column(name = "resuelto_en")
    private LocalDateTime resueltoEn;

    public LocalDateTime getResueltoEn() { return resueltoEn; }

    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }

    public String getCorreoContacto() { return correoContacto; }
    public void setCorreoContacto(String correoContacto) { this.correoContacto = correoContacto; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

    public String getNotaInterna() { return notaInterna; }
    public void setNotaInterna(String notaInterna) { this.notaInterna = notaInterna; }

    public LocalDateTime getRespondidoEn() { return respondidoEn; }
    public void setRespondidoEn(LocalDateTime respondidoEn) { this.respondidoEn = respondidoEn; }

    public LocalDateTime getConsentimientoEn() { return consentimientoEn; }
    public void setConsentimientoEn(LocalDateTime consentimientoEn) { this.consentimientoEn = consentimientoEn; }

    public Boolean getAutorizaAvisar() { return autorizaAvisar; }
    public void setAutorizaAvisar(Boolean autorizaAvisar) { this.autorizaAvisar = autorizaAvisar; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public String getNombreContacto() { return nombreContacto; }
    public void setNombreContacto(String nombreContacto) { this.nombreContacto = nombreContacto; }

    public String getTelefonoContacto() { return telefonoContacto; }
    public void setTelefonoContacto(String telefonoContacto) { this.telefonoContacto = telefonoContacto; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public String getPresupuesto() { return presupuesto; }
    public void setPresupuesto(String presupuesto) { this.presupuesto = presupuesto; }

    public String getFotosUrls() { return fotosUrls; }
    public void setFotosUrls(String fotosUrls) { this.fotosUrls = fotosUrls; }

    public String getEstado() { return estado; }
    /** Cambia el estado y mantiene {@code resueltoEn}: se fija al cerrar, no se mueve entre cierres y se borra al reabrir. */
    public void setEstado(String estado) {
        this.estado = estado;
        if (estado == null || !RESUELTOS.contains(estado)) {
            this.resueltoEn = null;
        } else if (this.resueltoEn == null) {
            this.resueltoEn = LocalDateTime.now(Constants.ZONA_CR);
        }
    }

    public String getNotasAdmin() { return notasAdmin; }
    public void setNotasAdmin(String notasAdmin) { this.notasAdmin = notasAdmin; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
}
