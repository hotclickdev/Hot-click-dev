package com.hotclick.service.pos;

import com.hotclick.model.OrigenPedido;
import com.fasterxml.jackson.core.type.TypeReference;
import com.hotclick.exception.StockInsuficienteException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class PosQrPedidoFactory {

    private static final Logger log = LoggerFactory.getLogger(PosQrPedidoFactory.class);

    @Autowired private UsuarioRepository                  usuarioRepo;
    @Autowired private ClienteMostradorResolver           clienteMostradorResolver;
    @Autowired private BodegaRepository                   bodegaRepo;
    @Autowired private ProductoRepository                 productoRepo;
    @Autowired private PedidoRepository                   pedidoRepo;
    @Autowired private PosQrSesionRepository              posQrRepo;
    @Autowired private StockService                       stockService;
    @Autowired private TurnoCajaService                   turnoCajaService;
    @Autowired private TelegramNotificacionClienteService telegramNotificacionClienteService;
    @Autowired private PosQrSessionService                sessionService;
    @Autowired private VentaAvisoService                  ventaAvisoService;
    @Autowired private com.hotclick.controller.crm.CrmAccessGuard crmAccessGuard;
    @Autowired private PosQrStockReserva                  stockReserva;
    @Autowired(required = false) private PosSinpeOnvoService sinpeOnvo;

    public void crearPedidoPOS(PosQrSesion sesion, String metodoPago) {
        try {
            List<Map<String, Object>> items = leerItems(sesion);
            Empresa empresa = sesion.getEmpresa();
            Usuario cajero  = sesion.getUsuario();
            Usuario cliente = resolverCliente(sesion.getClienteId(), empresa == null ? null : empresa.getId());
            Bodega bodega   = resolverBodega(sesion.getBodegaId(), empresa.getId());

            // ALTO 2: la reserva propia se devuelve y se vuelve a validar con bloqueo. Si no alcanza, se cobró
            // sin poder entregar: no se crea pedido y la sesión queda marcada para reembolso.
            stockReserva.liberar(sesion, items);
            if (!hayStock(empresa == null ? null : empresa.getId(), items)) {
                marcarReembolsoPendiente(sesion);
                return;
            }

            Pedido pedido = armarPedido(sesion, metodoPago, empresa, cliente, bodega, cajero);
            TotalesQr totales = totalesCobrados(cargarItems(items, pedido, correoCajero(cajero)),
                sesion.getTotal(), sesion.getMontoImpuesto(), sesion.getToken());
            // M4: el IVA que se cobró en el QR (factura en régimen simplificado) queda en el pedido.
            pedido.setMontoImpuesto(totales.impuesto());
            pedido.setAplicaImpuesto(totales.impuesto() > 0);
            aplicarTotales(pedido, totales);

            Pedido saved = pedidoRepo.save(pedido);
            marcarPagado(sesion, saved);
            actualizarTurno(sesion, metodoPago, totales.totalPedido());

            log.info("[POS-QR] Venta {} registrada — método={} total={} cajero={} cliente={}",
                saved.getNumeroPedido(), metodoPago, totales.totalPedido(),
                idCajero(cajero), cliente.getId());
            telegramNotificacionClienteService.notificarVenta(empresa.getId(), saved.getNumeroPedido(),
                totales.totalPedido(), metodoPago, cliente.getNombre(), "POS");
            ventaAvisoService.avisarVentaConfirmada(saved);
        } catch (RuntimeException e) {
            log.error("[POS-QR] Error creando pedido POS: {}", e.getMessage(), e);
            throw e;
        } catch (Exception e) {
            log.error("[POS-QR] Error creando pedido POS: {}", e.getMessage(), e);
            throw new IllegalStateException("Error al registrar la venta: " + e.getMessage(), e);
        }
    }

    private List<Map<String, Object>> leerItems(PosQrSesion sesion) throws Exception {
        return sessionService.getMapper().readValue(sesion.getItemsJson(), new TypeReference<>() {});
    }

    /**
     * El cobro ya se hizo, así que no se falla: si el cliente ya no es de la cartera del negocio (o no existe)
     * la venta queda a nombre del cliente de mostrador y nunca se cuelga de un cliente ajeno.
     */
    Usuario resolverCliente(Long clienteId, Long empresaId) {
        if (clienteId == null || Constants.ID_USUARIO_MOSTRADOR.equals(clienteId)) {
            return clienteMostradorResolver.mostrador();
        }
        Usuario cliente = usuarioRepo.findById(clienteId).orElse(null);
        if (cliente == null || !crmAccessGuard.clientePerteneceAEmpresa(cliente, empresaId)) {
            log.warn("[POS-QR] Cliente fuera de la cartera del negocio; la venta usa mostrador (empresa={})", empresaId);
            return clienteMostradorResolver.mostrador();
        }
        return cliente;
    }

    Bodega resolverBodega(Long bodegaId, Long empresaId) {
        if (bodegaId != null) {
            // MEDIO-2 (#428): inexistente y ajena dan el mismo 404 de texto fijo (antes: 404 con id vs 400).
            return PosProductoDeEmpresa.ocultandoExistenciaBodega(
                bodegaRepo.findById(bodegaId).orElse(null), bodegaId, empresaId);
        }
        return bodegaRepo.findByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO).stream().findFirst()
            .orElseThrow(() -> new IllegalStateException("No hay bodega configurada"));
    }

    private Pedido armarPedido(PosQrSesion sesion, String metodoPago,
                               Empresa empresa, Usuario cliente, Bodega bodega, Usuario cajero) {
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido(Constants.generarNumeroPedido("POS-QR-"));
        pedido.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        pedido.setUsuarioFinal(cliente);
        pedido.setBodega(bodega);
        pedido.setEmpresa(empresa);
        pedido.setOrigen(OrigenPedido.POS.codigo());
        pedido.setEstadoPedido("ENTREGADO");
        com.hotclick.service.pedido.PedidoFechaEntrega.registrarSiEntregado(pedido);
        pedido.setMetodoEnvio("RETIRO");
        pedido.setMetodoPago(metodoPago);
        pedido.setCostoEnvio(0);
        pedido.setDescuentoTotal(0);
        pedido.setAplicaImpuesto(false);
        pedido.setMontoImpuesto(0);
        pedido.setEstado(Constants.ESTADO_ACTIVO);
        pedido.setNotas(notaConCajero(sesion.getNotas(), cajero));
        if (sesion.isFacturaElectronica() && sesion.getReceptorFacturaIdentificacion() != null) {
            pedido.setReceptorFactura(sesion.getReceptorFacturaTipo(), sesion.getReceptorFacturaIdentificacion(),
                sesion.getReceptorFacturaNombre(), sesion.getReceptorFacturaCorreo());
        }
        // P-04: SINPE POS cobrado por ONVO con llave de prueba queda fuera de facturación, métricas y wallet.
        if (sinpeOnvo != null && sinpeOnvo.esCobroDePrueba(sesion)) pedido.setEsPrueba(true);
        return pedido;
    }

    static String notaConCajero(String notas, Usuario cajero) {
        String cajeroTxt = "Cajero: " + nombreCajero(cajero);
        if (notas == null || notas.isBlank()) return cajeroTxt;
        return notas.trim() + " · " + cajeroTxt;
    }

    static String nombreCajero(Usuario cajero) {
        if (cajero == null) return "POS";
        if (cajero.getNombre() != null && !cajero.getNombre().isBlank()) return cajero.getNombre();
        if (cajero.getCorreo() != null && !cajero.getCorreo().isBlank()) return cajero.getCorreo();
        return "POS";
    }

    static String correoCajero(Usuario cajero) {
        if (cajero == null) return "pos@hotclick.local";
        if (cajero.getCorreo() != null && !cajero.getCorreo().isBlank()) return cajero.getCorreo();
        return "pos@hotclick.local";
    }

    static Long idCajero(Usuario cajero) {
        return cajero != null ? cajero.getId() : null;
    }

    private TotalesQr cargarItems(List<Map<String, Object>> items, Pedido pedido, String correo) {
        int subtotal = 0;
        int costoTotal = 0;
        List<PedidoItem> pedidoItems = new ArrayList<>();
        for (Map<String, Object> itemMap : items) {
            PedidoItem linea = lineaDeItem(itemMap, pedido, correo);
            pedidoItems.add(linea);
            subtotal   += linea.getSubtotalItem();
            costoTotal += linea.getCostoUnitarioMomento() * linea.getCantidad();
        }
        pedido.setItems(pedidoItems);
        return new TotalesQr(subtotal, costoTotal);
    }

    private PedidoItem lineaDeItem(Map<String, Object> itemMap, Pedido pedido, String correo) {
        Long productoId = PosQrSessionService.productoIdDe(itemMap);
        int cantidad    = PosQrSessionService.cantidadDe(itemMap);

        // MEDIO-2/BAJO-1 (#428): 404 de texto fijo (sin id) igual para inexistente y ajeno; dueño validado antes del lock.
        Producto producto = PosProductoDeEmpresa.bloqueandoSoloSiEsDelNegocio(
            productoRepo, productoId, pedido.getEmpresa().getId());
        // MEDIO 4: se registra el precio que se cobró (snapshot de la sesión), no el precio actual del producto.
        int precio = precioCobrado(itemMap, productoId);
        if (producto.getStockDisponible() < cantidad) {
            throw new StockInsuficienteException(producto.getNombreProducto(),
                producto.getStockDisponible(), cantidad);
        }
        stockService.descontarPorVentaPOS(producto, cantidad, pedido.getNumeroPedido(), correo);

        PedidoItem pi = new PedidoItem();
        pi.setPedido(pedido);
        pi.setProducto(producto);
        pi.setCantidad(cantidad);
        pi.setPrecioUnitarioMomento(precio);
        pi.setCostoUnitarioMomento(producto.getPrecioCompra());
        pi.setSubtotalItem(precio * cantidad);
        pi.setUtilidadItem((precio - producto.getPrecioCompra()) * cantidad);
        pi.setDescuentoAplicado(0);
        pi.setEstado(Constants.ESTADO_ACTIVO);
        return pi;
    }

    /** Precio unitario guardado al crear la sesión; sin él no se sabe qué se cobró (fail-closed). */
    static int precioCobrado(Map<String, Object> itemMap, Long productoId) {
        Object raw = itemMap.get("precioUnitario");
        if (raw instanceof Number n && n.longValue() >= 0 && n.longValue() <= Integer.MAX_VALUE) return n.intValue();
        throw new IllegalStateException("Sesión POS sin precio cobrado para el producto " + productoId);
    }

    /** MEDIO 4: el total del pedido es lo cobrado (total de la sesión); si las líneas no cuadran, alerta. */
    static TotalesQr totalesCobrados(TotalesQr lineas, Integer totalSesion, String token) {
        return totalesCobrados(lineas, totalSesion, 0, token);
    }

    /** @param impuesto IVA incluido en {@code totalSesion} (M4); el subtotal del pedido es lo cobrado sin IVA. */
    static TotalesQr totalesCobrados(TotalesQr lineas, Integer totalSesion, int impuesto, String token) {
        if (totalSesion == null) throw new IllegalStateException("Sesión POS sin total cobrado");
        if (lineas.subtotal() + impuesto != totalSesion) {
            log.error("[ALERTA-PAGO] POS QR {}: líneas suman {} (+IVA {}) y se cobró {}; el pedido registra lo cobrado",
                PosQrVentaService.mascararToken(token), lineas.subtotal(), impuesto, totalSesion);
        }
        return new TotalesQr(totalSesion - impuesto, lineas.costoTotal(), impuesto);
    }

    private void aplicarTotales(Pedido pedido, TotalesQr totales) {
        int utilidad = totales.subtotal() - totales.costoTotal(); // el IVA no es utilidad
        pedido.setSubtotal(totales.subtotal());
        pedido.setTotalPedido(totales.totalPedido());
        pedido.setCostoTotalProductos(totales.costoTotal());
        pedido.setUtilidadBruta(utilidad);
        pedido.setMargenGananciaPedido(
            totales.costoTotal() > 0
                ? BigDecimal.valueOf(utilidad * 100.0 / totales.costoTotal()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO);
    }

    /** ALTO 2: revalida con bloqueo en lote (mismo orden de ids que la reserva) contra el stock disponible. */
    private boolean hayStock(Long empresaId, List<Map<String, Object>> items) {
        Map<Long, Integer> pedidas = PosQrStockReserva.cantidadesPorProducto(items);
        Map<Long, Producto> productos = stockReserva.bloquear(empresaId, pedidas.keySet());
        return pedidas.entrySet().stream().allMatch(e -> {
            Producto p = productos.get(e.getKey());
            return p != null && p.getStockDisponible() >= e.getValue();
        });
    }

    private void marcarPagado(PosQrSesion sesion, Pedido saved) {
        sesion.setEstado("PAGADO");
        sesion.limpiarReceptorFactura(); // ya quedó copiado al pedido
        sesion.setFechaPago(LocalDateTime.now(Constants.ZONA_CR));
        sesion.setPedidoId(saved.getId());
        posQrRepo.save(sesion);
    }

    private void actualizarTurno(PosQrSesion sesion, String metodoPago, int totalPedido) {
        if (sesion.getTurno() == null) return;
        try {
            turnoCajaService.actualizarTotales(sesion.getTurno().getId(), metodoPago, totalPedido);
        } catch (Exception e) {
            log.warn("[POS-QR] No se pudo actualizar turno: {}", e.getMessage());
        }
    }

    record TotalesQr(int subtotal, int costoTotal, int impuesto) {
        TotalesQr(int subtotal, int costoTotal) { this(subtotal, costoTotal, 0); }
        int totalPedido() { return subtotal + impuesto; }
    }

    private void marcarReembolsoPendiente(PosQrSesion sesion) {
        sesion.setEstado(PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE);
        sesion.setReembolsoPendiente(true);
        sesion.setFechaPago(LocalDateTime.now(Constants.ZONA_CR));
        if (sesion.getId() != null) posQrRepo.marcarReembolsoPendiente(sesion.getId(), sesion.getFechaPago());
        log.error("[ALERTA-PAGO] POS QR {} cobrado sin stock para entregar: sin pedido, REEMBOLSO PENDIENTE",
            PosQrVentaService.mascararToken(sesion.getToken()));
    }
}
