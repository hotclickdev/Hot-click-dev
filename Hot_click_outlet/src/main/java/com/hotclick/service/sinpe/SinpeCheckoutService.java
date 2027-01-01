package com.hotclick.service.sinpe;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutResponse;
import com.hotclick.model.Bodega;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PagoRepository;
import com.hotclick.service.payment.CheckoutContencion;
import com.hotclick.service.payment.CheckoutGrupoFactory;
import com.hotclick.service.payment.CheckoutValidator;
import com.hotclick.service.payment.GuestCancelTokenService;
import com.hotclick.service.payment.GuestUserResolver;
import com.hotclick.service.payment.StockReservationResult;
import com.hotclick.service.payment.StockReservationService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Checkout SINPE: igual que el de tarjeta (un pago por grupo, un subpedido por bodega),
 * SINPE (P-01): un intent ONVO por grupo; el Pago se confirma solo por webhook succeeded + GET. Sin comprobante.
 */
@Service
public class SinpeCheckoutService {

    private static final Logger log = LoggerFactory.getLogger(SinpeCheckoutService.class);

    @Autowired private PagoRepository            pagoRepository;
    @Autowired private CheckoutValidator         checkoutValidator;
    @Autowired private GuestUserResolver         guestUserResolver;
    @Autowired private StockReservationService   stockReservationService;
    @Autowired private CheckoutGrupoFactory      checkoutGrupoFactory;
    @Autowired private GuestCancelTokenService   guestCancelTokenService;
    @Autowired private com.hotclick.service.pedido.AutocompraNegocioGuard autocompraGuard;
    @Autowired private com.hotclick.service.payment.ReservaAntiBotService reservaAntiBot;
    @Autowired private com.hotclick.service.analytics.AtribucionPedidoService atribucionPedidoService;

    @Autowired(required = false) private com.hotclick.service.envio.ContraEntregaPolitica contraEntregaPolitica;
    @Autowired(required = false) private SinpeOnvoMarketplaceService sinpeOnvo;

    public static final String MSG_SINPE_SIN_DESTINO =
        "SINPE Móvil no está disponible por ahora. Pagá con Tarjeta.";

    /** Decisión 24-oct-2026: el efectivo (y contra entrega) queda solo en el POS. Default false = el checkout web lo rechaza. */
    @org.springframework.beans.factory.annotation.Value("${hotclick.checkout.efectivo-web.habilitado:false}")
    private boolean efectivoWebHabilitado;

    public static final String MSG_EFECTIVO_SOLO_POS =
        "El pago en efectivo es solo en tienda (POS). En línea pagá con Tarjeta.";

    /** Checkout web: EFECTIVO solo con la bandera; el resto sigue la regla G1 de {@link #exigirProveedorPermitido(String)}. */
    static void exigirProveedorPermitido(String proveedor, boolean efectivoWebHabilitado) {
        if (!efectivoWebHabilitado && proveedor != null && "EFECTIVO".equalsIgnoreCase(proveedor.trim())) {
            throw new IllegalStateException(MSG_EFECTIVO_SOLO_POS);
        }
        exigirProveedorPermitido(proveedor);
    }

    public static final String MSG_SINPE_MANUAL =
        "Este checkout solo registra pagos en efectivo. Elegí SINPE Móvil o Tarjeta: te llevamos a la pasarela de pago.";

    static void exigirProveedorPermitido(String proveedor) {
        // P-01: SINPE va siempre por intent ONVO (sin comprobante). EFECTIVO sigue su bandera. Cualquier otro
        // valor (null, TRANSFERENCIA, ONVO...) se rechaza: no hay pago manual confirmable a mano.
        String p = proveedor == null ? "" : proveedor.trim();
        if (!"EFECTIVO".equalsIgnoreCase(p) && !Constants.PROVEEDOR_SINPE.equalsIgnoreCase(p)) {
            throw new IllegalStateException(MSG_SINPE_MANUAL);
        }
    }

    static boolean esSinpe(String proveedor) {
        return proveedor != null && Constants.PROVEEDOR_SINPE.equalsIgnoreCase(proveedor.trim());
    }

    /**
     * CONC-01: tope de compras simultáneas con la pasarela y de espera de locks (ver {@link CheckoutContencion}).
     * OBLIGATORIO en Spring: es quien abre la transacción del checkout (este método ya no lleva {@code @Transactional}),
     * así que sin el bean la aplicación no arranca en vez de comprar sin transacción.
     */
    @Autowired private CheckoutContencion contencion;

    /**
     * Checkout SINPE / efectivo. Una sola transacción, como siempre; la abre {@link CheckoutContencion}. Solo SINPE
     * habla con ONVO (3 llamadas en serie) y toma cupo; el efectivo no. La rama {@code contencion == null} solo la
     * recorren las pruebas unitarias que arman el servicio a mano con repositorios simulados (sin base de datos): en
     * Spring el campo es obligatorio y nunca es null.
     */
    public PaymentCheckoutResponse checkout(PaymentCheckoutRequest req, String correoUsuario) {
        if (contencion == null) return iniciarCheckout(req, correoUsuario);
        return contencion.ejecutar(esSinpe(req.getProvider()), () -> iniciarCheckout(req, correoUsuario));
    }

