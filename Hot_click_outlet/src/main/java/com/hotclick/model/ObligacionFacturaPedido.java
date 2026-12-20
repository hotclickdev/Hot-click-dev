package com.hotclick.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Obligación de un negocio de subir el XML de la factura de un pedido cuando el comprador la pidió (V299).
 * Una fila por pedido. Si vence el plazo sin XML, el negocio debe el recargo (enlace de pago de ONVO).
 */
@Entity
@Table(name = "hot_click_obligacion_factura_tb")
public class ObligacionFacturaPedido {

    public static final String SOLICITADA = "SOLICITADA";
    public static final String CUMPLIDA = "CUMPLIDA";
    public static final String VENCIDA = "VENCIDA_RECARGO_POR_PAGAR";
    public static final String RECARGO_PAGADO = "RECARGO_PAGADO";
    public static final String ANULADA = "ANULADA";
    public static final String SUSPENDIDA = "SUSPENDIDA";
    /** El negocio no puede emitir factura: la emite HotClick por él (todavía no existe esa emisión). */
    public static final String PENDIENTE_EMISION_HOTCLICK = "PENDIENTE_EMISION_HOTCLICK";

    public static final String MOD_NEGOCIO = "NEGOCIO";
    public static final String MOD_HOTCLICK = "HOTCLICK";

    /** Estados en los que el negocio debe el recargo y todavía no lo paga. */
    public static final Set<String> POR_PAGAR = Set.of(VENCIDA, SUSPENDIDA);
    /** Estados que se anulan si el pedido se reembolsa o cancela. */
    public static final Set<String> ANULABLES = Set.of(SOLICITADA, VENCIDA, SUSPENDIDA, PENDIENTE_EMISION_HOTCLICK);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_obligacion")
    private Long id;
    @Column(name = "fk_id_pedido", nullable = false) private Long pedidoId;
    @Column(name = "fk_id_empresa", nullable = false) private Long empresaId;
    @Column(name = "estado", nullable = false, length = 40) private String estado = SOLICITADA;
    @Column(name = "modalidad", nullable = false, length = 10) private String modalidad = MOD_NEGOCIO;
    @Column(name = "receptor_cedula", length = 30) private String receptorCedula;
    @Column(name = "receptor_nombre", length = 150) private String receptorNombre;
    @Column(name = "receptor_correo", length = 150) private String receptorCorreo;
    @Column(name = "solicitada_en", nullable = false) private LocalDateTime solicitadaEn;
    @Column(name = "fecha_limite", nullable = false) private LocalDateTime fechaLimite;
    @Column(name = "recordatorio_5_en") private LocalDateTime recordatorio5En;
    @Column(name = "recordatorio_10_en") private LocalDateTime recordatorio10En;
    @Column(name = "recordatorio_14_en") private LocalDateTime recordatorio14En;
    @Column(name = "xml_path", length = 300) private String xmlPath;
    @Column(name = "clave_xml", length = 60) private String claveXml;
    @Column(name = "cumplida_en") private LocalDateTime cumplidaEn;
    @Column(name = "recargo_pct", precision = 5, scale = 2) private BigDecimal recargoPct;
    @Column(name = "recargo_crc") private Long recargoCrc;
    @Column(name = "vencida_en") private LocalDateTime vencidaEn;
    @Column(name = "fk_enlace_pago") private Long enlacePagoId;
    /** Historial de enlaces ya usados, como «,12,15,» (un pago sobre un enlace desvinculado no se pierde). */
    @Column(name = "enlaces_previos", length = 200) private String enlacesPrevios;
    @Column(name = "enlace_avisado_en") private LocalDateTime enlaceAvisadoEn;
    @Column(name = "enlace_intentos", nullable = false) private int enlaceIntentos;
    @Column(name = "enlace_ultimo_intento_en") private LocalDateTime enlaceUltimoIntentoEn;
    @Column(name = "enlace_ultimo_error", length = 80) private String enlaceUltimoError;
    @Column(name = "alerta_admin_en") private LocalDateTime alertaAdminEn;
    @Column(name = "recargo_pagado_en") private LocalDateTime recargoPagadoEn;
    @Column(name = "suspendida_en") private LocalDateTime suspendidaEn;
    @Column(name = "a_contactar_en") private LocalDateTime aContactarEn;
    @Column(name = "contactado", nullable = false) private boolean contactado;
    @Column(name = "contactado_en") private LocalDateTime contactadoEn;
    @Column(name = "contacto_nota", length = 500) private String contactoNota;
    @Column(name = "anulada_en") private LocalDateTime anuladaEn;
    @Column(name = "anulada_motivo", length = 60) private String anuladaMotivo;
    @Version
    @Column(name = "version", nullable = false) private long version;
    @Column(name = "creado_en", nullable = false) private LocalDateTime creadoEn = LocalDateTime.now();
    @Column(name = "actualizado_en", nullable = false) private LocalDateTime actualizadoEn = LocalDateTime.now();

    public boolean porPagar() { return POR_PAGAR.contains(estado); }

