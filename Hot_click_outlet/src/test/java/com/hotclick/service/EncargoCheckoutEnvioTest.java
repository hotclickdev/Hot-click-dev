package com.hotclick.service;

import com.hotclick.dto.EncargoCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.model.Producto;
import com.hotclick.repository.EncargoEventoRepository;
import com.hotclick.repository.EncargoPersonalizadoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.email.EncargoEmailSender;
import com.hotclick.service.envio.ConfiguracionEnvioService;
import com.hotclick.service.envio.DestinoEnvio;
import com.hotclick.service.payment.CheckoutPaquetesPlanner;
import com.hotclick.service.payment.OrderPricingResult;
import com.hotclick.service.payment.OrderPricingService;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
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
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * H-80: el pago de un encargo cotizado acepta envío con dirección. El envío y el total los calcula el servidor
 * con la misma tarifa del checkout normal; el retiro queda igual que antes.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("EncargoService.checkoutPorToken — envío y dirección (H-80)")
class EncargoCheckoutEnvioTest {

    private static final int PRECIO_COTIZADO = 15000;
    private static final String TOKEN = "tok-envio";

    @Mock EncargoPersonalizadoRepository encargoRepo;
    @Mock EncargoEventoRepository eventoRepo;
    @Mock ProductoRepository productoRepo;
    @Mock UsuarioRepository usuarioRepo;
    @Mock SupabaseStorageService storageService;
    @Mock InputSanitizer sanitizer;
    @Mock CompanyScope companyScope;
    @Mock EncargoEmailSender emailSender;
    @Mock TelegramNotificacionClienteService telegramNotif;
    @Mock PaymentService paymentService;

    @InjectMocks EncargoService service;

    private final OrderPricingService pricing = new OrderPricingService();
    private final CheckoutPaquetesPlanner planner = new CheckoutPaquetesPlanner();

    private Producto producto;
    private Bodega bodega;
    private EncargoPersonalizado encargo;

