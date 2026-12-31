package com.hotclick.controller;

import com.hotclick.service.envio.ContraEntregaPolitica;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Público: opciones del checkout que dependen de configuración (sin datos sensibles). */
@RestController
@RequestMapping("/api")
public class CheckoutConfigPublicoController {

    private final ContraEntregaPolitica contraEntregaPolitica;
    private final com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard;

    /**
     * S2-27: true cuando ONVO Marketplace cobra un cargo por tienda en carritos con varias tiendas.
     * Apagado por defecto: se enciende por configuración cuando el cobro por tienda (S3-17) esté en vivo.
     */
    private final boolean pagoPorTienda;

    /**
     * Espejo de solo lectura de {@code hotclick.checkout.sinpe-manual.habilitado} (default false, igual que
     * SinpeCheckoutService, que es quien valida). El front solo muestra SINPE con comprobante si es true.
     */
    private final boolean sinpeManual;

    /**
     * true solo si {@code payments.onvo.enabled} y ONVO puede cobrar ({@link com.hotclick.service.OnvoService#isPagosDisponibles()}:
     * llave configurada, o simulación únicamente en dev/test). Fail-closed: si no, Tarjeta queda «Próximamente».
     */
    private final boolean tarjetaOnvo;

    /**
     * Destino SINPE Móvil de ONVO, solo si el SINPE se puede cobrar ahora
     * ({@link com.hotclick.service.sinpe.SinpeOnvoMarketplaceService#destinoDisponible()}: ONVO real, destino y
     * plazo interno válidos). Se evalúa en cada request. Vacío = SINPE manual no se publica (fail-closed), así el
     * front no anuncia un SINPE que /api/sinpe/* luego rechaza.
     */
    private java.util.function.Supplier<String> sinpeDestino = () -> "";

    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard) {
        this(contraEntregaPolitica, guestCheckoutGuard, false, false, false);
    }

    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard,
                                           boolean pagoPorTienda) {
        this(contraEntregaPolitica, guestCheckoutGuard, pagoPorTienda, false, false);
    }

    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard,
                                           boolean pagoPorTienda, boolean sinpeManual) {
        this(contraEntregaPolitica, guestCheckoutGuard, pagoPorTienda, sinpeManual, false);
    }

    /** Sin el servicio SINPE ONVO: el destino queda vacío (fail-closed). */
    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard,
                                           boolean pagoPorTienda, boolean sinpeManual, boolean onvoHabilitado,
                                           org.springframework.beans.factory.ObjectProvider<com.hotclick.service.OnvoService> onvoService) {
        this(contraEntregaPolitica, guestCheckoutGuard, pagoPorTienda, sinpeManual, onvoHabilitado, onvoService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard,
                                           @org.springframework.beans.factory.annotation.Value("${hotclick.checkout.pago-por-tienda:false}") boolean pagoPorTienda,
                                           @org.springframework.beans.factory.annotation.Value("${hotclick.checkout.sinpe-manual.habilitado:false}") boolean sinpeManual,
                                           @org.springframework.beans.factory.annotation.Value("${payments.onvo.enabled:false}") boolean onvoHabilitado,
                                           org.springframework.beans.factory.ObjectProvider<com.hotclick.service.OnvoService> onvoService,
                                           org.springframework.beans.factory.ObjectProvider<com.hotclick.service.sinpe.SinpeOnvoMarketplaceService> sinpeOnvo) {
        this(contraEntregaPolitica, guestCheckoutGuard, pagoPorTienda, sinpeManual,
            onvoHabilitado && onvoService != null && onvoService.getIfAvailable() != null
                && onvoService.getIfAvailable().isPagosDisponibles());
        // INFORME_SINPE punto 3: antes se publicaba onvo.sinpeDestino() aunque faltara el plazo interno o ONVO
        // estuviera simulado; el checkout lo ofrecía y /api/sinpe/* respondía «SINPE Móvil no está disponible».
        this.sinpeDestino = () -> {
            com.hotclick.service.sinpe.SinpeOnvoMarketplaceService s = sinpeOnvo != null ? sinpeOnvo.getIfAvailable() : null;
            String d = s != null ? s.destinoDisponible() : null;
            return d == null ? "" : d.trim();
        };
    }

    /** Para tests y wiring manual. */
    public CheckoutConfigPublicoController conSinpeDestino(String destino) {
        String fijo = destino == null ? "" : destino.trim();
        this.sinpeDestino = () -> fijo;
        return this;
    }

    public CheckoutConfigPublicoController(ContraEntregaPolitica contraEntregaPolitica,
                                           com.hotclick.service.payment.GuestCheckoutGuard guestCheckoutGuard,
                                           boolean pagoPorTienda, boolean sinpeManual, boolean tarjetaOnvo) {
        this.contraEntregaPolitica = contraEntregaPolitica;
        this.guestCheckoutGuard = guestCheckoutGuard;
        this.pagoPorTienda = pagoPorTienda;
        this.sinpeManual = sinpeManual;
        this.tarjetaOnvo = tarjetaOnvo;
    }

    /**
     * {@code {"contraEntregaNormal": true, "maxUnidadesPorProducto": 3, "pagoPorTienda": false, "sinpeManual": false}}. El tope lo valida
     * GuestCheckoutGuard en el backend; aquí solo se publica para que el front lo muestre.
     */
    @GetMapping("/public/checkout-config")
    public ResponseEntity<Map<String, Object>> config(org.springframework.web.context.request.WebRequest request) {
        String sinpeDestino = this.sinpeDestino.get();
        return RespuestaPublicaCacheable.responder(request, Map.of(
            "contraEntregaNormal", contraEntregaPolitica.habilitada(),
            "maxUnidadesPorProducto", guestCheckoutGuard.getMaxPorProducto(),
            "pagoPorTienda", pagoPorTienda,
            "sinpeManual", sinpeManual && !sinpeDestino.isEmpty(),
            "sinpeDestino", sinpeDestino,
            "tarjetaOnvo", tarjetaOnvo));
    }
}
