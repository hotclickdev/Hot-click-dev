package com.hotclick.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.hotclick.utils.TokenSeguimientoPedido;
import jakarta.persistence.*;
import org.hibernate.Hibernate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "hot_click_pedido_tb")
public class Pedido extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pedido")
    private Long id;

    @Column(name = "numero_pedido", unique = true, nullable = false, length = 20)
    private String numeroPedido;

    /** Subpedidos de un mismo checkout (uno por vendedor) comparten este valor y un único Pago. */
    @Column(name = "grupo_pago", length = 40)
    private String grupoPago;

    /**
     * Token del enlace público de seguimiento (/seguimiento/{token}) que va en los correos al comprador.
     * Nunca se serializa: un vendedor que ve su subpedido no debe poder abrir los paquetes de otros vendedores.
     */
    @JsonIgnore
    @Column(name = "token_seguimiento", length = 64, unique = true)
    private String tokenSeguimiento;

    @Column(name = "fecha_pedido")
    private LocalDateTime fechaPedido;

    @Column(name = "fecha_entrega_estimada")
    private LocalDate fechaEntregaEstimada;

    @Column(name = "fecha_entrega_real")
    private LocalDate fechaEntregaReal;

    /** Envío propio: momento en que el comprador confirmó que recibió. Nulo = sin confirmar. */
    @Column(name = "recibido_confirmado_en")
    private LocalDateTime recibidoConfirmadoEn;

    @Column(name = "subtotal", nullable = false)
    private Integer subtotal;

    // Solo lectura para el JSON: el descuento lo calcula el servidor; un cliente no puede fijarlo.
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "descuento_total")
    private Integer descuentoTotal = 0;

    @Column(name = "aplica_impuesto")
    private Boolean aplicaImpuesto = false;

    @Column(name = "monto_impuesto")
    private Integer montoImpuesto = 0;

    @Column(name = "total_pedido", nullable = false)
    private Integer totalPedido;

    @Column(name = "costo_envio")
    private Integer costoEnvio = 0;

    @Column(name = "costo_total_productos", nullable = false)
    private Integer costoTotalProductos;

    @Column(name = "utilidad_bruta", nullable = false)
    private Integer utilidadBruta;

    @Column(name = "margen_ganancia_pedido", precision = 8, scale = 2)
    private BigDecimal margenGananciaPedido;

    /** P-07 (V225): cuándo el pedido consumió stock_actual; no nulo = no se vuelve a descontar. */
    @Column(name = "stock_descontado_en")
    private java.time.LocalDateTime stockDescontadoEn;

    /** ALTO-01 (V229): este pedido tiene unidades en stock_reservado; null = nada propio que liberar o consumir. */
    @Column(name = "stock_reservado_en")
    private java.time.LocalDateTime stockReservadoEn;

    /** V227: cuándo el reembolso ONVO repuso el stock; no nulo = no se vuelve a reponer. */
    @Column(name = "stock_repuesto_en")
    private java.time.LocalDateTime stockRepuestoEn;

    @Column(name = "origen", length = 20)
    private String origen = OrigenPedido.ONLINE.codigo();

    // VARCHAR(30) desde V146: PENDIENTE_COMPROBANTE (21) no cabía en 20.
    @Column(name = "estado_pedido", length = 30)
    private String estadoPedido = "PENDIENTE";

    @Column(name = "metodo_pago", nullable = false, length = 30)
    private String metodoPago;

    @Column(name = "metodo_envio", nullable = false, length = 30)
    private String metodoEnvio;

    @Column(name = "notas")
    private String notas;

    /** Receptor de la factura electrónica capturado en la caja (null si no se pidió). Dato personal: nunca se serializa ni se registra. */
    @JsonIgnore @Column(name = "receptor_factura_tipo", length = 2)
    private String receptorFacturaTipo;
    @JsonIgnore @Column(name = "receptor_factura_identificacion", length = 20)
    private String receptorFacturaIdentificacion;
    @JsonIgnore @Column(name = "receptor_factura_nombre", length = 100)
    private String receptorFacturaNombre;
    @JsonIgnore @Column(name = "receptor_factura_correo", length = 160)
    private String receptorFacturaCorreo;

    @Column(name = "factura_generada")
    private Boolean facturaGenerada = false;

    /** P-04: cobrado con llave ONVO de prueba (mode=test); no es plata real. */
    @com.fasterxml.jackson.annotation.JsonProperty(value = "esPrueba", access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "es_prueba", nullable = false)
    private boolean esPrueba = false;

    @Column(name = "factura_enviada_whatsapp")
    private Boolean facturaEnviadaWhatsapp = false;

    @Column(name = "numero_guia", length = 50)
    private String numeroGuia;

    @Column(name = "url_tracking", length = 500)
    private String urlTracking;

    @Column(name = "notificaciones", columnDefinition = "text")
    private String notificaciones = "[]";

    // Cupones retirados: la columna queda para pedidos históricos; un cliente no puede fijarla.
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "cupon_codigo", length = 20)
    private String cuponCodigo;

    // ── Gift card (F17) ───────────────────────────────────────────────────────
    // Solo lectura para el JSON: pedidos históricos se leen, pero un cliente no puede fijarlos.
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "gift_card_codigo", length = 30)
    private String giftCardCodigo;

    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "gift_card_monto")
    private Integer giftCardMonto = 0;

    // ── Self-checkout QR (F16) ────────────────────────────────────────────────
    /** Nombre de la mesa que generó el pedido (desnormalizado) */
    @Column(name = "mesa_nombre", length = 100)
    private String mesaNombre;

    /** Nombre ingresado por el cliente en el terminal de autoservicio */
    @Column(name = "cliente_nombre", length = 100)
    private String clienteNombre;

    /** Teléfono opcional del cliente */
    @Column(name = "cliente_tel", length = 30)
    private String clienteTel;

    @Column(name = "fecha_envio")
    private LocalDateTime fechaEnvio;

    /** Dirección de entrega del checkout (señas, cantón, provincia); null en retiro. V148. */
    @Column(name = "direccion_entrega", length = 500)
    private String direccionEntrega;

    /** MED-5 Auditor 3: destino estructurado con el que se cobró el envío (V213). */
    @Column(name = "destino_provincia", length = 40)
    private String destinoProvincia;

    @Column(name = "destino_canton", length = 60)
    private String destinoCanton;

    /** GAM, FUERA_GAM o EXPRESS: la tarifa que decidió el servidor. */
    @Column(name = "envio_zona", length = 12)
    private String envioZona;

    /**
     * B-3 Auditor 3: tarifa de la zona ({@link #envioZona}) al momento del cobro, la que se le aplicó al negocio.
     * NO es lo cobrado a este subpedido: eso es {@code costoEnvio}, que en un paquete extra del mismo negocio es ₡0
     * y lleva aquí igualmente la tarifa (p. ej. 5500 con costoEnvio 0).
     */
    @Column(name = "envio_monto_zona")
    private Integer envioMontoZona;

    /** REEMBOLSO o CAMBIO anotado por el operador. No mueve plata. */
    @Column(name = "resolucion_operador", length = 20)
    private String resolucionOperador;

    @Column(name = "resolucion_nota", length = 500)
    private String resolucionNota;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_empresa")
    private Empresa empresa;

    // usuarioFinal se carga via JOIN FETCH (entidad real, no proxy) y la sesión ya cerró al serializar.
    // S-031: solo sale nombre y contacto (UsuarioContactoSerializer), no la cuenta completa del comprador.
    @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.hotclick.model.json.UsuarioContactoSerializer.class)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_usuario_final", nullable = false)
    private Usuario usuarioFinal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_bodega", nullable = false)
    private Bodega bodega;

    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL)
    private List<PedidoItem> items = new ArrayList<>();

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fk_id_compra")
    private Compra compra;

    /** Posición del paquete dentro de la compra (1..n). Null en pedidos previos a V142. */
    @Column(name = "numero_paquete")
    private Integer numeroPaquete;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNumeroPedido() { return numeroPedido; }
    public void setNumeroPedido(String numeroPedido) { this.numeroPedido = numeroPedido; }

    public LocalDateTime getFechaPedido() { return fechaPedido; }
    public void setFechaPedido(LocalDateTime fechaPedido) { this.fechaPedido = fechaPedido; }

    public LocalDate getFechaEntregaEstimada() { return fechaEntregaEstimada; }
    public void setFechaEntregaEstimada(LocalDate fechaEntregaEstimada) { this.fechaEntregaEstimada = fechaEntregaEstimada; }

    public LocalDateTime getRecibidoConfirmadoEn() { return recibidoConfirmadoEn; }
    public void setRecibidoConfirmadoEn(LocalDateTime recibidoConfirmadoEn) { this.recibidoConfirmadoEn = recibidoConfirmadoEn; }

    public LocalDate getFechaEntregaReal() { return fechaEntregaReal; }
    public void setFechaEntregaReal(LocalDate fechaEntregaReal) { this.fechaEntregaReal = fechaEntregaReal; }

    public Integer getSubtotal() { return subtotal; }
    public void setSubtotal(Integer subtotal) { this.subtotal = subtotal; }

    public Integer getDescuentoTotal() { return descuentoTotal; }
    public void setDescuentoTotal(Integer descuentoTotal) { this.descuentoTotal = descuentoTotal; }

    public Boolean getAplicaImpuesto() { return aplicaImpuesto; }
    public void setAplicaImpuesto(Boolean aplicaImpuesto) { this.aplicaImpuesto = aplicaImpuesto; }

    public Integer getMontoImpuesto() { return montoImpuesto; }
    public void setMontoImpuesto(Integer montoImpuesto) { this.montoImpuesto = montoImpuesto; }

    public Integer getTotalPedido() { return totalPedido; }
    public void setTotalPedido(Integer totalPedido) { this.totalPedido = totalPedido; }

    public Integer getCostoEnvio() { return costoEnvio; }
    public void setCostoEnvio(Integer costoEnvio) { this.costoEnvio = costoEnvio; }

    public Integer getCostoTotalProductos() { return costoTotalProductos; }
    public void setCostoTotalProductos(Integer costoTotalProductos) { this.costoTotalProductos = costoTotalProductos; }

    public Integer getUtilidadBruta() { return utilidadBruta; }
    public void setUtilidadBruta(Integer utilidadBruta) { this.utilidadBruta = utilidadBruta; }

    public BigDecimal getMargenGananciaPedido() { return margenGananciaPedido; }
    public void setMargenGananciaPedido(BigDecimal margenGananciaPedido) { this.margenGananciaPedido = margenGananciaPedido; }

    /**
     * P-07 BAJO: avisos de la entrega manual sin stock suficiente (no persiste). Va en la respuesta al admin
     * para que vea qué faltó; el descuento sigue ocurriendo una sola vez.
     */
    /**
     * Solo en la copia que va a la pasarela ({@code CheckoutGrupoFactory.paraCobro}): ids de los pedidos del grupo
     * que se cobran juntos si TODOS son del mismo negocio. null = pedido suelto; vacío = grupo de varios negocios
     * (nunca se cobra a nombre de una cuenta conectada). No persiste.
     */
    @Transient
    @com.fasterxml.jackson.annotation.JsonIgnore
    private List<Long> idsGrupoMismoNegocio;
    public List<Long> getIdsGrupoMismoNegocio() { return idsGrupoMismoNegocio; }
    public void setIdsGrupoMismoNegocio(List<Long> ids) { this.idsGrupoMismoNegocio = ids; }

    @Transient
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    private List<String> advertenciasStock = new ArrayList<>();
    public List<String> getAdvertenciasStock() { return advertenciasStock; }
    public void agregarAdvertenciaStock(String aviso) {
        if (advertenciasStock == null) advertenciasStock = new ArrayList<>();
        advertenciasStock.add(aviso);
    }

    public java.time.LocalDateTime getStockReservadoEn() { return stockReservadoEn; }
    public void setStockReservadoEn(java.time.LocalDateTime stockReservadoEn) { this.stockReservadoEn = stockReservadoEn; }
    public java.time.LocalDateTime getStockDescontadoEn() { return stockDescontadoEn; }
    public void setStockDescontadoEn(java.time.LocalDateTime stockDescontadoEn) { this.stockDescontadoEn = stockDescontadoEn; }

    public java.time.LocalDateTime getStockRepuestoEn() { return stockRepuestoEn; }
    public void setStockRepuestoEn(java.time.LocalDateTime stockRepuestoEn) { this.stockRepuestoEn = stockRepuestoEn; }

    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }

    public String getEstadoPedido() { return estadoPedido; }
    public void setEstadoPedido(String estadoPedido) { this.estadoPedido = estadoPedido; }

    public String getMetodoPago() { return metodoPago; }
    public void setMetodoPago(String metodoPago) { this.metodoPago = metodoPago; }

    public String getMetodoEnvio() { return metodoEnvio; }
    public void setMetodoEnvio(String metodoEnvio) { this.metodoEnvio = metodoEnvio; }

    public String getReceptorFacturaTipo() { return receptorFacturaTipo; }
    public String getReceptorFacturaIdentificacion() { return receptorFacturaIdentificacion; }
    public String getReceptorFacturaNombre() { return receptorFacturaNombre; }
    public String getReceptorFacturaCorreo() { return receptorFacturaCorreo; }
    public void setReceptorFactura(String tipo, String identificacion, String nombre, String correo) {
        this.receptorFacturaTipo = tipo;
        this.receptorFacturaIdentificacion = identificacion;
        this.receptorFacturaNombre = nombre;
        this.receptorFacturaCorreo = correo;
    }
    public boolean tieneReceptorFactura() { return receptorFacturaIdentificacion != null && receptorFacturaTipo != null; }

    public String getNotas() { return notas; }
    public void setNotas(String notas) { this.notas = notas; }

    public boolean isEsPrueba() { return esPrueba; }
    public void setEsPrueba(boolean esPrueba) { this.esPrueba = esPrueba; }
    public Boolean getFacturaGenerada() { return facturaGenerada; }
    public void setFacturaGenerada(Boolean facturaGenerada) { this.facturaGenerada = facturaGenerada; }

    public Boolean getFacturaEnviadaWhatsapp() { return facturaEnviadaWhatsapp; }
    public void setFacturaEnviadaWhatsapp(Boolean facturaEnviadaWhatsapp) { this.facturaEnviadaWhatsapp = facturaEnviadaWhatsapp; }

    public String getNumeroGuia() { return numeroGuia; }
    public void setNumeroGuia(String numeroGuia) { this.numeroGuia = numeroGuia; }

    public String getUrlTracking() { return urlTracking; }
    public void setUrlTracking(String urlTracking) { this.urlTracking = urlTracking; }

    public LocalDateTime getFechaEnvio() { return fechaEnvio; }
    public void setFechaEnvio(LocalDateTime fechaEnvio) { this.fechaEnvio = fechaEnvio; }

    public Empresa getEmpresa() { return empresa; }
    public void setEmpresa(Empresa empresa) { this.empresa = empresa; }
    public Long getEmpresaId() { return empresa != null ? empresa.getId() : null; }

    public String getGrupoPago() { return grupoPago; }
    public void setGrupoPago(String grupoPago) { this.grupoPago = grupoPago; }

    @JsonIgnore
    public String getTokenSeguimiento() { return tokenSeguimiento; }
    public void setTokenSeguimiento(String tokenSeguimiento) { this.tokenSeguimiento = tokenSeguimiento; }

    @PrePersist
    void asegurarTokenSeguimiento() {
        if (tokenSeguimiento == null) tokenSeguimiento = TokenSeguimientoPedido.generar();
        normalizarOrigen();
    }

    /**
     * HOTFIX chk_pedido_origen: última barrera antes del INSERT/UPDATE. Alias conocidos se mapean
     * (TIENDA_WEB→ONLINE, QR→POS, TELEGRAM→MANUAL…); un valor desconocido o nulo queda ONLINE con aviso,
     * en vez de tumbar el checkout con un 500.
     */
    @PreUpdate
    void normalizarOrigen() {
        OrigenPedido o;
        try {
            o = OrigenPedido.normalizar(origen);
        } catch (IllegalArgumentException e) {
            o = null;
        }
        if (o == null) {
            org.slf4j.LoggerFactory.getLogger(Pedido.class)
                .warn("Pedido {}: origen '{}' no permitido por chk_pedido_origen; se guarda ONLINE", numeroPedido, origen);
            o = OrigenPedido.ONLINE;
        }
        origen = o.codigo();
    }

    public Usuario getUsuarioFinal() { return usuarioFinal; }
    public void setUsuarioFinal(Usuario usuarioFinal) { this.usuarioFinal = usuarioFinal; }

    public Bodega getBodega() { return bodega; }
    public void setBodega(Bodega bodega) { this.bodega = bodega; }

    public List<PedidoItem> getItems() { return items; }
    public void setItems(List<PedidoItem> items) { this.items = items; }

    public Compra getCompra() { return compra; }
    public void setCompra(Compra compra) { this.compra = compra; }
    public Long getCompraId() { return cargado(compra) ? compra.getId() : null; }

    // Solo lectura: devuelven null si la relación LAZY no se cargó dentro de la transacción.
    public String getNumeroCompra() { return cargado(compra) ? compra.getNumeroCompra() : null; }
    public Integer getCantidadPaquetes() { return cargado(compra) ? compra.getCantidadPaquetes() : null; }
    public String getNombreNegocio() {
        if (!cargado(empresa)) return null;
        String comercial = empresa.getNombreComercial();
        return comercial != null && !comercial.isBlank() ? comercial : empresa.getNombreEmpresa();
    }

    private static boolean cargado(Object relacion) {
        return relacion != null && Hibernate.isInitialized(relacion);
    }

    public Integer getNumeroPaquete() { return numeroPaquete; }
    public void setNumeroPaquete(Integer numeroPaquete) { this.numeroPaquete = numeroPaquete; }

    @JsonRawValue
    public String getNotificaciones() { return notificaciones != null ? notificaciones : "[]"; }
    @JsonSetter
    public void setNotificaciones(String notificaciones) { this.notificaciones = notificaciones; }

    public String getCuponCodigo() { return cuponCodigo; }
    public void setCuponCodigo(String cuponCodigo) { this.cuponCodigo = cuponCodigo; }

    public String getGiftCardCodigo() { return giftCardCodigo; }
    public void setGiftCardCodigo(String v) { this.giftCardCodigo = v; }
    public Integer getGiftCardMonto() { return giftCardMonto; }
    public void setGiftCardMonto(Integer v) { this.giftCardMonto = v; }

    public String getMesaNombre() { return mesaNombre; }
    public void setMesaNombre(String v) { this.mesaNombre = v; }
    public String getClienteNombre() { return clienteNombre; }
    public void setClienteNombre(String v) { this.clienteNombre = v; }

    /**
     * Nombre del comprador para mostrar: el escrito en el pedido (invitado, autoservicio, Telegram) y, si no hay,
     * el de la cuenta. Null si no hay ninguno. Sin prefijo «get» para que no salga en el JSON de la entidad.
     */
    public String nombreComprador() {
        if (clienteNombre != null && !clienteNombre.isBlank()) return clienteNombre.trim();
        return usuarioFinal != null ? usuarioFinal.getNombre() : null;
    }
    /** Pedido web sin sesión: la cuenta se ligó solo por el correo, así que el negocio ve lo escrito en el pedido. */
    public boolean contactoEscritoPorInvitado() {
        return clienteNombre != null && !clienteNombre.isBlank() && OrigenPedido.ONLINE.codigo().equals(origen);
    }
    /**
     * El negocio no ve lo guardado en la cuenta: pedido web escrito sin sesión, o pedido no web sobre una cuenta de
     * invitado (ese teléfono pudo darse en otro negocio). Web sin nombre puede ser una compra con sesión.
     */
    public boolean ocultaContactoDeCuenta() {
        return contactoEscritoPorInvitado() || (!OrigenPedido.ONLINE.codigo().equals(origen)
            && usuarioFinal != null && usuarioFinal.esInvitadoSinLoginSocial());
    }
    /** Teléfono que puede ver el negocio. Sin prefijo «get» para que no salga en el JSON. */
    public String telefonoContacto() {
        if (ocultaContactoDeCuenta()) return clienteTel;
        return usuarioFinal != null ? usuarioFinal.getTelefono() : null;
    }
    public String getClienteTel() { return clienteTel; }
    public void setClienteTel(String v) { this.clienteTel = v; }
    public String getDireccionEntrega() { return direccionEntrega; }
    public void setDireccionEntrega(String v) { this.direccionEntrega = v; }
    public String getDestinoProvincia() { return destinoProvincia; }
    public void setDestinoProvincia(String v) { this.destinoProvincia = v; }
    public String getDestinoCanton() { return destinoCanton; }
    public void setDestinoCanton(String v) { this.destinoCanton = v; }
    public String getEnvioZona() { return envioZona; }
    public void setEnvioZona(String v) { this.envioZona = v; }
    public Integer getEnvioMontoZona() { return envioMontoZona; }
    public void setEnvioMontoZona(Integer v) { this.envioMontoZona = v; }
    public String getResolucionOperador() { return resolucionOperador; }
    public void setResolucionOperador(String v) { this.resolucionOperador = v; }
    public String getResolucionNota() { return resolucionNota; }
    public void setResolucionNota(String v) { this.resolucionNota = v; }
}
