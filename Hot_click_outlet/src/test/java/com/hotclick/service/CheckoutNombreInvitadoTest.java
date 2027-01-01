package com.hotclick.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.model.*;
import com.hotclick.payment.PaymentProvider;
import com.hotclick.payment.PaymentProviderFactory;
import com.hotclick.payment.PaymentSession;
import com.hotclick.repository.*;
import com.hotclick.service.analytics.AtribucionPedidoService;
import com.hotclick.service.payment.*;
import com.hotclick.service.pos.PosQrVentaService;
import com.hotclick.service.sinpe.SinpeCheckoutService;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceService;
import com.hotclick.utils.Constants;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Piloto E1: el nombre que escribe el comprador invitado llega al pedido (tarjeta y SINPE). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Checkout de invitado: el nombre del comprador queda en el pedido")
class CheckoutNombreInvitadoTest {

    private static final String CORREO = "comprador@example.com";

    @Mock PedidoRepository pedidoRepository;
    @Mock ProductoRepository productoRepository;
    @Mock BodegaRepository bodegaRepository;
    @Mock UsuarioRepository usuarioRepository;
    @Mock PagoRepository pagoRepository;
    @Mock PaymentProviderFactory providerFactory;
    @Mock PaymentProvider provider;
    @Mock PaymentRecordFactory paymentRecordFactory;
    @Mock PaymentNotificationsFacade notificaciones;
    @Mock PosQrVentaService posQrVentaService;
    @Mock EncargoService encargoService;
    @Mock AtribucionPedidoService atribucionPedidoService;
    @Mock ReservaAntiBotService reservaAntiBot;
    @Mock GuestCancelTokenService guestCancelTokenService;
    @Mock SinpeOnvoMarketplaceService sinpeOnvo;

    @InjectMocks CheckoutValidator checkoutValidator;
    @InjectMocks GuestUserResolver guestUserResolver;
    @InjectMocks StockReservationService stockReservationService;
    @InjectMocks OrderPricingService orderPricingService;
    @InjectMocks CheckoutOrderFactory checkoutOrderFactory;

    private PaymentService tarjeta;
    private SinpeCheckoutService sinpe;