    private PaymentCheckoutResponse iniciarCheckout(PaymentCheckoutRequest req, String correoUsuario) {
        exigirProveedorPermitido(req.getProvider(), efectivoWebHabilitado);
        boolean sinpe = esSinpe(req.getProvider());
        if (sinpe) SinpeOnvoMarketplaceService.exigirIdentificacion(req.getSinpeIdentificacion(), req.getSinpeTipoIdentificacion(), req.getSinpeTelefono());
        String sinpeDestino = exigirDestinoSiSinpe(req.getProvider(), sinpeOnvo != null ? sinpeOnvo.destinoDisponible() : "");
        checkoutValidator.validateCartNotEmpty(req);
        CheckoutValidator.exigirDireccionSiHayEnvio(req);
        String emailEfectivo = checkoutValidator.resolveEffectiveEmail(correoUsuario, req);
        Usuario usuario = guestUserResolver.resolve(emailEfectivo, req.getGuestPhone());
        boolean invitado = correoUsuario == null || "anonymousUser".equals(correoUsuario);
        if (!invitado) {
            req.setGuestName(null);
            req.setGuestPhone(usuario.getTelefono()); // con sesión, el contacto del pedido es el de la cuenta
        } else if (req.getGuestName() == null) req.setGuestName("Invitado");

        Bodega bodegaDefault = checkoutValidator.resolverBodegaDefault(req.getBodegaId());

        StockReservationResult reservation = stockReservationService.reserveForCheckout(req.getItems());
        String proveedorEfectivo = sinpe ? Constants.PROVEEDOR_SINPE : req.getProvider().trim();
        CheckoutGrupoFactory.Grupo grupo = checkoutGrupoFactory.crear(
            req, reservation, bodegaDefault, proveedorEfectivo, usuario,
            sinpe ? Constants.PEDIDO_PENDIENTE : Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        Pedido principal = grupo.principal();
        // G1b: el comprador (con sesion, o invitado identificado por su correo) no puede ser del negocio vendedor.
        autocompraGuard.exigirNoEsDelNegocio(usuario, grupo.pedidos());
        autocompraGuard.exigirCorreoNoEsDelNegocio(emailEfectivo, grupo.pedidos());
        exigirEfectivoAceptado(proveedorEfectivo, grupo.pedidos(),
            contraEntregaPolitica == null || contraEntregaPolitica.habilitada());
        atribucionPedidoService.guardarSiPresente(principal, req.getAtribucion());

        // SINPE: el cleanup TTL excluye este proveedor; el plazo interno (V195) lo maneja SinpeOnvoMarketplaceBarrido.
        Pago pago = new Pago();
        pago.setMerchantToken("SINPE-" + UUID.randomUUID());
        pago.setMonto(grupo.totalCobro());
        pago.setMoneda("CRC");
        pago.setEstadoPago(Constants.PAGO_PENDIENTE);
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        pago.setFechaActualizacion(LocalDateTime.now(Constants.ZONA_CR));
        pago.setPedido(principal);
        pago.setUsuario(usuario);
        pago.setEstado(Constants.ESTADO_ACTIVO);
        pago = pagoRepository.save(pago);
        reservaAntiBot.registrar(usuario, invitado, req, grupo.pedidos(), pago);
        // Un intent ONVO por grupo; al final para no dejar intents abiertos si falla algo antes.
        LocalDateTime plazo = sinpe
            ? sinpeOnvo.iniciar(pago, req.getSinpeIdentificacion(), req.getSinpeTipoIdentificacion(), req.getSinpeTelefono()) : null;

        log.info("Checkout {} iniciado: pedido={} paquetes={} total={}",
            proveedorEfectivo, principal.getNumeroPedido(), grupo.subpedidos().size(), grupo.totalCobro());

        PaymentCheckoutResponse response = new PaymentCheckoutResponse(
            principal.getId(), principal.getNumeroPedido(),
            null, Constants.PAGO_PENDIENTE, grupo.totalCobro(), proveedorEfectivo);
        response.setSinpeDestino(sinpeDestino);
        if (plazo != null) response.setPlazoInterno(plazo.toString());
        response.setCancelToken(guestCancelTokenService.emitir(principal.getNumeroPedido()));
        response.setPaquetes(CheckoutGrupoFactory.resumen(grupo.pedidos()));
        return response;
    }

    /**
     * Fail-closed antes de reservar stock: SINPE manual sin destino ONVO configurado no crea pedido.
     * Devuelve el destino para SINPE y null para efectivo.
     */
    static String exigirDestinoSiSinpe(String proveedor, String destino) {
        if (proveedor != null && "EFECTIVO".equalsIgnoreCase(proveedor.trim())) return null;
        if (destino == null || destino.isBlank()) throw new IllegalStateException(MSG_SINPE_SIN_DESTINO);
        return destino;
    }

    /** Efectivo solo si todas las bodegas del pedido lo aceptan; si no, se revierte la transacción. */
    static void exigirEfectivoAceptado(String proveedor, java.util.List<Pedido> pedidos) {
        exigirEfectivoAceptado(proveedor, pedidos, false);
    }

    /** Efectivo: la bodega lo acepta, o el paquete va por Envío Normal contra entrega (configurable). */
    static void exigirEfectivoAceptado(String proveedor, java.util.List<Pedido> pedidos, boolean contraEntregaNormal) {
        if (!"EFECTIVO".equalsIgnoreCase(proveedor)) return;
        boolean todas = pedidos.stream()
            .allMatch(p -> com.hotclick.service.envio.ContraEntregaPolitica.permiteEfectivo(
                p.getBodega() != null && Boolean.TRUE.equals(p.getBodega().getAceptaEfectivo()),
                p.getMetodoEnvio(), contraEntregaNormal));
        if (!todas) {
            throw new IllegalStateException("Algún negocio de tu carrito no acepta efectivo. Pagá con SINPE / Tarjeta.");
        }
    }
}
