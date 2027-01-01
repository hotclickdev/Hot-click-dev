package com.hotclick.service.payment;

import com.hotclick.service.hacienda.MontoExacto;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutResponse;
import com.hotclick.model.Bodega;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Crea los subpedidos de un checkout: uno por paquete (bodega de origen), todos bajo el mismo
 * {@code grupoPago}. Lo usan el cobro con pasarela y el de SINPE.
 */
@Service
public class CheckoutGrupoFactory {

    private final CheckoutValidator checkoutValidator;
    private final CheckoutPaquetesPlanner planner;
    private final OrderPricingService orderPricingService;
    private final CheckoutOrderFactory checkoutOrderFactory;

    public CheckoutGrupoFactory(CheckoutValidator checkoutValidator, CheckoutPaquetesPlanner planner,
                                OrderPricingService orderPricingService, CheckoutOrderFactory checkoutOrderFactory) {
        this.checkoutValidator = checkoutValidator;
        this.planner = planner;
        this.orderPricingService = orderPricingService;
        this.checkoutOrderFactory = checkoutOrderFactory;
    }

    public record Subpedido(Pedido pedido, OrderPricingResult pricing) {}

    public record Grupo(List<Subpedido> subpedidos, int totalCobro) {
        public Pedido principal() { return subpedidos.get(0).pedido(); }
        public List<Pedido> pedidos() { return subpedidos.stream().map(Subpedido::pedido).toList(); }
    }

    /**
     * CMP-4: la {@code bodegaId} del body tiene que ser de un negocio que vende algo del carrito.
     * Si no se mandó, o la bodega no tiene negocio, no se exige. P-08: la id 1 ya no es excepción.
     */
    static void exigirBodegaDeLaTienda(PaymentCheckoutRequest req, java.util.Map<Long, com.hotclick.model.Producto> productos,
                                       Bodega bodega) {
        if (req.getBodegaId() == null || bodega == null || bodega.getEmpresa() == null || productos == null || productos.isEmpty()) return;
        Long empresaBodega = bodega.getEmpresa().getId();
        boolean coincide = productos.values().stream()
            .anyMatch(p -> empresaBodega.equals(empresaDe(p)));
        if (!coincide) throw new IllegalArgumentException("La bodega elegida no es de la tienda de estos productos.");
    }

    /** E2E-CMP-01: empresas que venden los productos del paquete; un ítem sin empresa aporta null (se rechaza). */
    static java.util.Set<Long> empresasVendedoras(CheckoutPaquetesPlanner.Paquete paquete,
                                                  java.util.Map<Long, com.hotclick.model.Producto> productos) {
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if (productos == null) return ids;
        for (PaymentCheckoutRequest.ItemDTO item : paquete.items()) {
            com.hotclick.model.Producto p = productos.get(item.getProductoId());
            ids.add(p != null ? empresaDe(p) : null);
        }
        return ids;
    }

    private static Long empresaDe(com.hotclick.model.Producto p) {
        if (p.getEmpresa() != null) return p.getEmpresa().getId();
        return p.getBodega() != null && p.getBodega().getEmpresa() != null ? p.getBodega().getEmpresa().getId() : null;
    }