    @BeforeEach
    void setUp() throws Exception {
        Empresa empresa = new Empresa();
        empresa.setId(7L);
        Bodega bodega = new Bodega();
        bodega.setId(1L);
        bodega.setEmpresa(empresa);
        bodega.setPermiteRetiroCliente(true);

        Usuario invitado = new Usuario();
        invitado.setId(3L);
        invitado.setCorreo(CORREO);
        invitado.setNombre("Invitado");
        invitado.setTelefono("61111111");

        Producto producto = new Producto();
        producto.setId(10L);
        producto.setNombreProducto("Taza");
        producto.setPrecioVenta(8000);
        producto.setPrecioCompra(2000);
        producto.setStockActual(5);
        producto.setStockReservado(0);
        producto.setVisibleCatalogo(true);
        producto.setVendido(false);
        producto.setEstado(Constants.ESTADO_ACTIVO);
        producto.setBodega(bodega);

        when(usuarioRepository.findByCorreo(CORREO)).thenReturn(Optional.of(invitado));
        when(bodegaRepository.findById(1L)).thenReturn(Optional.of(bodega));
        when(productoRepository.findAllByIdsForUpdate(any())).thenReturn(List.of(producto));
        when(productoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(producto));
        when(productoRepository.findById(10L)).thenReturn(Optional.of(producto));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L);
            return p;
        });
        when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
        when(guestCancelTokenService.emitir(any())).thenReturn("tok");
        when(providerFactory.soporta("ONVO")).thenReturn(true);
        when(providerFactory.get("ONVO")).thenReturn(provider);
        when(provider.crearSesion(any(), any())).thenReturn(new PaymentSession("x", "https://checkout.onvopay.com/x"));
        when(paymentRecordFactory.createAndPersist(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(new Pago());
        when(sinpeOnvo.destinoDisponible()).thenReturn("DESTINO_PRUEBA");
        when(sinpeOnvo.iniciar(any(), any(), any(), any())).thenReturn(java.time.LocalDateTime.now().plusMinutes(15));

        ReflectionTestUtils.setField(checkoutValidator, "onvoEnabled", true);
        ReflectionTestUtils.setField(checkoutOrderFactory, "encargoService", encargoService);
        CheckoutGrupoFactory grupoFactory = new CheckoutGrupoFactory(
            checkoutValidator, new CheckoutPaquetesPlanner(), orderPricingService, checkoutOrderFactory);

        tarjeta = new PaymentService();
        ReflectionTestUtils.setField(tarjeta, "providerFactory", providerFactory);
        ReflectionTestUtils.setField(tarjeta, "checkoutValidator", checkoutValidator);
        ReflectionTestUtils.setField(tarjeta, "guestUserResolver", guestUserResolver);
        ReflectionTestUtils.setField(tarjeta, "stockReservationService", stockReservationService);
        ReflectionTestUtils.setField(tarjeta, "checkoutGrupoFactory", grupoFactory);
        ReflectionTestUtils.setField(tarjeta, "paymentRecordFactory", paymentRecordFactory);
        ReflectionTestUtils.setField(tarjeta, "paymentNotificationsFacade", notificaciones);
        ReflectionTestUtils.setField(tarjeta, "posQrVentaService", posQrVentaService);
        ReflectionTestUtils.setField(tarjeta, "atribucionPedidoService", atribucionPedidoService);
        ReflectionTestUtils.setField(tarjeta, "reservaAntiBot", reservaAntiBot);
        ReflectionTestUtils.setField(tarjeta, "guestCancelTokenService", guestCancelTokenService);

        com.hotclick.service.pedido.AutocompraNegocioGuard guard = new com.hotclick.service.pedido.AutocompraNegocioGuard();
        ReflectionTestUtils.setField(guard, "miembroEmpresaRepository", mock(MiembroEmpresaRepository.class));
        ReflectionTestUtils.setField(guard, "usuarioRepository", mock(UsuarioRepository.class));
        sinpe = new SinpeCheckoutService();
        ReflectionTestUtils.setField(sinpe, "pagoRepository", pagoRepository);
        ReflectionTestUtils.setField(sinpe, "checkoutValidator", checkoutValidator);
        ReflectionTestUtils.setField(sinpe, "guestUserResolver", guestUserResolver);
        ReflectionTestUtils.setField(sinpe, "stockReservationService", stockReservationService);
        ReflectionTestUtils.setField(sinpe, "checkoutGrupoFactory", grupoFactory);
        ReflectionTestUtils.setField(sinpe, "guestCancelTokenService", guestCancelTokenService);
        ReflectionTestUtils.setField(sinpe, "autocompraGuard", guard);
        ReflectionTestUtils.setField(sinpe, "reservaAntiBot", reservaAntiBot);
        ReflectionTestUtils.setField(sinpe, "atribucionPedidoService", atribucionPedidoService);
        ReflectionTestUtils.setField(sinpe, "sinpeOnvo", sinpeOnvo);
    }

    /** El cuerpo tal como lo manda el navegador (así se prueba el contrato JSON). */
    private static PaymentCheckoutRequest pedidoWeb(String provider, String extra) throws Exception {
        String json = """
            {"bodegaId":1,"metodoEnvio":"RETIRO_EN_TIENDA","provider":"%s","guestEmail":"%s",%s
             "sinpeIdentificacion":"01-1234-5678","sinpeTipoIdentificacion":0,"sinpeTelefono":"+50600000001",
             "items":[{"productoId":10,"cantidad":1}]}
            """.formatted(provider, CORREO, extra);
        return new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .readValue(json, PaymentCheckoutRequest.class);
    }

    private Pedido pedidoGuardado() {
        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository, atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void tarjetaGuardaElNombreDelInvitadoSinSaltosNiEspaciosDeMas() throws Exception {
        tarjeta.checkout(pedidoWeb("ONVO", "\"guestName\":\"  Ana   Mora\\nSalas \","), null);

        assertThat(pedidoGuardado().getClienteNombre()).isEqualTo("Ana Mora Salas");
    }

    @Test
    void sinpeGuardaElNombreDelInvitado() throws Exception {
        sinpe.checkout(pedidoWeb("SINPE", "\"guestName\":\"Ana Mora\","), "anonymousUser");

        assertThat(pedidoGuardado().getClienteNombre()).isEqualTo("Ana Mora");
    }

    @Test
    void conSesionElNombreEsElDeLaCuentaAunqueLleguePorElBody() throws Exception {
        tarjeta.checkout(pedidoWeb("ONVO", "\"guestName\":\"Otro Nombre\","), CORREO);

        assertThat(pedidoGuardado().getClienteNombre()).isNull();
        assertThat(pedidoGuardado().getClienteTel()).isEqualTo("61111111"); // lo fija el servidor
    }

    @Test
    void clienteViejoSinNombreSigueComprando() throws Exception {
        tarjeta.checkout(pedidoWeb("ONVO", "\"guestPhone\":\"70000000\","), null);

        assertThat(pedidoGuardado().getClienteNombre()).isEqualTo("Invitado");
        assertThat(pedidoGuardado().getClienteTel()).isEqualTo("70000000");
    }

    @Test
    void elNombreTieneTopeDeCienCaracteres() throws Exception {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(pedidoWeb("ONVO", "\"guestName\":\"" + "a".repeat(100) + "\",")))
                .isEmpty();
            assertThat(validator.validate(pedidoWeb("ONVO", "\"guestName\":\"" + "a".repeat(101) + "\",")))
                .extracting(v -> v.getPropertyPath().toString()).containsExactly("guestName");
        }
    }
}
