package com.hotclick.model;
import com.hotclick.utils.Constants;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@org.hibernate.annotations.BatchSize(size = 50)
@Table(name = "hot_click_empresa_tb")
public class Empresa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_empresa")
    private Long id;

    @Column(name = "nombre_empresa", nullable = false, length = 200)
    private String nombreEmpresa;

    @Column(name = "nombre_comercial", length = 200)
    private String nombreComercial;

    @Column(name = "slug", nullable = false, unique = true, length = 100)
    private String slug;

    @Column(name = "ruc_cedula", length = 30)
    private String rucCedula;

    @Column(name = "correo_empresa", nullable = false, unique = true, length = 150)
    private String correoEmpresa;

    @Column(name = "telefono_empresa", length = 30)
    private String telefonoEmpresa;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "color_primario", length = 7)
    private String colorPrimario = "#E73B33";

    @Column(name = "color_secundario", length = 7)
    private String colorSecundario = "#152B5E";

    @Column(name = "moneda_defecto", length = 3)
    private String monedaDefecto = "CRC";

    @Column(name = "pais_operacion", length = 3)
    private String paisOperacion = "CRC";

    @Column(name = "plan_saas", nullable = false, length = 30)
    private String planSaas = "GRATUITO";

    @Column(name = "estado_empresa", nullable = false, length = 20)
    private String estadoEmpresa = "ACTIVO";

    @Column(name = "fecha_registro")
    private LocalDateTime fechaRegistro;

    @Column(name = "fecha_aprobacion")
    private LocalDateTime fechaAprobacion;

    /** H-103: motivo del último rechazo de la solicitud (V275). Solo lo ve el dueño del negocio. */
    @Column(name = "motivo_rechazo", length = 500)
    private String motivoRechazo;

    @Column(name = "fecha_rechazo")
    private LocalDateTime fechaRechazo;

    @Column(name = "numero_whatsapp", length = 30)
    private String numeroWhatsapp;

    /** Categoría principal del negocio (perfil público / wizard). */
    @Column(name = "categoria_negocio", length = 100)
    private String categoriaNegocio;

    /** V271: estilo visual de la tienda pública elegido por el negocio. Vacío = se deduce de la categoría. */
    @Column(name = "estilo_tienda", length = 30)
    private String estiloTienda;

    /** V308: tema visual de la tienda pública (lista cerrada en {@code TemaTienda}). NULL = sin tema propio. */
    @Column(name = "tema_tienda", length = 40)
    private String temaTienda;

    /** V308: imagen de fondo de la tienda; siempre un archivo que subió este negocio. NULL = sin fondo. */
    @Column(name = "fondo_tienda_url", length = 500)
    private String fondoTiendaUrl;

    @Column(name = "fondo_tienda_modo", nullable = false, length = 12, columnDefinition = "varchar(12) default 'cubrir'")
    private String fondoTiendaModo = "cubrir";

    @Column(name = "instagram", length = 100)
    private String instagram;

    @Column(name = "zona_envio", length = 100)
    private String zonaEnvio;

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    @Column(name = "visibilidad_publica", nullable = false)
    private Boolean visibilidadPublica = true;

    /** V307: un administrador ocultó la tienda; el dueño no la puede republicar hasta que la plataforma la muestre. */
    @Column(name = "oculta_por_plataforma", nullable = false, columnDefinition = "boolean default false")
    private boolean ocultaPorPlataforma = false;

    /** Tienda interna de prueba (V241): no sale en sitemap, directorio ni vitrinas públicas. */
    @Column(name = "es_prueba", nullable = false)
    private boolean esPrueba = false;

    /** Carrusel del inicio: negocio destacado por el superadmin (V173). Solo se destacan negocios activos. */
    @Column(name = "destacado", nullable = false)
    private Boolean destacado = false;

    @Column(name = "destacado_orden")
    private Integer destacadoOrden;

    @Column(name = "destacado_desde")
    private java.time.LocalDateTime destacadoDesde;

    /** Pausa de cobros en línea decidida por HotClick (no por ONVO). */
    @Column(name = "cobros_pausados", nullable = false)
    private Boolean cobrosPausados = false;

    /** Tienda pausada por HotClick: /api/tienda/{slug} responde 410 TIENDA_PAUSADA. */
    @Column(name = "tienda_pausada", nullable = false)
    private Boolean tiendaPausada = false;

    /** V299: suspendido por no pagar el recargo de una factura de pedido incumplida. */
    @Column(name = "suspendido_factura", nullable = false, columnDefinition = "boolean default false")
    private Boolean suspendidoFactura = false;
    @Column(name = "suspendido_factura_en")
    private java.time.LocalDateTime suspendidoFacturaEn;
    @Column(name = "pausa_previa_suspension", nullable = false, columnDefinition = "boolean default false")
    private Boolean pausaPreviaSuspension = false;

    @Column(name = "fk_id_estado", nullable = false)
    private Integer estado = 1;

    // ── Configuración fiscal Hacienda CR (F12) ────────────────────────────────

    @Column(name = "cedula_juridica", length = 20)
    private String cedulaJuridica;

    /** '01'=Física, '02'=Jurídica */
    @Column(name = "tipo_cedula", length = 2)
    private String tipoCedula = "02";

    @Column(name = "actividad_economica", length = 10)
    private String actividadEconomica;

    @Column(name = "nombre_comercial_fe", length = 200)
    private String nombreComercialFe;

    @Column(name = "usuario_hacienda", length = 100)
    private String usuarioHacienda;

    /** AES-256 cifrado — nunca exponer en respuestas REST */
    @Column(name = "clave_hacienda_enc")
    private String claveHaciendaEnc;

    /** Path al PKCS#12 en el almacenamiento S3 */
    @Column(name = "cert_p12_path", length = 500)
    private String certP12Path;

    /** PIN del certificado — AES-256 cifrado */
    @Column(name = "pin_cert_enc")
    private String pinCertEnc;

    /** STAG (sandbox) o PROD — solo ADMIN puede cambiar a PROD */
    @Column(name = "ambiente_hacienda", length = 4)
    private String ambienteHacienda = "STAG";

    // ── Situación fiscal del negocio (Fase 1 base fiscal, V244) ───────────────
    // Separada de la configuración de emisión de arriba: define la comisión efectiva del marketplace.

    /** INSCRITO | REGIMEN_SIMPLIFICADO | NO_INSCRITO; null = sin declarar (paga el extra). */
    @Column(name = "situacion_fiscal", length = 25)
    private String situacionFiscal;

    @Column(name = "cedula_fiscal", length = 12)
    private String cedulaFiscal;

    @Column(name = "nombre_fiscal", length = 150)
    private String nombreFiscal;

    @Column(name = "actividad_fiscal", length = 150)
    private String actividadFiscal;

    @Column(name = "correo_facturacion", length = 150)
    private String correoFacturacion;

    @Column(name = "fecha_situacion_fiscal")
    private LocalDateTime fechaSituacionFiscal;

    /** El extra por no estar inscrito solo se quita cuando un ADMIN verifica lo declarado. */
    @Column(name = "fiscal_verificado", nullable = false)
    private boolean fiscalVerificado = false;

    @Column(name = "fiscal_verificado_por")
    private Long fiscalVerificadoPor;

    @Column(name = "fecha_fiscal_verificado")
    private LocalDateTime fechaFiscalVerificado;

    /** Comprobación automática contra la API pública de Hacienda: COINCIDE | NO_COINCIDE | NO_ENCONTRADO | ERROR_CONSULTA. */
    @Column(name = "fiscal_verif_auto", length = 20)
    private String fiscalVerifAuto;

    /** JSON corto con lo que respondió Hacienda y las diferencias; solo lo necesario para comparar. */
    @Column(name = "fiscal_verif_auto_detalle", length = 2000)
    private String fiscalVerifAutoDetalle;

    @Column(name = "fiscal_verif_auto_fecha")
    private LocalDateTime fiscalVerifAutoFecha;

    /** Declaración jurada: cuándo y quién (id de usuario, sin IP) aceptó que los datos fiscales son verdaderos. */
    @Column(name = "fiscal_declaracion_fecha")
    private LocalDateTime fiscalDeclaracionFecha;

    @Column(name = "fiscal_declaracion_por")
    private Long fiscalDeclaracionPor;

    // ── Billing Stripe (F14) ─────────────────────────────────────────────────

    @Column(name = "stripe_customer_id", length = 100)
    private String stripeCustomerId;

    // ── Plan SaaS estructurado (F10) ──────────────────────────────────────────

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_plan")
    private Plan plan;

    /** Plan elegido al registrarse: EMPRENDEDOR | PYME | NEGOCIO_PLUS (null = no eligio). V273. */
    @Column(name = "plan_solicitado", length = 20)
    private String planSolicitado;

    /** ACTIVO | TRIAL | VENCIDO */
    @Column(name = "estado_plan", length = 20)
    private String estadoPlan = "ACTIVO";

    /** Día de cobro de la mensualidad: 28 (por defecto) o 13 (V168). */
    // columnDefinition solo describe el tipo real que dejan las migraciones (DDL/validate); no cambia binding ni runtime.
    @Column(name = "dia_cobro", nullable = false, columnDefinition = "int2")
    private Integer diaCobro = 28;

    /** Pago periódico de ventas con tarjeta: QUINCENAL o MENSUAL (V168). */
    @Column(name = "frecuencia_payout", nullable = false, length = 10)
    private String frecuenciaPayout = "QUINCENAL";

    @Column(name = "fecha_venc_plan")
    private LocalDate fechaVencPlan;

    @Column(name = "trial_hasta")
    private LocalDate trialHasta;

    /** Último día del trial del plan Emprendedor (V206). NULL si el negocio no recibió ese trial. */
    @Column(name = "trial_emprendedor_hasta")
    private LocalDate trialEmprendedorHasta;

    /** V300: día en que empezó a cobrarse la mensualidad Emprendedor (se escribe una sola vez). NULL = aún no. */
    @Column(name = "suscripcion_emprendedor_cobro_desde")
    private LocalDate suscripcionEmprendedorCobroDesde;

    /** V300: último día gratis al empezar el cobro (una sola vez por negocio). NULL = sin días gratis. */
    @Column(name = "suscripcion_emprendedor_gratis_hasta")
    private LocalDate suscripcionEmprendedorGratisHasta;

    /** Puesto (1..cupo) que ocupó en el trial Emprendedor (V206). UNIQUE: dos negocios nunca comparten puesto. */
    @Column(name = "trial_emprendedor_pos", unique = true)
    private Integer trialEmprendedorPos;

    /** Titular del puesto (V207): usuario propietario que lo reclamó al aprobarse. UNIQUE = una persona, un puesto. */
    @Column(name = "trial_emprendedor_titular_usuario", unique = true)
    private Long trialEmprendedorTitularUsuario;

    /** Titular del puesto (V207): correo verificado normalizado (sin alias +tag ni puntos de Gmail). UNIQUE. */
    @Column(name = "trial_emprendedor_titular_correo", length = 160, unique = true)
    private String trialEmprendedorTitularCorreo;

    /** V264: cuándo recibió el primer mes gratis de un plan de pago (PYME/NEGOCIO_PLUS). Una vez por negocio; nunca se limpia. updatable=false: solo la escriben los UPDATE condicionales del repo (un save() obsoleto no puede resetearla).  */
    @Column(name = "primer_mes_gratis_usado_en", updatable = false)
    private java.time.LocalDateTime primerMesGratisUsadoEn;

    @Column(name = "timezone", length = 50)
    private String timezone = "America/Costa_Rica";

    // ── White label branding (F18) ────────────────────────────────────────────

    @Column(name = "color_acento", length = 7)
    private String colorAcento = "#1747A8";

    @Column(name = "tagline", length = 200)
    private String tagline;

    @Column(name = "footer_texto", length = 500)
    private String footerTexto;

    @Column(name = "font_familia", length = 50)
    private String fontFamilia = "Inter";

    @Column(name = "favicon_url", length = 500)
    private String faviconUrl;

    @Column(name = "og_imagen_url", length = 500)
    private String ogImagenUrl;

    @Column(name = "dominio_custom", length = 200)
    private String dominioCustom;

    // ── Tienda pública por slug ───────────────────────────────────────────────

    /** Bodega que recibe los pedidos del catálogo público (/tienda/{slug}).
     *  Si es null, el StorefrontController usa la primera bodega activa de la empresa. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_bodega_venta_online")
    private Bodega bodegaVentaOnline;

    // ── Verificación Hacienda CR (V85) ───────────────────────────────────────

    @Column(name = "inscrito_hacienda", nullable = false)
    private Boolean inscritoHacienda = false;

    @Column(name = "regimen_tributario", length = 60)
    private String regimenTributario;

    /** M4: SIMPLIFICADO (precio sin IVA; la factura suma el 13 %) o TRADICIONAL (precio con IVA incluido). */
    @Column(name = "regimen_iva", length = 20, nullable = false)
    private String regimenIva = "SIMPLIFICADO";
    /** Ubicación del emisor para el XML 4.4 (códigos de Hacienda). Obligatoria para emitir. */
    @Column(name = "ubicacion_provincia", length = 1)
    private String ubicacionProvincia;

    @Column(name = "ubicacion_canton", length = 2)
    private String ubicacionCanton;

    @Column(name = "ubicacion_distrito", length = 2)
    private String ubicacionDistrito;

    @Column(name = "ubicacion_otras_senas", length = 250)
    private String ubicacionOtrasSenas;

    @Column(name = "nombre_hacienda", length = 200)
    private String nombreHacienda;

    @Column(name = "fecha_verificacion_hacienda")
    private LocalDateTime fechaVerificacionHacienda;

    // ── LATAM Expansion (F25) ─────────────────────────────────────────────────

    @Column(name = "moneda_facturacion", length = 3)
    private String monedaFacturacion = "CRC";

    @Column(name = "tax_rate_pct", precision = 5, scale = 2)
    private java.math.BigDecimal taxRatePct = java.math.BigDecimal.valueOf(13.00);

    @Column(name = "locale_codigo", length = 10)
    private String localeCodigo = "es-CR";

    // ── Comisión de pasarela absorbida en precio (V133) ──────────────────────────

    /** % estimado pasarela tarjeta (p.ej. 4.80 con IVA sobre comisión). */
    @Column(name = "pct_comision_tarjeta", precision = 5, scale = 2, nullable = false)
    private java.math.BigDecimal pctComisionTarjeta = java.math.BigDecimal.valueOf(4.80);

    /** Cargo fijo estimado de la pasarela en CRC. */
    @Column(name = "monto_fijo_comision_crc", nullable = false)
    private Integer montoFijoComisionCrc = 200;

    /** Descuento opcional al pagar SINPE/efectivo (0 = solo badge informativo). */
    @Column(name = "pct_descuento_sinpe", precision = 5, scale = 2, nullable = false)
    private java.math.BigDecimal pctDescuentoSinpe = java.math.BigDecimal.ZERO;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombreEmpresa() { return nombreEmpresa; }
    public void setNombreEmpresa(String nombreEmpresa) { this.nombreEmpresa = nombreEmpresa; }

    public String getNombreComercial() { return nombreComercial; }
    public void setNombreComercial(String nombreComercial) { this.nombreComercial = nombreComercial; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getRucCedula() { return rucCedula; }
    public void setRucCedula(String rucCedula) { this.rucCedula = rucCedula; }

    public String getCorreoEmpresa() { return correoEmpresa; }
    public void setCorreoEmpresa(String correoEmpresa) { this.correoEmpresa = correoEmpresa; }

    public String getTelefonoEmpresa() { return telefonoEmpresa; }
    public void setTelefonoEmpresa(String telefonoEmpresa) { this.telefonoEmpresa = telefonoEmpresa; }

    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }

    public String getColorPrimario() { return colorPrimario; }
    public void setColorPrimario(String colorPrimario) { this.colorPrimario = colorPrimario; }

    public String getColorSecundario() { return colorSecundario; }
    public void setColorSecundario(String colorSecundario) { this.colorSecundario = colorSecundario; }

    public String getMonedaDefecto() { return monedaDefecto; }
    public void setMonedaDefecto(String monedaDefecto) { this.monedaDefecto = monedaDefecto; }

    public String getPaisOperacion() { return paisOperacion; }
    public void setPaisOperacion(String paisOperacion) { this.paisOperacion = paisOperacion; }

    public String getPlanSaas() { return planSaas; }
    public void setPlanSaas(String planSaas) { this.planSaas = planSaas; }

    public String getEstadoEmpresa() { return estadoEmpresa; }
    public void setEstadoEmpresa(String estadoEmpresa) { this.estadoEmpresa = estadoEmpresa; }

    public LocalDateTime getFechaRegistro() { return fechaRegistro; }
    public void setFechaRegistro(LocalDateTime fechaRegistro) { this.fechaRegistro = fechaRegistro; }

    public LocalDateTime getFechaAprobacion() { return fechaAprobacion; }
    public void setFechaAprobacion(LocalDateTime fechaAprobacion) { this.fechaAprobacion = fechaAprobacion; }

    public String getMotivoRechazo() { return motivoRechazo; }
    public void setMotivoRechazo(String motivoRechazo) { this.motivoRechazo = motivoRechazo; }

    public LocalDateTime getFechaRechazo() { return fechaRechazo; }
    public void setFechaRechazo(LocalDateTime fechaRechazo) { this.fechaRechazo = fechaRechazo; }

    public String getNumeroWhatsapp() { return numeroWhatsapp; }
    public void setNumeroWhatsapp(String numeroWhatsapp) { this.numeroWhatsapp = numeroWhatsapp; }

    public String getCategoriaNegocio() { return categoriaNegocio; }
    public void setCategoriaNegocio(String categoriaNegocio) { this.categoriaNegocio = categoriaNegocio; }

    public String getEstiloTienda() { return estiloTienda; }
    public void setEstiloTienda(String estiloTienda) { this.estiloTienda = estiloTienda; }

    // @JsonIgnore: la apariencia solo sale por /api/empresa/apariencia y por los datos públicos de la tienda.
    @JsonIgnore
    public String getTemaTienda() { return temaTienda; }
    public void setTemaTienda(String temaTienda) { this.temaTienda = temaTienda; }
    @JsonIgnore
    public String getFondoTiendaUrl() { return fondoTiendaUrl; }
    public void setFondoTiendaUrl(String fondoTiendaUrl) { this.fondoTiendaUrl = fondoTiendaUrl; }
    @JsonIgnore
    public String getFondoTiendaModo() { return fondoTiendaModo; }
    public void setFondoTiendaModo(String fondoTiendaModo) { this.fondoTiendaModo = fondoTiendaModo; }

    public String getInstagram() { return instagram; }
    public void setInstagram(String instagram) { this.instagram = instagram; }

    public String getZonaEnvio() { return zonaEnvio; }
    public void setZonaEnvio(String zonaEnvio) { this.zonaEnvio = zonaEnvio; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Boolean getVisibilidadPublica() { return visibilidadPublica; }
    public void setVisibilidadPublica(Boolean visibilidadPublica) { this.visibilidadPublica = visibilidadPublica; }

    public boolean isOcultaPorPlataforma() { return ocultaPorPlataforma; }
    public void setOcultaPorPlataforma(boolean ocultaPorPlataforma) { this.ocultaPorPlataforma = ocultaPorPlataforma; }

    public boolean isEsPrueba() { return esPrueba; }
    public void setEsPrueba(boolean esPrueba) { this.esPrueba = esPrueba; }

    public boolean isSuspendidoFactura() { return Boolean.TRUE.equals(suspendidoFactura); }
    public void setSuspendidoFactura(Boolean v) { this.suspendidoFactura = Boolean.TRUE.equals(v); }
    public java.time.LocalDateTime getSuspendidoFacturaEn() { return suspendidoFacturaEn; }
    public void setSuspendidoFacturaEn(java.time.LocalDateTime v) { this.suspendidoFacturaEn = v; }
    public boolean isPausaPreviaSuspension() { return Boolean.TRUE.equals(pausaPreviaSuspension); }
    public void setPausaPreviaSuspension(Boolean v) { this.pausaPreviaSuspension = Boolean.TRUE.equals(v); }
    public boolean isTiendaPausada() { return Boolean.TRUE.equals(tiendaPausada); }
    public void setTiendaPausada(Boolean tiendaPausada) { this.tiendaPausada = Boolean.TRUE.equals(tiendaPausada); }

    public boolean isCobrosPausados() { return Boolean.TRUE.equals(cobrosPausados); }
    public void setCobrosPausados(Boolean cobrosPausados) { this.cobrosPausados = Boolean.TRUE.equals(cobrosPausados); }

    public Integer getEstado() { return estado; }
    public void setEstado(Integer estado) { this.estado = estado; }

    public String getCedulaJuridica() { return cedulaJuridica; }
    public void setCedulaJuridica(String v) { this.cedulaJuridica = v; }

    public String getTipoCedula() { return tipoCedula; }
    public void setTipoCedula(String v) { this.tipoCedula = v; }

    public String getActividadEconomica() { return actividadEconomica; }
    public void setActividadEconomica(String v) { this.actividadEconomica = v; }

    public String getNombreComercialFe() { return nombreComercialFe != null ? nombreComercialFe : nombreComercial; }
    public void setNombreComercialFe(String v) { this.nombreComercialFe = v; }

    @JsonIgnore
    public String getUsuarioHacienda() { return usuarioHacienda; }
    public void setUsuarioHacienda(String v) { this.usuarioHacienda = v; }

    @JsonIgnore
    public String getClaveHaciendaEnc() { return claveHaciendaEnc; }
    public void setClaveHaciendaEnc(String v) { this.claveHaciendaEnc = v; }

    @JsonIgnore
    public String getCertP12Path() { return certP12Path; }
    public void setCertP12Path(String v) { this.certP12Path = v; }

    @JsonIgnore
    public String getPinCertEnc() { return pinCertEnc; }
    public void setPinCertEnc(String v) { this.pinCertEnc = v; }

    public String getAmbienteHacienda() { return ambienteHacienda != null ? ambienteHacienda : "STAG"; }
    public void setAmbienteHacienda(String v) { this.ambienteHacienda = v; }

    public String getSituacionFiscal() { return situacionFiscal; }
    public void setSituacionFiscal(String v) { this.situacionFiscal = v; }
    public String getCedulaFiscal() { return cedulaFiscal; }
    public void setCedulaFiscal(String v) { this.cedulaFiscal = v; }
    public String getNombreFiscal() { return nombreFiscal; }
    public void setNombreFiscal(String v) { this.nombreFiscal = v; }
    public String getActividadFiscal() { return actividadFiscal; }
    public void setActividadFiscal(String v) { this.actividadFiscal = v; }
    public String getCorreoFacturacion() { return correoFacturacion; }
    public void setCorreoFacturacion(String v) { this.correoFacturacion = v; }
    public LocalDateTime getFechaSituacionFiscal() { return fechaSituacionFiscal; }
    public void setFechaSituacionFiscal(LocalDateTime v) { this.fechaSituacionFiscal = v; }
    public boolean isFiscalVerificado() { return fiscalVerificado; }
    public void setFiscalVerificado(boolean v) { this.fiscalVerificado = v; }
    public Long getFiscalVerificadoPor() { return fiscalVerificadoPor; }
    public void setFiscalVerificadoPor(Long v) { this.fiscalVerificadoPor = v; }
    public LocalDateTime getFechaFiscalVerificado() { return fechaFiscalVerificado; }
    public void setFechaFiscalVerificado(LocalDateTime v) { this.fechaFiscalVerificado = v; }
    public String getFiscalVerifAuto() { return fiscalVerifAuto; }
    public void setFiscalVerifAuto(String v) { this.fiscalVerifAuto = v; }
    public String getFiscalVerifAutoDetalle() { return fiscalVerifAutoDetalle; }
    public void setFiscalVerifAutoDetalle(String v) { this.fiscalVerifAutoDetalle = v; }
    public LocalDateTime getFiscalVerifAutoFecha() { return fiscalVerifAutoFecha; }
    public void setFiscalVerifAutoFecha(LocalDateTime v) { this.fiscalVerifAutoFecha = v; }
    public LocalDateTime getFiscalDeclaracionFecha() { return fiscalDeclaracionFecha; }
    public void setFiscalDeclaracionFecha(LocalDateTime v) { this.fiscalDeclaracionFecha = v; }
    public Long getFiscalDeclaracionPor() { return fiscalDeclaracionPor; }
    public void setFiscalDeclaracionPor(Long v) { this.fiscalDeclaracionPor = v; }

    public boolean isConfiguracionFiscalCompleta() {
        return cedulaJuridica != null && !cedulaJuridica.isBlank()
            && actividadEconomica != null && !actividadEconomica.isBlank()
            && usuarioHacienda != null && !usuarioHacienda.isBlank()
            && claveHaciendaEnc != null && !claveHaciendaEnc.isBlank()
            && certP12Path != null && !certP12Path.isBlank()
            && pinCertEnc != null && !pinCertEnc.isBlank();
    }

    @JsonIgnore
    public String getStripeCustomerId() { return stripeCustomerId; }
    public void setStripeCustomerId(String v) { this.stripeCustomerId = v; }

    public Plan getPlan() { return plan; }
    public void setPlan(Plan plan) { this.plan = plan; }

    public String getPlanSolicitado() { return planSolicitado; }
    public void setPlanSolicitado(String planSolicitado) { this.planSolicitado = planSolicitado; }
    public String getEstadoPlan() { return estadoPlan; }
    public void setEstadoPlan(String estadoPlan) { this.estadoPlan = estadoPlan; }

    public LocalDate getSuscripcionEmprendedorCobroDesde() { return suscripcionEmprendedorCobroDesde; }
    public void setSuscripcionEmprendedorCobroDesde(LocalDate v) { this.suscripcionEmprendedorCobroDesde = v; }
    public LocalDate getSuscripcionEmprendedorGratisHasta() { return suscripcionEmprendedorGratisHasta; }
    public void setSuscripcionEmprendedorGratisHasta(LocalDate v) { this.suscripcionEmprendedorGratisHasta = v; }

    public LocalDate getFechaVencPlan() { return fechaVencPlan; }
    public void setFechaVencPlan(LocalDate fechaVencPlan) { this.fechaVencPlan = fechaVencPlan; }

    public LocalDate getTrialHasta() { return trialHasta; }
    public void setTrialHasta(LocalDate trialHasta) { this.trialHasta = trialHasta; }
    public java.time.LocalDateTime getPrimerMesGratisUsadoEn() { return primerMesGratisUsadoEn; }
    public void setPrimerMesGratisUsadoEn(java.time.LocalDateTime v) { this.primerMesGratisUsadoEn = v; }
    public LocalDate getTrialEmprendedorHasta() { return trialEmprendedorHasta; }
    public void setTrialEmprendedorHasta(LocalDate v) { this.trialEmprendedorHasta = v; }
    public Integer getTrialEmprendedorPos() { return trialEmprendedorPos; }
    public void setTrialEmprendedorPos(Integer v) { this.trialEmprendedorPos = v; }
    public Long getTrialEmprendedorTitularUsuario() { return trialEmprendedorTitularUsuario; }
    public void setTrialEmprendedorTitularUsuario(Long v) { this.trialEmprendedorTitularUsuario = v; }
    public String getTrialEmprendedorTitularCorreo() { return trialEmprendedorTitularCorreo; }
    public void setTrialEmprendedorTitularCorreo(String v) { this.trialEmprendedorTitularCorreo = v; }

    public String getTimezone() { return timezone != null ? timezone : "America/Costa_Rica"; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public String getColorAcento() { return colorAcento != null ? colorAcento : "#1747A8"; }
    public void setColorAcento(String v) { this.colorAcento = v; }

    public String getTagline() { return tagline; }
    public void setTagline(String v) { this.tagline = v; }

    public String getFooterTexto() { return footerTexto; }
    public void setFooterTexto(String v) { this.footerTexto = v; }

    public String getFontFamilia() { return fontFamilia != null ? fontFamilia : "Inter"; }
    public void setFontFamilia(String v) { this.fontFamilia = v; }

    public String getFaviconUrl() { return faviconUrl; }
    public void setFaviconUrl(String v) { this.faviconUrl = v; }

    public String getOgImagenUrl() { return ogImagenUrl; }
    public void setOgImagenUrl(String v) { this.ogImagenUrl = v; }

    public String getDominioCustom() { return dominioCustom; }
    public void setDominioCustom(String v) { this.dominioCustom = v; }

    public Boolean getInscritoHacienda() { return inscritoHacienda != null ? inscritoHacienda : false; }
    public void setInscritoHacienda(Boolean v) { this.inscritoHacienda = v; }

    public String getRegimenTributario() { return regimenTributario; }
    public void setRegimenTributario(String v) { this.regimenTributario = v; }

    public String getRegimenIva() { return regimenIva != null ? regimenIva : "SIMPLIFICADO"; }
    public void setRegimenIva(String v) { this.regimenIva = v; }
    public String getUbicacionProvincia() { return ubicacionProvincia; }
    public void setUbicacionProvincia(String v) { this.ubicacionProvincia = v; }
    public String getUbicacionCanton() { return ubicacionCanton; }
    public void setUbicacionCanton(String v) { this.ubicacionCanton = v; }
    public String getUbicacionDistrito() { return ubicacionDistrito; }
    public void setUbicacionDistrito(String v) { this.ubicacionDistrito = v; }
    public String getUbicacionOtrasSenas() { return ubicacionOtrasSenas; }
    public void setUbicacionOtrasSenas(String v) { this.ubicacionOtrasSenas = v; }

    public String getNombreHacienda() { return nombreHacienda; }
    public void setNombreHacienda(String v) { this.nombreHacienda = v; }

    public LocalDateTime getFechaVerificacionHacienda() { return fechaVerificacionHacienda; }
    public void setFechaVerificacionHacienda(LocalDateTime v) { this.fechaVerificacionHacienda = v; }

    public String getMonedaFacturacion() { return monedaFacturacion != null ? monedaFacturacion : "CRC"; }
    public void setMonedaFacturacion(String v) { this.monedaFacturacion = v; }

    public java.math.BigDecimal getTaxRatePct() { return taxRatePct; }
    public void setTaxRatePct(java.math.BigDecimal v) { this.taxRatePct = v; }

    public String getLocaleCodigo() { return localeCodigo != null ? localeCodigo : "es-CR"; }
    public void setLocaleCodigo(String v) { this.localeCodigo = v; }

    public java.math.BigDecimal getPctComisionTarjeta() {
        return pctComisionTarjeta != null ? pctComisionTarjeta : java.math.BigDecimal.valueOf(4.80);
    }
    public void setPctComisionTarjeta(java.math.BigDecimal v) { this.pctComisionTarjeta = v; }

    public Integer getMontoFijoComisionCrc() {
        return montoFijoComisionCrc != null ? montoFijoComisionCrc : 200;
    }
    public void setMontoFijoComisionCrc(Integer v) { this.montoFijoComisionCrc = v; }

    public java.math.BigDecimal getPctDescuentoSinpe() {
        return pctDescuentoSinpe != null ? pctDescuentoSinpe : java.math.BigDecimal.ZERO;
    }
    public void setPctDescuentoSinpe(java.math.BigDecimal v) { this.pctDescuentoSinpe = v; }

    public Bodega getBodegaVentaOnline() { return bodegaVentaOnline; }
    public void setBodegaVentaOnline(Bodega bodegaVentaOnline) { this.bodegaVentaOnline = bodegaVentaOnline; }

    /** Días de trial restantes. -1 si no está en trial. */
    public long getTrialDiasRestantes() {
        if (trialHasta == null) return -1;
        long dias = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(Constants.ZONA_CR), trialHasta);
        return Math.max(0, dias);
    }
    public Integer getDiaCobro() { return diaCobro; }
    public void setDiaCobro(Integer diaCobro) { this.diaCobro = diaCobro; }
    public String getFrecuenciaPayout() { return frecuenciaPayout; }
    public void setFrecuenciaPayout(String frecuenciaPayout) { this.frecuenciaPayout = frecuenciaPayout; }

    public Boolean getDestacado() { return destacado; }
    public void setDestacado(Boolean destacado) { this.destacado = destacado; }
    public Integer getDestacadoOrden() { return destacadoOrden; }
    public void setDestacadoOrden(Integer destacadoOrden) { this.destacadoOrden = destacadoOrden; }
    public java.time.LocalDateTime getDestacadoDesde() { return destacadoDesde; }
    public void setDestacadoDesde(java.time.LocalDateTime destacadoDesde) { this.destacadoDesde = destacadoDesde; }

    // Qué ve el equipo (no el dueño) de inventario; solo aplica en PyME y Negocio Plus.
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "empleado_ve_bodega", nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT TRUE")
    private boolean empleadoVeBodega = true;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "empleado_ve_existencias", nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT TRUE")
    private boolean empleadoVeExistencias = true;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "empleado_ve_costos", nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT TRUE")
    private boolean empleadoVeCostos = true;

    public boolean isEmpleadoVeBodega() { return empleadoVeBodega; }
    public void setEmpleadoVeBodega(boolean v) { this.empleadoVeBodega = v; }
    public boolean isEmpleadoVeExistencias() { return empleadoVeExistencias; }
    public void setEmpleadoVeExistencias(boolean v) { this.empleadoVeExistencias = v; }
    public boolean isEmpleadoVeCostos() { return empleadoVeCostos; }
    public void setEmpleadoVeCostos(boolean v) { this.empleadoVeCostos = v; }
}
