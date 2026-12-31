package com.hotclick.service.pos;

import com.hotclick.model.OrigenPedido;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PosVentaDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.service.producto.BodegaTenantGuard;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.utils.Constants;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PosVentaService {

    private static final Logger log = LoggerFactory.getLogger(PosVentaService.class);

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private BodegaTenantGuard bodegaTenantGuard;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private StockService stockService;
    @Autowired private TurnoCajaService turnoCajaService;
    @Autowired private CacheManager cacheManager;
    @Autowired private TelegramNotificacionClienteService telegramNotificacionClienteService;
    @Autowired private VentaAvisoService ventaAvisoService;
    @Autowired private CompanyScope companyScope;
    @Autowired private PropietarioGuard propietarioGuard;
    @Autowired private com.hotclick.controller.crm.CrmAccessGuard crmAccessGuard;
    @Autowired private ClienteMostradorResolver clienteMostradorResolver;
    @Autowired private com.hotclick.repository.PosVentaTurnoRepository ventaTurnoRepository;
    @Autowired private com.hotclick.security.VisibilidadEmpleado visibilidadEmpleado;

    /**
     * Tope de líneas por venta POS: alias de la constante compartida
     * {@link PaymentCheckoutRequest#MAX_ITEMS} (alineada con SelfCheckoutService.MAX_LINEAS_POR_PEDIDO).
     */
    public static final int MAX_LINEAS_POS = PaymentCheckoutRequest.MAX_ITEMS;
    public static final String MENSAJE_MAX_LINEAS_POS =
        "El pedido no puede tener más de " + MAX_LINEAS_POS + " productos distintos";

    @Transactional
    public Pedido crearVenta(PosVentaDTO dto, Long usuarioId, Long empresaId, String correo) {
        // Tope y cantidades se validan ANTES de leer la base (fail-fast, sin consultas con 51+ líneas).
        exigirCantidadesValidas(dto);
        exigirMetodoPagoPresente(dto.getMetodoPago());
        Usuario cliente = resolverCliente(dto.getClienteId(), empresaId);
        Empresa empresa = empresaRepository.findById(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada"));
        Bodega bodega = resolverBodega(dto.getBodegaId(), empresaId);
        TurnoCaja turno = exigirTurnoAbierto(usuarioId, empresaId);

        Pedido pedido = armarPedido(dto, cliente, bodega, empresa);
        TotalesPos totales = cargarItemsYStock(dto, pedido, correo);
        // F2-04: en efectivo, lo recibido (si viene) alcanza para el total; si no, la transacción se revierte entera.
        PosEntradas.montoRecibidoEfectivo(dto.getMontoRecibido(), totales.totalPedido());
        aplicarTotales(pedido, totales);

        Pedido saved = pedidoRepository.save(pedido);
        Hibernate.initialize(saved.getItems());
        evictDashboard(empresaId);
        // C-05: dentro de la transacción; si falla, la venta no queda sin turno.
        // Si el turno se cerró mientras se cobraba, la venta se revierte entera.
        if (turnoCajaService.actualizarTotales(turno.getId(), saved.getMetodoPago(), totales.totalPedido())) {
            throw new com.hotclick.exception.TurnoCajaRequeridoException(com.hotclick.exception.TurnoCajaRequeridoException.MSG_SIN_TURNO);
        }
        // A3: la venta queda ligada a su turno para decidir quién la puede anular.
        ventaTurnoRepository.save(new com.hotclick.model.PosVentaTurno(saved.getId(), turno.getId()));
        telegramNotificacionClienteService.notificarVenta(empresaId, saved.getNumeroPedido(),
            totales.totalPedido(), saved.getMetodoPago(), cliente.getNombre(), "POS");
        ventaAvisoService.avisarVentaConfirmada(saved);
        log.info("[POS] Venta {} creada por usuario {} — total ₡{}", saved.getNumeroPedido(), usuarioId, totales.totalPedido());
        return saved;
    }

    /**
     * NP-12: antes devolvía las entidades y Jackson tocaba relaciones LAZY fuera de la transacción → 500.
     * Ahora arma solo lo que muestra el historial, dentro de una transacción de lectura y con una sola consulta.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> historial(Long empresaId) {
        return pedidoRepository.findByEmpresaIdAndOrigenOrderByFechaPedidoDesc(empresaId, "POS").stream()
            .map(PosVentaService::aFilaHistorial).toList();
    }

    /**
     * Ítem 7 (producto 565): un producto eliminado (estado ≠ activo) no se vende en caja.
     * NP-11: un personalizado «a cotizar» no tiene precio (el sistema lo guarda en ₡1): no se vende por POS.
     */
    public static void exigirVendiblePorPos(Producto producto) {
        if (producto.getEstado() == null || producto.getEstado() != Constants.ESTADO_ACTIVO) {
            throw new IllegalStateException("«" + producto.getNombreProducto() + "» fue eliminado y no se puede vender.");
        }
        if (Boolean.TRUE.equals(producto.getEsPersonalizado())
                && "COTIZACION".equalsIgnoreCase(producto.getModoPrecioPersonalizado())) {
            throw new IllegalStateException("«" + producto.getNombreProducto()
                + "» es a cotizar: no tiene precio para cobrarlo en caja. Ponele un precio fijo o vendelo como encargo.");
        }
    }

    /**
     * Fail-closed (#221): la venta directa de caja nace ENTREGADO, así que solo admite cobros en mano
     * (EFECTIVO). SINPE (G1: solo se confirma por pasarela), tarjeta y cualquier otra van por el QR del POS.
     */
    static final String MSG_METODO_REQUERIDO = "Indicá el método de pago de la venta (en caja directa: EFECTIVO).";

    /** N-057: sin método de pago la venta se rechaza (400); antes se registraba como EFECTIVO en silencio. */
    static void exigirMetodoPagoPresente(String metodoPago) {
        if (metodoPago == null || metodoPago.isBlank()) {
            throw new IllegalArgumentException(MSG_METODO_REQUERIDO);
        }
    }

    static void exigirMetodoSinPasarela(String metodoPago) {
        if (!com.hotclick.service.VentaService.esMetodoSinPasarela(metodoPago)) {
            throw new IllegalArgumentException("En caja directa solo se registra EFECTIVO; "
                + "para tarjeta o SINPE generá el QR de cobro");
        }
    }

    static java.util.Map<String, Object> aFilaHistorial(Pedido p) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("numeroPedido", p.getNumeroPedido());
        m.put("fechaPedido", p.getFechaPedido());
        m.put("metodoPago", p.getMetodoPago());
        m.put("totalPedido", p.getTotalPedido());
        m.put("descuentoTotal", p.getDescuentoTotal());
        m.put("usuarioFinal", p.getUsuarioFinal() != null
            ? java.util.Map.of("nombre", java.util.Objects.toString(p.getUsuarioFinal().getNombre(), "")) : null);
        List<java.util.Map<String, Object>> items = new ArrayList<>();
        for (PedidoItem i : p.getItems() != null ? p.getItems() : List.<PedidoItem>of()) {
            java.util.Map<String, Object> it = new java.util.LinkedHashMap<>();
            it.put("producto", i.getProducto() != null
                ? java.util.Map.of("nombreProducto", java.util.Objects.toString(i.getProducto().getNombreProducto(), "")) : null);
            it.put("cantidad", i.getCantidad());
            it.put("subtotalItem", i.getSubtotalItem());
            items.add(it);
        }
        m.put("items", items);
        return m;
    }

    /**
     * F2-07: solo un cliente de la cartera del negocio (compró ahí o el negocio lo registró). Inexistente y de otro
     * negocio responden igual (404, texto fijo) para no revelar qué ids existen.
     */
    private Usuario resolverCliente(Long clienteId, Long empresaId) {
        if (clienteId == null || Constants.ID_USUARIO_MOSTRADOR.equals(clienteId)) {
            return clienteMostradorResolver.mostrador();
        }
        Usuario cliente = usuarioRepository.findById(clienteId).orElse(null);
        if (cliente == null || !crmAccessGuard.clientePerteneceAEmpresa(cliente, empresaId)) {
            throw new RecursoNoEncontradoException("Cliente no encontrado");
        }
        return cliente;
    }

    private Bodega resolverBodega(Long bodegaId, Long empresaId) {
        Bodega bodega = bodegaId != null
            ? bodegaTenantGuard.exigirDeLaEmpresa(bodegaId, empresaId)
            : bodegaRepository.findByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("No hay bodega configurada"));
        Long empresaBodega = bodega.getEmpresaId();
        if (empresaBodega == null || !empresaBodega.equals(empresaId)) {
            throw new IllegalArgumentException("La bodega no pertenece a este negocio");
        }
        return bodega;
    }

    private Pedido armarPedido(PosVentaDTO dto, Usuario cliente, Bodega bodega, Empresa empresa) {
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido(Constants.generarNumeroPedido("POS-"));
        pedido.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        pedido.setUsuarioFinal(cliente);
        pedido.setBodega(bodega);
        pedido.setEmpresa(empresa);
        pedido.setOrigen(OrigenPedido.POS.codigo());
        pedido.setEstadoPedido("ENTREGADO");
        com.hotclick.service.pedido.PedidoFechaEntrega.registrarSiEntregado(pedido);
        pedido.setMetodoEnvio("RETIRO");
        String metodoPago = com.hotclick.service.VentaService.normalizarMetodo(dto.getMetodoPago());
        exigirMetodoSinPasarela(metodoPago);
        pedido.setMetodoPago(metodoPago);
        pedido.setCostoEnvio(0);
        pedido.setDescuentoTotal(resolverDescuento(dto.getDescuentoGlobal(), empresa.getId()));
        pedido.setAplicaImpuesto(false);
        pedido.setMontoImpuesto(0);
        pedido.setEstado(Constants.ESTADO_ACTIVO);
        if (dto.getNotas() != null) pedido.setNotas(dto.getNotas());
        // Datos del receptor solo con factura electrónica: sin factura no se guarda nada de más.
        if (dto.isFacturaElectronica() && dto.getReceptorFactura() != null) {
            ReceptorFactura r = ReceptorFactura.validar(dto.getReceptorFactura());
            pedido.setReceptorFactura(r.tipo(), r.identificacion(), r.nombre(), r.correo());
        }
        return pedido;
    }

    private TotalesPos cargarItemsYStock(PosVentaDTO dto, Pedido pedido, String correo) {
        int subtotal = 0;
        int costoTotal = 0;
        List<PedidoItem> items = new ArrayList<>();
        List<com.hotclick.service.hacienda.CalculadoraIva.Linea> lineasIva = new ArrayList<>();
        PosProductoDeEmpresa.bloquearEnOrdenDeId(productoRepository,
            dto.getItems().stream().map(PosVentaDTO.Item::getProductoId).toList(), pedido.getEmpresa().getId());
        for (PosVentaDTO.Item itemDto : dto.getItems()) {
            // BAJO-1 (#428): dueño validado sin lock; recién después SELECT … FOR UPDATE.
            Producto producto = PosProductoDeEmpresa.bloqueandoSoloSiEsDelNegocio(
                productoRepository, itemDto.getProductoId(), pedido.getEmpresa().getId());
            exigirVendiblePorPos(producto);
            int cantidad = cantidadValida(itemDto.getCantidad());
            // Precio siempre del catálogo — no confiar en el body del cliente.
            Integer precioObj = producto.getPrecioEfectivo();
            if (precioObj == null) {
                throw new IllegalStateException("Producto sin precio de venta: " + itemDto.getProductoId());
            }
            int precio = precioObj;
            int costo = producto.getPrecioCompra() != null ? producto.getPrecioCompra() : 0;
            int disponible = producto.getStockDisponible();
            if (disponible < cantidad) {
                throw new IllegalArgumentException(
                    "Stock insuficiente para '" + producto.getNombreProducto() + "'."
                    + detalleDisponible(pedido.getEmpresa().getId(), disponible));
            }
            stockService.descontarPorVentaPOS(producto, cantidad, pedido.getNumeroPedido(), correo);
            items.add(itemDeVenta(pedido, producto, cantidad, precio, costo));
            subtotal += precio * cantidad;
            costoTotal += costo * cantidad;
            lineasIva.add(new com.hotclick.service.hacienda.CalculadoraIva.Linea(precio, cantidad, producto.getPorcentajeIva()));
        }
        pedido.setItems(items);
        // M4: en régimen simplificado la factura suma el IVA; el tiquete cobra el precio tal cual.
        // F2-05: el descuento no puede pasar del subtotal (antes se recortaba en silencio y dejaba la venta en ₡0).
        int descuento = Math.max(0, pedido.getDescuentoTotal());
        PosEntradas.descuentoContraSubtotal(descuento, subtotal);
        pedido.setDescuentoTotal(descuento);
        // IVA sobre el neto después del descuento de caja, igual que el XML.
        int impuesto = com.hotclick.service.hacienda.MontoExacto.aInt(com.hotclick.service.hacienda.CalculadoraIva.ivaACobrar(
            pedido.getEmpresa(), dto.isFacturaElectronica(), lineasIva, descuento));
        pedido.setMontoImpuesto(impuesto);
        pedido.setAplicaImpuesto(impuesto > 0);
        return new TotalesPos(subtotal, costoTotal, descuento, impuesto);
    }

    /** La cantidad no se le dice a quien el dueño le ocultó las existencias. */
    private String detalleDisponible(Long empresaId, int disponible) {
        // Null solo en las pruebas unitarias que arman el servicio a mano.
        boolean oculto = visibilidadEmpleado != null
            && visibilidadEmpleado.oculta(empresaId, com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS);
        return oculto ? "" : " Disponible: " + disponible;
    }

    /** Descuento manual solo con permiso pos.descuento (o ADMIN_IT). */
    /**
     * M4: total que verá la caja antes de cobrar. Misma regla que {@link #crearVenta}
     * (precio de catálogo, descuento topado, IVA de {@code CalculadoraIva} sobre el neto),
     * sin bloquear stock ni guardar nada: lo que muestra StepCobro es lo que se va a cobrar.
     */
    @Transactional(readOnly = true)
    public java.util.Map<String, Object> cotizarCobro(PosVentaDTO dto, Long empresaId) {
        exigirCantidadesValidas(dto);
        Empresa empresa = empresaRepository.findById(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada"));
        long subtotal = 0;
        List<com.hotclick.service.hacienda.CalculadoraIva.Linea> lineasIva = new ArrayList<>();
        // Una sola consulta para todos los ítems del carrito.
        Map<Long, Producto> productos = productoRepository.findAllById(
                dto.getItems().stream().map(PosVentaDTO.Item::getProductoId).collect(Collectors.toList()))
            .stream()
            .collect(Collectors.toMap(Producto::getId, Function.identity(), (a, b) -> a));
        for (PosVentaDTO.Item itemDto : dto.getItems()) {
            // L2 (#406): inexistente y de otro negocio dan exactamente la misma respuesta (404, texto fijo).
            Producto producto = PosProductoDeEmpresa.ocultandoExistencia(
                productos.get(itemDto.getProductoId()), itemDto.getProductoId(), empresaId);
            exigirVendiblePorPos(producto);
            int cantidad = cantidadValida(itemDto.getCantidad());
            Integer precio = producto.getPrecioEfectivo();
            if (precio == null) {
                throw new IllegalStateException("Producto sin precio de venta: " + itemDto.getProductoId());
            }
            subtotal += (long) precio * cantidad;
            lineasIva.add(new com.hotclick.service.hacienda.CalculadoraIva.Linea(precio, cantidad, producto.getPorcentajeIva()));
        }
        long descuento = resolverDescuento(dto.getDescuentoGlobal(), empresaId);
        PosEntradas.descuentoContraSubtotal((int) Math.min(descuento, Integer.MAX_VALUE), subtotal);
        long impuesto = com.hotclick.service.hacienda.CalculadoraIva.ivaACobrar(
            empresa, dto.isFacturaElectronica(), lineasIva, descuento);
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("subtotal", subtotal);
        m.put("descuento", descuento);
        m.put("impuesto", impuesto);
        m.put("total", subtotal - descuento + impuesto);
        return m;
    }

    private int resolverDescuento(Integer solicitado, Long empresaId) {
        if (PosEntradas.descuento(solicitado) == 0) {
            return 0;
        }
        if (!puedeAplicarDescuento(empresaId)) {
            throw new SecurityException("Sin permiso para aplicar descuento en caja");
        }
        return solicitado;
    }

    /**
     * Permiso {@code pos.descuento}, ADMIN de plataforma o el PROPIETARIO del negocio de la venta (H-45): el JWT lleva rol
     * EMPRENDEDOR para todo el equipo, así que el rol no distingue al dueño y se mira la membresía. ADMIN de equipo,
     * EDITOR y CAJERO siguen necesitando el permiso; soporte cuenta como dueño solo en modo escritura.
     */
    private boolean puedeAplicarDescuento(Long empresaId) {
        if (companyScope.hasAuthority("pos.descuento") || companyScope.isAdminIT()
                || propietarioGuard.esSoporteConEscritura(empresaId)) {
            return true;
        }
        return empresaId != null && !companyScope.isImpersonating()
            && propietarioGuard.esPropietario(companyScope.getCurrentUser(), empresaId);
    }

    private PedidoItem itemDeVenta(Pedido pedido, Producto producto, int cantidad, int precio, int costo) {
        PedidoItem item = new PedidoItem();
        item.setPedido(pedido);
        item.setProducto(producto);
        item.setCantidad(cantidad);
        item.setPrecioUnitarioMomento(precio);
        item.setCostoUnitarioMomento(costo);
        item.setSubtotalItem(precio * cantidad);
        item.setUtilidadItem((precio - costo) * cantidad);
        item.setDescuentoAplicado(0);
        item.setEstado(Constants.ESTADO_ACTIVO);
        return item;
    }

    private void aplicarTotales(Pedido pedido, TotalesPos totales) {
        pedido.setSubtotal(totales.subtotal());
        pedido.setTotalPedido(totales.totalPedido());
        pedido.setCostoTotalProductos(totales.costoTotal());
        pedido.setUtilidadBruta(totales.utilidadBruta());
        pedido.setMargenGananciaPedido(totales.margen());
    }

    static final int CANTIDAD_MAXIMA_POS = 999;

    /** C-01: cantidad 1..999 (mismo rango que el QR). Null = 1 por compatibilidad. */
    static int cantidadValida(Integer solicitada) {
        int cantidad = solicitada != null ? solicitada : 1;
        if (cantidad < 1 || cantidad > CANTIDAD_MAXIMA_POS) {
            throw new IllegalArgumentException("La cantidad de cada producto tiene que estar entre 1 y "
                + CANTIDAD_MAXIMA_POS + ". Revisá el carrito.");
        }
        return cantidad;
    }

    /** Valida todo el carrito antes de tocar stock o totales. */
    private static void exigirCantidadesValidas(PosVentaDTO dto) {
        if (dto.getItems() == null || dto.getItems().isEmpty()) {
            throw new IllegalArgumentException("La venta no tiene productos.");
        }
        // Mismo tope (50) que PaymentCheckoutRequest, StorefrontPedidoDTO, ManualPedidoDTO y SelfCheckoutService.
        if (dto.getItems().size() > MAX_LINEAS_POS) {
            throw new IllegalArgumentException(MENSAJE_MAX_LINEAS_POS);
        }
        for (PosVentaDTO.Item item : dto.getItems()) {
            if (item == null) throw new IllegalArgumentException("La venta tiene un producto vacío.");
            cantidadValida(item.getCantidad());
        }
    }

    /** C-05 (fail-closed): sin turno ABIERTO del cajero en este negocio no se vende en caja. */
    private TurnoCaja exigirTurnoAbierto(Long usuarioId, Long empresaId) {
        TurnoCaja turno = usuarioId == null ? null
            : turnoCajaService.getTurnoActivo(usuarioId, empresaId).orElse(null);
        if (turno == null || turno.getId() == null) {
            throw new com.hotclick.exception.TurnoCajaRequeridoException(com.hotclick.exception.TurnoCajaRequeridoException.MSG_SIN_TURNO);
        }
        Long empresaTurno = turno.getEmpresa() != null ? turno.getEmpresa().getId() : null;
        if (empresaTurno == null || !empresaTurno.equals(empresaId)) {
            throw new com.hotclick.exception.TurnoCajaRequeridoException(com.hotclick.exception.TurnoCajaRequeridoException.MSG_TURNO_OTRO_NEGOCIO);
        }
        return turno;
    }

    @SuppressWarnings("null")
    private void evictDashboard(Long empresaId) {
        Cache c = cacheManager.getCache("dashboard-metricas");
        if (c == null) return;
        if (empresaId != null) {
            c.evict(empresaId.toString());
        } else {
            c.evict("global");
        }
    }

    private record TotalesPos(int subtotal, int costoTotal, int descuento, int impuesto) {
        int totalPedido() { return subtotal - descuento + impuesto; }
        /** El IVA cobrado es de Hacienda, no utilidad. */
        int utilidadBruta() { return subtotal - descuento - costoTotal; }
        BigDecimal margen() {
            if (costoTotal <= 0) return BigDecimal.ZERO;
            return BigDecimal.valueOf(utilidadBruta() * 100.0 / costoTotal)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        }
    }
}