    public Grupo crear(PaymentCheckoutRequest req, StockReservationResult reservation, Bodega bodegaDefault,
                       String provider, Usuario usuario, String estadoInicial) {
        exigirBodegaDeLaTienda(req, reservation.productosMap(), bodegaDefault);
        List<CheckoutPaquetesPlanner.Paquete> paquetes =
            planner.planificar(req, reservation.productosMap(), bodegaDefault);
        for (CheckoutPaquetesPlanner.Paquete paquete : paquetes) {
            checkoutValidator.assertBodegaTenant(paquete.bodega(), paquete.bodega() != null ? paquete.bodega().getId() : null,
                empresasVendedoras(paquete, reservation.productosMap()));
            checkoutValidator.validarRetiroPaquete(paquete.metodoEnvio(), paquete.bodega());
        }

        String grupoPago = "GP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        int totalCobro = 0;
        List<Subpedido> subpedidos = new ArrayList<>();
        int[] envios = enviosPorNegocio(paquetes);
        com.hotclick.service.envio.DestinoEnvio.Destino destino =
            com.hotclick.service.envio.DestinoEnvio.resolver(req.getProvincia(), req.getCanton());
        for (int i = 0; i < paquetes.size(); i++) {
            CheckoutPaquetesPlanner.Paquete paquete = paquetes.get(i);
            OrderPricingResult pricing = orderPricingService.calcularPaquete(
                req, paquete.bodega(), paquete.subtotal(), paquete.metodoEnvio(), paquete.lineasIva(), envios[i]);
            Pedido pedido = checkoutOrderFactory.crearSubpedido(pricing, paquete.subtotal(), paquete.costoTotal(),
                provider, usuario, paquete.bodega(), paquete.metodoEnvio(), paquete.notas(), grupoPago, estadoInicial);
            checkoutOrderFactory.aplicarDestino(pedido, req.getDireccionEntrega(), destino,
                costoEnvioPaquete(paquete));
            // ALTO-01: reserveForCheckout ya reservó estas unidades; el pedido queda dueño de esa reserva.
            pedido.setStockReservadoEn(java.time.LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR));
            // Invitado: la cuenta se llama «Invitado», el nombre que escribió va en el pedido (con sesión llega null).
            pedido.setClienteNombre(req.getGuestName());
            String tel = req.getGuestName() != null ? req.getGuestPhone() : null;
            pedido.setClienteTel(tel != null && tel.length() > 30 ? tel.substring(0, 30) : tel);
            checkoutOrderFactory.addItemSnapshots(pedido, paquete.items(), reservation.productosMap());
            subpedidos.add(new Subpedido(pedido, pricing));
            totalCobro = MontoExacto.aInt((long) totalCobro + pricing.total());
        }
        return new Grupo(subpedidos, totalCobro);
    }

    /**
     * A-2: el envío se cobra por negocio (empresa), no por bodega. Si un negocio despacha desde varias bodegas,
     * paga un solo envío: el más caro de sus paquetes, cargado al primero; los demás van en ₡0. Así el total,
     * el cobro ONVO (suma del grupo) y la billetera (cada subpedido acredita a su empresa) cuadran.
     * Un paquete sin empresa se trata solo (clave por bodega).
     */
    int[] enviosPorNegocio(List<CheckoutPaquetesPlanner.Paquete> paquetes) {
        int[] envios = new int[paquetes.size()];
        java.util.Map<String, Integer> primero = new java.util.HashMap<>();
        for (int i = 0; i < paquetes.size(); i++) {
            CheckoutPaquetesPlanner.Paquete p = paquetes.get(i);
            int costo = costoEnvioPaquete(p);
            Integer j = primero.putIfAbsent(claveEnvio(p, i), i);
            if (j == null) {
                envios[i] = costo;
            } else {
                envios[j] = Math.max(envios[j], costo);
            }
        }
        return envios;
    }

    /** Envío propio: la tarifa la fijó el negocio en su bodega (servidor). Los demás métodos, el monto del ADMIN. */
    int costoEnvioPaquete(CheckoutPaquetesPlanner.Paquete p) {
        if (com.hotclick.service.envio.EnvioPropio.esMetodo(p.metodoEnvio())) {
            return com.hotclick.service.envio.EnvioPropio.tarifa(p.bodega());
        }
        return orderPricingService.calcularCostoEnvio(p.metodoEnvio());
    }

    /** El envío propio nunca se mezcla con el de HotClick: lo cobra el negocio, no la plataforma. */
    private static String claveEnvio(CheckoutPaquetesPlanner.Paquete p, int indice) {
        String base = claveNegocio(p.bodega(), indice);
        return com.hotclick.service.envio.EnvioPropio.esMetodo(p.metodoEnvio()) ? "PROPIO-" + base : base;
    }

    private static String claveNegocio(Bodega b, int indice) {
        if (b != null && b.getEmpresa() != null && b.getEmpresa().getId() != null) return "E" + b.getEmpresa().getId();
        if (b != null && b.getId() != null) return "B" + b.getId();
        return "P" + indice;
    }

    /**
     * Las pasarelas cobran con el número y el id del paquete principal (el Pago vive en él)
     * pero por el total del grupo. Copia en memoria: nunca se persiste.
     */
    public static Pedido paraCobro(Pedido principal, int totalGrupo) {
        return paraCobro(principal, totalGrupo, List.of(principal));
    }

    /**
     * Igual, pero sabiendo todos los pedidos del grupo: si todos son del mismo negocio que el principal, la copia
     * lleva sus ids (el cobro a nombre de la cuenta conectada los marca a todos); si hay otro negocio, queda vacía
     * y el cobro va a la plataforma (el total del grupo incluye plata de otros negocios).
     */
    public static Pedido paraCobro(Pedido principal, int totalGrupo, List<Pedido> pedidosGrupo) {
        Pedido cobro = new Pedido();
        Long empresaId = principal.getEmpresaId();
        boolean mismoNegocio = empresaId != null && pedidosGrupo != null && !pedidosGrupo.isEmpty()
            && pedidosGrupo.stream().allMatch(p -> empresaId.equals(p.getEmpresaId()));
        cobro.setIdsGrupoMismoNegocio(mismoNegocio ? pedidosGrupo.stream().map(Pedido::getId).toList() : List.of());
        cobro.setId(principal.getId());
        cobro.setNumeroPedido(principal.getNumeroPedido());
        cobro.setTotalPedido(totalGrupo);
        cobro.setUsuarioFinal(principal.getUsuarioFinal());
        cobro.setEmpresa(principal.getEmpresa());
        cobro.setBodega(principal.getBodega());
        cobro.setGrupoPago(principal.getGrupoPago());
        return cobro;
    }

    public static List<PaymentCheckoutResponse.Paquete> resumen(List<Pedido> pedidos) {
        return pedidos.stream().map(p -> {
            Bodega b = p.getBodega();
            // Nombre visible del negocio (EmpresaNombre); nunca el nombre interno de la bodega (NP-19).
            String tienda = com.hotclick.utils.EmpresaNombre.mostrar(p.getEmpresa(), "HotClick");
            String origen = b != null && b.getProvincia() != null && !b.getProvincia().isBlank() ? b.getProvincia() : null;
            return new PaymentCheckoutResponse.Paquete(p.getNumeroPedido(), tienda, origen,
                p.getMetodoEnvio(), p.getCostoEnvio(), p.getTotalPedido());
        }).toList();
    }
}
