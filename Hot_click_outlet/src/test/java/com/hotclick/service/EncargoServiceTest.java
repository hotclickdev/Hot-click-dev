package com.hotclick.service;

import com.hotclick.dto.EncargoAprobarRequest;
import com.hotclick.dto.EncargoCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.model.Bodega;
import org.mockito.ArgumentCaptor;
import com.hotclick.dto.EncargoCreateRequest;
import com.hotclick.dto.EncargoRechazarRequest;
import com.hotclick.model.Empresa;
import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.model.Producto;
import com.hotclick.repository.EncargoEventoRepository;
import com.hotclick.repository.EncargoPersonalizadoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.email.EncargoEmailSender;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("EncargoService — crear, aprobar, rechazar")
class EncargoServiceTest {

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

    private Producto productoCotizacion;
    private Empresa empresa;

    @BeforeEach
    void setUp() {
        when(sanitizer.cleanWithLimit(anyString(), anyInt())).thenAnswer(inv -> inv.getArgument(0));

        empresa = new Empresa();
        empresa.setId(7L);
        empresa.setCorreoEmpresa("artista@test.cr");
        empresa.setNombreEmpresa("Arte CR");

        productoCotizacion = new Producto();
        productoCotizacion.setId(42L);
        productoCotizacion.setNombreProducto("Cuadro personalizado");
        productoCotizacion.setEsPersonalizado(true);
        productoCotizacion.setModoPrecioPersonalizado(EncargoPersonalizado.MODO_COTIZACION);
        productoCotizacion.setEmpresa(empresa);
        productoCotizacion.setPrecioVenta(1);
    }

