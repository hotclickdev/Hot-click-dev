package com.hotclick.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnDefault;

import java.math.BigDecimal;

/**
 * Fila única (id=1) con las reglas fiscales de la plataforma (V244). Se lee y escribe con
 * {@code ConfiguracionFiscalService}; el mapeo existe para que el esquema de pruebas (ddl-auto) la cree.
 */
@Entity
@Table(name = "hot_click_config_fiscal_tb")
public class ConfigFiscal {
    @Id
    private Long id;
    @Column(name = "regimen_hotclick", nullable = false, length = 20)
    private String regimenHotclick;
    @Column(name = "extra_no_inscrito_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal extraNoInscritoPct;
    @Column(name = "dias_enviar_factura", nullable = false)
    private Integer diasEnviarFactura;
    @Column(name = "onvo_pago_minimo_crc", nullable = false)
    private Integer onvoPagoMinimoCrc;
    @Column(name = "onvo_costo_pago_crc", nullable = false)
    private Integer onvoCostoPagoCrc;
    // V263: con DEFAULT para que el INSERT de la fila única sin estas columnas (V244) siga funcionando en el esquema de pruebas.
    /** V263: salario base (₡) para el tope anual de compras del RTS. */
    @Column(name = "salario_base_crc", columnDefinition = "INTEGER NOT NULL DEFAULT 462200")
    private Integer salarioBaseCrc;
    /** V263: tope mensual de gasto en IA del Contador (USD). */
    // precision/scale + @ColumnDefault (no columnDefinition): con ddl-auto=update Hibernate compara el tipo y, con un
    // columnDefinition de texto, intentaba un ALTER ... SET DATA TYPE en cada arranque (perfil dev).
    @Column(name = "tope_ia_mes_usd", nullable = false, precision = 8, scale = 2)
    @ColumnDefault("20.00")
    private BigDecimal topeIaMesUsd;
    /** V263: preguntas por día y ADMIN al Contador IA. */
    @Column(name = "limite_preguntas_dia", columnDefinition = "INTEGER NOT NULL DEFAULT 30")
    private Integer limitePreguntasDia;

    @Column(name = "hacienda_mensaje_receptor_habilitado", nullable = false, columnDefinition = "boolean default false")
    private boolean haciendaMensajeReceptorHabilitado;
    @Column(name = "tolerancia_factura_negocio_crc", nullable = false, columnDefinition = "integer default 1")
    private Integer toleranciaFacturaNegocioCrc = 1;
    @Column(name = "base_factura_negocio", nullable = false, length = 10, columnDefinition = "varchar(10) default 'NETO'")
    private String baseFacturaNegocio = "NETO";

    @Column(name = "onvo_cobro_a_nombre_negocio", nullable = false, columnDefinition = "boolean default false")
    private Boolean onvoCobroANombreNegocio = false;
    @Column(name = "onvo_enlaces_pago", nullable = false, columnDefinition = "boolean default false")
    private Boolean onvoEnlacesPago = false;

    /** V300: mensualidad Emprendedor (todo apagado por defecto; ver SuscripcionEmprendedorConfigLector). */
    @Column(name = "suscripcion_emprendedor_enabled", nullable = false, columnDefinition = "boolean default false")
    private boolean suscripcionEmprendedorEnabled;
    @Column(name = "suscripcion_emprendedor_monto_crc", nullable = false, columnDefinition = "integer default 5000")
    private Integer suscripcionEmprendedorMontoCrc = 5000;
    @Column(name = "suscripcion_emprendedor_dias_gracia", nullable = false, columnDefinition = "integer default 30")
    private Integer suscripcionEmprendedorDiasGracia = 30;
    @Column(name = "suscripcion_emprendedor_dias_gratis", nullable = false, columnDefinition = "integer default 10")
    private Integer suscripcionEmprendedorDiasGratis = 10;
    @Column(name = "suscripcion_emprendedor_exigir_pago", nullable = false, columnDefinition = "boolean default false")
    private boolean suscripcionEmprendedorExigirPago;
    @Column(name = "suscripcion_emprendedor_aviso_previo_dias", nullable = false, columnDefinition = "integer default 30")
    private Integer suscripcionEmprendedorAvisoPrevioDias = 30;
    @Column(name = "suscripcion_emprendedor_encendido_desde")
    private java.time.LocalDate suscripcionEmprendedorEncendidoDesde;

    @Column(name = "factura_recargo_enabled", nullable = false, columnDefinition = "boolean default false")
    private Boolean facturaRecargoEnabled = false;

    public Boolean getFacturaRecargoEnabled() { return facturaRecargoEnabled; }
    public Boolean getOnvoCobroANombreNegocio() { return onvoCobroANombreNegocio; }
    public Boolean getOnvoEnlacesPago() { return onvoEnlacesPago; }
    public Long getId() { return id; }
    public boolean isHaciendaMensajeReceptorHabilitado() { return haciendaMensajeReceptorHabilitado; }
    public Integer getToleranciaFacturaNegocioCrc() { return toleranciaFacturaNegocioCrc; }
    public String getBaseFacturaNegocio() { return baseFacturaNegocio; }
    public String getRegimenHotclick() { return regimenHotclick; }
    public BigDecimal getExtraNoInscritoPct() { return extraNoInscritoPct; }
    public Integer getDiasEnviarFactura() { return diasEnviarFactura; }
    public Integer getOnvoPagoMinimoCrc() { return onvoPagoMinimoCrc; }
    public Integer getOnvoCostoPagoCrc() { return onvoCostoPagoCrc; }
    public Integer getSalarioBaseCrc() { return salarioBaseCrc; }
    public BigDecimal getTopeIaMesUsd() { return topeIaMesUsd; }
    public Integer getLimitePreguntasDia() { return limitePreguntasDia; }
}