    @BeforeEach
    void setUp() {
        Empresa empresa = new Empresa();
        empresa.setId(7L);
        empresa.setNombreEmpresa("Arte CR");

        bodega = new Bodega();
        bodega.setId(3L);
        bodega.setEmpresa(empresa);
        bodega.setPermiteRetiroCliente(true);

        producto = new Producto();
        producto.setId(42L);
        producto.setNombreProducto("Cuadro personalizado");
        producto.setEsPersonalizado(true);
        producto.setModoPrecioPersonalizado(EncargoPersonalizado.MODO_COTIZACION);
        producto.setEmpresa(empresa);
        producto.setBodega(bodega);
        producto.setPrecioVenta(1);

        encargo = new EncargoPersonalizado();
        encargo.setId(1L);
        encargo.setProducto(producto);
        encargo.setEmpresa(empresa);
        encargo.setNombreCliente("Cliente Test");
        encargo.setEmail("cliente@test.cr");
        encargo.setModoPrecio(EncargoPersonalizado.MODO_COTIZACION);
        encargo.setEstado(EncargoPersonalizado.ESTADO_APROBADO);
        encargo.setPrecioCotizado(PRECIO_COTIZADO);
        encargo.setFechaVencimiento(LocalDateTime.now(Constants.ZONA_CR).plusDays(3));
        encargo.setTokenPublico(TOKEN);

        when(encargoRepo.findByTokenPublico(TOKEN)).thenReturn(Optional.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("el pedido del encargo lleva el nombre que dejó el comprador (recortado a la columna), no «Invitado»")
    void mandaElNombreDelEncargo() {
        encargo.setNombreCliente("A".repeat(120));
        service.checkoutPorToken(TOKEN, req("RETIRO_EN_TIENDA", null, null, null));
        assertThat(enviadoAlCheckout().getGuestName()).isEqualTo("A".repeat(100));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static EncargoCheckoutRequest req(String metodo, String direccion, String provincia, String canton) {
        EncargoCheckoutRequest r = new EncargoCheckoutRequest();
        r.setMetodoEnvio(metodo);
        r.setDireccionEntrega(direccion);
        r.setProvincia(provincia);
        r.setCanton(canton);
        return r;
    }

    /** Lo que el encargo manda al checkout normal (PaymentService.checkout). */
    private PaymentCheckoutRequest enviadoAlCheckout() {
        ArgumentCaptor<PaymentCheckoutRequest> cap = ArgumentCaptor.forClass(PaymentCheckoutRequest.class);
        verify(paymentService).checkout(cap.capture(), isNull());
        return cap.getValue();
    }

    /** Cobro que arma el servidor con ese request: el mismo planner y la misma tarifa del checkout normal. */
    private OrderPricingResult cobroDelServidor(PaymentCheckoutRequest checkoutReq) {
        List<CheckoutPaquetesPlanner.Paquete> paquetes = planner.planificar(checkoutReq, Map.of(42L, producto), null);
        assertThat(paquetes).hasSize(1);
        CheckoutPaquetesPlanner.Paquete p = paquetes.get(0);
        return pricing.calcularPaquete(checkoutReq, p.bodega(), p.subtotal(), p.metodoEnvio(), p.lineasIva());
    }

    private String metodoCobrado(PaymentCheckoutRequest checkoutReq) {
        return planner.planificar(checkoutReq, Map.of(42L, producto), null).get(0).metodoEnvio();
    }

    // ── Retiro: igual que antes ──────────────────────────────────────────────

    @Test
    @DisplayName("retiro: sin dirección ni costo de envío; el total es el precio cotizado")
    void retiro_igualQueAntes() {
        service.checkoutPorToken(TOKEN, req(Constants.ENVIO_RETIRO, null, null, null));

        PaymentCheckoutRequest enviado = enviadoAlCheckout();
        assertThat(enviado.getMetodoEnvio()).isEqualTo(Constants.ENVIO_RETIRO);
        assertThat(enviado.getDireccionEntrega()).isNull();
        assertThat(enviado.getProvincia()).isNull();
        assertThat(enviado.getCanton()).isNull();
        assertThat(enviado.getItems()).singleElement()
            .satisfies(i -> assertThat(i.getPrecioUnitarioOverride()).isEqualTo(PRECIO_COTIZADO));

        OrderPricingResult cobro = cobroDelServidor(enviado);
        assertThat(cobro.costoEnvio()).isZero();
        assertThat(cobro.total()).isEqualTo(PRECIO_COTIZADO);
        assertThat(encargo.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_PENDIENTE_PAGO);
    }

    @Test
    @DisplayName("retiro con dirección de más: la dirección se descarta y no se cobra envío")
    void retiro_conDireccion_noCobraEnvio() {
        service.checkoutPorToken(TOKEN, req(Constants.ENVIO_RETIRO, "Casa azul", "San José", "Escazú"));

        PaymentCheckoutRequest enviado = enviadoAlCheckout();
        assertThat(enviado.getMetodoEnvio()).isEqualTo(Constants.ENVIO_RETIRO);
        assertThat(enviado.getDireccionEntrega()).isNull();
        assertThat(enviado.getProvincia()).isNull();
        assertThat(enviado.getCanton()).isNull();
        assertThat(cobroDelServidor(enviado).total()).isEqualTo(PRECIO_COTIZADO);
    }

    // ── Envío con dirección ──────────────────────────────────────────────────

    @Test
    @DisplayName("envío GAM con dirección: se manda el destino y el total = precio + envío GAM del servidor")
    void envioGam_conDireccion_totalPrecioMasEnvio() {
        service.checkoutPorToken(TOKEN,
            req("ENVIO_NORMAL_GAM", "Del parque 200 m norte, casa azul", "San José", "Escazú"));

        PaymentCheckoutRequest enviado = enviadoAlCheckout();
        assertThat(enviado.getMetodoEnvio()).isEqualTo("ENVIO_NORMAL_GAM");
        assertThat(enviado.getDireccionEntrega()).isEqualTo("Del parque 200 m norte, casa azul");
        assertThat(enviado.getProvincia()).isEqualTo("San José");
        assertThat(enviado.getCanton()).isEqualTo("Escazú");

        OrderPricingResult cobro = cobroDelServidor(enviado);
        int envioGam = pricing.calcularCostoEnvio("ENVIO_NORMAL_GAM");
        assertThat(envioGam).isEqualTo(ConfiguracionEnvioService.DEFAULTS.gam()).isPositive();
        assertThat(cobro.costoEnvio()).isEqualTo(envioGam);
        assertThat(cobro.total()).isEqualTo(PRECIO_COTIZADO + envioGam);
    }

    @Test
    @DisplayName("envío rápido: total = precio + tarifa rápida del servidor")
    void envioRapido_totalPrecioMasRapido() {
        service.checkoutPorToken(TOKEN, req("ENVIO_RAPIDO", "Frente a la escuela", "Heredia", "Belén"));

        OrderPricingResult cobro = cobroDelServidor(enviadoAlCheckout());
        assertThat(cobro.total()).isEqualTo(PRECIO_COTIZADO + pricing.calcularCostoEnvio("ENVIO_RAPIDO"));
    }

    @Test
    @DisplayName("el cliente pide GAM para un destino fuera del GAM: el servidor cobra fuera del GAM")
    void gamDeclaradoFueraDelGam_cobraFueraGam() {
        service.checkoutPorToken(TOKEN, req("ENVIO_NORMAL_GAM", "Barrio centro", "Limón", "Siquirres"));

        PaymentCheckoutRequest enviado = enviadoAlCheckout();
        assertThat(metodoCobrado(enviado)).isEqualTo("ENVIO_NORMAL_FUERA_GAM");
        assertThat(cobroDelServidor(enviado).total())
            .isEqualTo(PRECIO_COTIZADO + pricing.calcularCostoEnvio("ENVIO_NORMAL_FUERA_GAM"));
    }

    // ── Validación: 400 antes de tocar la pasarela ───────────────────────────

    @Test
    @DisplayName("envío sin dirección: 400 con mensaje claro y no se llama a la pasarela")
    void envio_sinDireccion_rechaza() {
        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN, req("ENVIO_NORMAL_GAM", "  ", "San José", "Escazú")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("dirección de entrega");
        verifyNoInteractions(paymentService);
        assertThat(encargo.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_APROBADO);
    }

    @Test
    @DisplayName("envío sin provincia ni cantón: 400")
    void envio_sinDestino_rechaza() {
        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN, req("ENVIO_RAPIDO", "Casa azul", null, null)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(DestinoEnvio.DESTINO_INVALIDO);
        verifyNoInteractions(paymentService);
    }

    @Test
    @DisplayName("provincia inexistente o cantón de otra provincia: 400")
    void envio_destinoInexistente_rechaza() {
        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN, req("ENVIO_NORMAL_GAM", "Casa", "Atlántida", "Escazú")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(DestinoEnvio.DESTINO_INVALIDO);
        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN, req("ENVIO_NORMAL_GAM", "Casa", "Limón", "Escazú")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(DestinoEnvio.DESTINO_INVALIDO);
        verifyNoInteractions(paymentService);
    }

    @Test
    @DisplayName("método de envío fuera de la lista del checkout (p. ej. envío gratis inventado): 400")
    void metodoInventado_rechaza() {
        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN, req("ENVIO_GRATIS", "Casa", "San José", "Escazú")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Método de envío no válido");
        verifyNoInteractions(paymentService);
    }

    // ── Montos manipulados por el cliente ────────────────────────────────────

    @Test
    @DisplayName("montos en el JSON (costoEnvio, total, precio): se ignoran; cobra precio cotizado + envío del servidor")
    void montosDelCliente_seIgnoran() throws Exception {
        // Mismo ObjectMapper que arma Spring Boot (FAIL_ON_UNKNOWN_PROPERTIES = false).
        var mapper = Jackson2ObjectMapperBuilder.json().build();
        String json = """
            {"metodoEnvio":"ENVIO_NORMAL_GAM","provider":"ONVO",
             "direccionEntrega":"Casa azul","provincia":"San José","canton":"Escazú",
             "costoEnvio":1,"total":1,"precioUnitarioOverride":1,"envioMontoZona":1}
            """;
        EncargoCheckoutRequest r = mapper.readValue(json, EncargoCheckoutRequest.class);

        service.checkoutPorToken(TOKEN, r);

        PaymentCheckoutRequest enviado = enviadoAlCheckout();
        assertThat(enviado.getItems()).singleElement()
            .satisfies(i -> assertThat(i.getPrecioUnitarioOverride()).isEqualTo(PRECIO_COTIZADO));
        assertThat(enviado.getEnvios()).isNull();
        OrderPricingResult cobro = cobroDelServidor(enviado);
        assertThat(cobro.total()).isEqualTo(PRECIO_COTIZADO + pricing.calcularCostoEnvio("ENVIO_NORMAL_GAM"));
    }

    // ── Token ajeno / encargo no pagable ─────────────────────────────────────

    @Test
    @DisplayName("token desconocido (encargo de otro o inventado): no se paga")
    void tokenAjeno_noSePaga() {
        when(encargoRepo.findByTokenPublico("tok-otro")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkoutPorToken("tok-otro",
                req("ENVIO_NORMAL_GAM", "Casa", "San José", "Escazú")))
            .isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(paymentService);
    }

    @Test
    @DisplayName("encargo sin aprobar: no se paga aunque traiga envío válido")
    void encargoNoAprobado_noSePaga() {
        encargo.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE);

        assertThatThrownBy(() -> service.checkoutPorToken(TOKEN,
                req("ENVIO_NORMAL_GAM", "Casa", "San José", "Escazú")))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(paymentService);
    }
}