    public Long getId() { return id; }
    public Long getPedidoId() { return pedidoId; }
    public void setPedidoId(Long v) { this.pedidoId = v; }
    public Long getEmpresaId() { return empresaId; }
    public void setEmpresaId(Long v) { this.empresaId = v; }
    public String getEstado() { return estado; }
    public void setEstado(String v) { this.estado = v; }
    public String getModalidad() { return modalidad; }
    public void setModalidad(String v) { this.modalidad = v; }
    public String getReceptorCedula() { return receptorCedula; }
    public void setReceptorCedula(String v) { this.receptorCedula = v; }
    public String getReceptorNombre() { return receptorNombre; }
    public void setReceptorNombre(String v) { this.receptorNombre = v; }
    public String getReceptorCorreo() { return receptorCorreo; }
    public void setReceptorCorreo(String v) { this.receptorCorreo = v; }
    public LocalDateTime getSolicitadaEn() { return solicitadaEn; }
    public void setSolicitadaEn(LocalDateTime v) { this.solicitadaEn = v; }
    public LocalDateTime getFechaLimite() { return fechaLimite; }
    public void setFechaLimite(LocalDateTime v) { this.fechaLimite = v; }
    public LocalDateTime getRecordatorio5En() { return recordatorio5En; }
    public void setRecordatorio5En(LocalDateTime v) { this.recordatorio5En = v; }
    public LocalDateTime getRecordatorio10En() { return recordatorio10En; }
    public void setRecordatorio10En(LocalDateTime v) { this.recordatorio10En = v; }
    public LocalDateTime getRecordatorio14En() { return recordatorio14En; }
    public void setRecordatorio14En(LocalDateTime v) { this.recordatorio14En = v; }
    public String getXmlPath() { return xmlPath; }
    public void setXmlPath(String v) { this.xmlPath = v; }
    public String getClaveXml() { return claveXml; }
    public void setClaveXml(String v) { this.claveXml = v; }
    public LocalDateTime getCumplidaEn() { return cumplidaEn; }
    public void setCumplidaEn(LocalDateTime v) { this.cumplidaEn = v; }
    public BigDecimal getRecargoPct() { return recargoPct; }
    public void setRecargoPct(BigDecimal v) { this.recargoPct = v; }
    public Long getRecargoCrc() { return recargoCrc; }
    public void setRecargoCrc(Long v) { this.recargoCrc = v; }
    public LocalDateTime getVencidaEn() { return vencidaEn; }
    public void setVencidaEn(LocalDateTime v) { this.vencidaEn = v; }
    public Long getEnlacePagoId() { return enlacePagoId; }
    public void setEnlacePagoId(Long v) { this.enlacePagoId = v; }
    public String getEnlacesPrevios() { return enlacesPrevios; }
    /** Vincula un enlace nuevo y lo anota en el historial. */
    public void asignarEnlace(Long id) {
        this.enlacePagoId = id;
        if (id != null) {
            String h = enlacesPrevios == null ? "," : enlacesPrevios;
            if (!h.contains("," + id + ",") && h.length() < 180) enlacesPrevios = h + id + ",";
        }
    }
    public LocalDateTime getEnlaceAvisadoEn() { return enlaceAvisadoEn; }
    public void setEnlaceAvisadoEn(LocalDateTime v) { this.enlaceAvisadoEn = v; }
    public int getEnlaceIntentos() { return enlaceIntentos; }
    public void setEnlaceIntentos(int v) { this.enlaceIntentos = v; }
    public LocalDateTime getEnlaceUltimoIntentoEn() { return enlaceUltimoIntentoEn; }
    public void setEnlaceUltimoIntentoEn(LocalDateTime v) { this.enlaceUltimoIntentoEn = v; }
    public String getEnlaceUltimoError() { return enlaceUltimoError; }
    public void setEnlaceUltimoError(String v) { this.enlaceUltimoError = v; }
    public LocalDateTime getAlertaAdminEn() { return alertaAdminEn; }
    public void setAlertaAdminEn(LocalDateTime v) { this.alertaAdminEn = v; }
    public LocalDateTime getRecargoPagadoEn() { return recargoPagadoEn; }
    public void setRecargoPagadoEn(LocalDateTime v) { this.recargoPagadoEn = v; }
    public LocalDateTime getSuspendidaEn() { return suspendidaEn; }
    public void setSuspendidaEn(LocalDateTime v) { this.suspendidaEn = v; }
    public LocalDateTime getAContactarEn() { return aContactarEn; }
    public void setAContactarEn(LocalDateTime v) { this.aContactarEn = v; }
    public boolean isContactado() { return contactado; }
    public void setContactado(boolean v) { this.contactado = v; }
    public LocalDateTime getContactadoEn() { return contactadoEn; }
    public void setContactadoEn(LocalDateTime v) { this.contactadoEn = v; }
    public String getContactoNota() { return contactoNota; }
    public void setContactoNota(String v) { this.contactoNota = v; }
    public LocalDateTime getAnuladaEn() { return anuladaEn; }
    public void setAnuladaEn(LocalDateTime v) { this.anuladaEn = v; }
    public String getAnuladaMotivo() { return anuladaMotivo; }
    public void setAnuladaMotivo(String v) { this.anuladaMotivo = v; }
    public long getVersion() { return version; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
    public LocalDateTime getActualizadoEn() { return actualizadoEn; }
    public void setActualizadoEn(LocalDateTime v) { this.actualizadoEn = v; }
}