    @Test
    @DisplayName("crear: producto FIJO debe ir al carrito, no a encargo")
    void crear_productoFijo_rechaza() {
        productoCotizacion.setModoPrecioPersonalizado(EncargoPersonalizado.MODO_FIJO);
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));

        EncargoCreateRequest req = requestBase();

        assertThatThrownBy(() -> service.crear(req, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("precio fijo");
        verify(encargoRepo, never()).save(any());
    }

    @Test
    @DisplayName("crear: exige imagen o notas")
    void crear_sinReferencias_rechaza() {
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));
        EncargoCreateRequest req = requestBase();
        req.setImagenes(List.of());
        req.setNotas("  ");

        assertThatThrownBy(() -> service.crear(req, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("imagen");
    }

    @Test
    @DisplayName("crear: cotización feliz guarda PENDIENTE y notifica")
    void crear_cotizacion_ok() {
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));
        when(encargoRepo.save(any())).thenAnswer(inv -> {
            EncargoPersonalizado e = inv.getArgument(0);
            e.setId(99L);
            e.setTokenPublico("tok-abc");
            return e;
        });

        EncargoPersonalizado creado = service.crear(requestBase(), null);

        assertThat(creado.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_PENDIENTE);
        assertThat(creado.getModoPrecio()).isEqualTo(EncargoPersonalizado.MODO_COTIZACION);
        assertThat(creado.getEmail()).isEqualTo("cliente@test.cr");
        verify(emailSender).notificarEncargoRecibidoCliente(any());
        verify(emailSender).notificarNuevoEncargoAlArtista(eq("artista@test.cr"), anyString(), any());
        verify(telegramNotif).notificarSolicitudEnviada(eq(7L), anyString(), anyString());
    }

    @Test
    @DisplayName("aprobar: precio fuera de rango RANGO falla")
    void aprobar_fueraDeRango_rechaza() {
        Producto rango = productoCotizacion;
        rango.setModoPrecioPersonalizado(EncargoPersonalizado.MODO_RANGO);
        rango.setPrecioPersonalizadoMin(5000);
        rango.setPrecioPersonalizadoMax(15000);

        EncargoPersonalizado encargo = encargoPendiente(rango);
        when(encargoRepo.findById(1L)).thenReturn(Optional.of(encargo));
        doNothing().when(companyScope).assertCanAccess(7L);

        EncargoAprobarRequest req = new EncargoAprobarRequest();
        req.setPrecioCotizado(20000);

        assertThatThrownBy(() -> service.aprobar(1L, req))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("máximo");
        verify(emailSender, never()).notificarEncargoAprobado(any());
    }

    @Test
    @DisplayName("aprobar: cotización feliz marca APROBADO y avisa al cliente")
    void aprobar_ok() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        when(encargoRepo.findById(1L)).thenReturn(Optional.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        doNothing().when(companyScope).assertCanAccess(7L);

        EncargoAprobarRequest req = new EncargoAprobarRequest();
        req.setPrecioCotizado(12000);

        EncargoPersonalizado out = service.aprobar(1L, req);

        assertThat(out.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_APROBADO);
        assertThat(out.getPrecioCotizado()).isEqualTo(12000);
        assertThat(out.getFechaVencimiento()).isNotNull();
        verify(emailSender).notificarEncargoAprobado(any());
    }

    @Test
    @DisplayName("aprobar: persiste mensaje del vendedor")
    void aprobar_conMensajeArtista_persiste() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        when(encargoRepo.findById(1L)).thenReturn(Optional.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        doNothing().when(companyScope).assertCanAccess(7L);

        EncargoAprobarRequest req = new EncargoAprobarRequest();
        req.setPrecioCotizado(12000);
        req.setMensajeArtista("Listo en 5 días hábiles");

        EncargoPersonalizado out = service.aprobar(1L, req);

        assertThat(out.getMensajeVendedor()).contains("5 días");
    }

    @Test
    @DisplayName("kpisDelTenant (H-69): una cotización enviada de ₡15.000 sin pagar cuenta como «por pagar»")
    void kpis_cotizacionEnviadaSinPagarCuentaComoPorPagar() {
        when(companyScope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(encargoRepo.countByEmpresaIdAndEstado(eq(7L), anyString())).thenReturn(0L);
        when(encargoRepo.countByEmpresaIdAndEstado(7L, EncargoPersonalizado.ESTADO_APROBADO)).thenReturn(1L);
        when(encargoRepo.promedioPrecioCotizado(7L)).thenReturn(15000.0);

        var kpis = service.kpisDelTenant().toMap();

        assertThat(kpis.get("porPagar")).isEqualTo(1L);
        // Lo que ya existía no cambia: APROBADO sigue siendo «aprobados» y PENDIENTE_PAGO (pago iniciado) sigue en 0.
        assertThat(kpis.get("aprobados")).isEqualTo(1L);
        assertThat(kpis.get("pendientePago")).isEqualTo(0L);
        assertThat(kpis.get("ticketPromedioCotizado")).isEqualTo(15000L);
    }

    @Test
    @DisplayName("crear: presupuesto RANGO del cliente")
    void crear_presupuestoRango_ok() {
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));
        when(encargoRepo.save(any())).thenAnswer(inv -> {
            EncargoPersonalizado e = inv.getArgument(0);
            e.setId(100L);
            e.setTokenPublico("tok-pres");
            return e;
        });

        EncargoCreateRequest req = requestBase();
        req.setPresupuestoTipo(EncargoPersonalizado.PRESUPUESTO_RANGO);
        req.setPresupuestoMin(15000);
        req.setPresupuestoMax(30000);

        EncargoPersonalizado creado = service.crear(req, null);

        assertThat(creado.getPresupuestoTipo()).isEqualTo(EncargoPersonalizado.PRESUPUESTO_RANGO);
        assertThat(creado.getPresupuestoMin()).isEqualTo(15000);
        assertThat(creado.getPresupuestoMax()).isEqualTo(30000);
    }

    @Test
    @DisplayName("crear: presupuesto RANGO inválido rechaza")
    void crear_presupuestoRangoInvalido_rechaza() {
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));
        EncargoCreateRequest req = requestBase();
        req.setPresupuestoTipo(EncargoPersonalizado.PRESUPUESTO_RANGO);
        req.setPresupuestoMin(30000);
        req.setPresupuestoMax(15000);

        assertThatThrownBy(() -> service.crear(req, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("rango");
        verify(encargoRepo, never()).save(any());
    }

    @Test
    @DisplayName("marcarVencidos: notifica por email")
    void marcarVencidos_notifica() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        encargo.setEstado(EncargoPersonalizado.ESTADO_APROBADO);
        when(encargoRepo.findAprobadosVencidos(any())).thenReturn(List.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int n = service.marcarVencidos();

        assertThat(n).isEqualTo(1);
        assertThat(encargo.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_VENCIDO);
        verify(emailSender).notificarEncargoVencido(encargo);
    }

    @Test
    @DisplayName("rechazar: solo pendientes y notifica motivo")
    void rechazar_ok() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        when(encargoRepo.findById(1L)).thenReturn(Optional.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        doNothing().when(companyScope).assertCanAccess(7L);

        EncargoRechazarRequest req = new EncargoRechazarRequest();
        req.setMotivoRechazo("No puedo hacer ese tamaño");

        EncargoPersonalizado out = service.rechazar(1L, req);

        assertThat(out.getEstado()).isEqualTo(EncargoPersonalizado.ESTADO_RECHAZADO);
        assertThat(out.getMotivoRechazo()).contains("tamaño");
        verify(emailSender).notificarEncargoRechazado(any());
    }

    @Test
    @DisplayName("rechazar: ya aprobado no se puede")
    void rechazar_yaAprobado_falla() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        encargo.setEstado(EncargoPersonalizado.ESTADO_APROBADO);
        when(encargoRepo.findById(1L)).thenReturn(Optional.of(encargo));
        doNothing().when(companyScope).assertCanAccess(7L);

        EncargoRechazarRequest req = new EncargoRechazarRequest();
        req.setMotivoRechazo("tarde");

        assertThatThrownBy(() -> service.rechazar(1L, req))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("pendientes");
    }

    @Test
    @DisplayName("checkoutPorToken: sin proveedor explícito paga por ONVO (el checkout público solo acepta ONVO)")
    void checkoutPorToken_proveedorPorDefectoEsOnvo() {
        EncargoPersonalizado encargo = encargoPendiente(productoCotizacion);
        encargo.setEstado(EncargoPersonalizado.ESTADO_APROBADO);
        encargo.setPrecioCotizado(5000);
        Bodega bodega = new Bodega();
        bodega.setId(3L);
        productoCotizacion.setBodega(bodega);
        when(encargoRepo.findByTokenPublico("tok-1")).thenReturn(Optional.of(encargo));
        when(encargoRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        EncargoCheckoutRequest req = new EncargoCheckoutRequest();
        req.setMetodoEnvio("RETIRO_EN_TIENDA");
        req.setProvider(null);

        service.checkoutPorToken("tok-1", req);

        ArgumentCaptor<PaymentCheckoutRequest> cap = ArgumentCaptor.forClass(PaymentCheckoutRequest.class);
        verify(paymentService).checkout(cap.capture(), isNull());
        assertThat(cap.getValue().getProvider()).isEqualTo("ONVO");
        assertThat(new EncargoCheckoutRequest().getProvider()).isEqualTo("ONVO");
    }

    private static final String REF_PRIVADA = "/api/encargos/imagenes/123e4567-e89b-12d3-a456-426614174000.jpg";

    // ── Filtro de imágenes: hueco de subidas anónimas ──────────────────────────

    @Test
    @DisplayName("subirImagen: la foto anónima va al bucket PRIVADO y devuelve una ruta autenticada")
    void subirImagen_vaAlPrivado() throws Exception {
        var file = new org.springframework.mock.web.MockMultipartFile("file", "ref.PNG", "image/png", new byte[]{1, 2, 3});
        when(storageService.subirImagenPrivada(any(), anyString())).thenAnswer(inv -> inv.getArgument(1));

        String ruta = service.subirImagen(file);

        assertThat(ruta).matches("/api/encargos/imagenes/[0-9a-f-]{36}[.]png");
        verify(storageService).subirImagenPrivada(any(), startsWith("Encargos/"));
        verify(storageService, never()).subirImagen(any(), anyString());
    }

    @Test
    @DisplayName("crear: una URL externa como referencia se rechaza (no se salta el filtro)")
    void crear_urlExterna_rechaza() {
        when(productoRepo.findById(42L)).thenReturn(Optional.of(productoCotizacion));
        EncargoCreateRequest req = requestBase();
        req.setImagenes(List.of("https://evil.test/a.jpg"));

        assertThatThrownBy(() -> service.crear(req, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("referencia");
        verify(encargoRepo, never()).save(any());
    }

    @Test
    @DisplayName("leerImagenReferencia: solo el negocio del encargo; otro negocio ve 404")
    void leerImagenReferencia_aisladoPorNegocio() {
        String nombre = "123e4567-e89b-12d3-a456-426614174000.jpg";
        EncargoPersonalizado e = encargoPendiente(productoCotizacion);
        e.setEmpresa(empresa);
        when(encargoRepo.findFirstByImagenUrl1OrImagenUrl2OrImagenUrl3OrderByIdAsc(REF_PRIVADA, REF_PRIVADA, REF_PRIVADA))
            .thenReturn(Optional.of(e));
        when(storageService.leerPrivado("Encargos/" + nombre)).thenReturn(new byte[]{9});

        assertThat(service.leerImagenReferencia(nombre)).containsExactly(9);

        doThrow(new com.hotclick.exception.TenantAccessDeniedException("no")).when(companyScope).assertCanAccess(7L);
        assertThatThrownBy(() -> service.leerImagenReferencia(nombre))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.leerImagenReferencia("../x.jpg"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
    }

    private EncargoCreateRequest requestBase() {
        EncargoCreateRequest req = new EncargoCreateRequest();
        req.setProductoId(42L);
        req.setNombreCliente("Cliente Test");
        req.setEmail("cliente@test.cr");
        req.setNotas("Quiero un collage con 3 fotos");
        req.setImagenes(List.of(REF_PRIVADA));
        return req;
    }

    private EncargoPersonalizado encargoPendiente(Producto producto) {
        EncargoPersonalizado e = new EncargoPersonalizado();
        e.setId(1L);
        e.setProducto(producto);
        e.setEmpresa(empresa);
        e.setNombreCliente("Cliente Test");
        e.setEmail("cliente@test.cr");
        e.setModoPrecio(producto.getModoPrecioPersonalizado());
        e.setEstado(EncargoPersonalizado.ESTADO_PENDIENTE);
        e.setTokenPublico("tok-1");
        return e;
    }
}
