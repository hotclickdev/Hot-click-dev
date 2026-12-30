package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.SolicitudGarantia;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudGarantiaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.model.Empresa;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * S-013: la solicitud de garantía valida la pertenencia del pedido, que contenga el producto y el plazo desde la
 * entrega. Los pedidos usan la forma real de los datos: ENTREGADO con fecha_entrega_real vacía (histórico).
 */
class SolicitudGarantiaControllerTest {

    private static final String CORREO = "comprador@example.test";
    private static final long USUARIO_ID = 10L;
    private static final long OTRO_USUARIO_ID = 20L;
    private static final long PRODUCTO_ID = 5L;
    private static final long PEDIDO_ID = 77L;

    private final SolicitudGarantiaRepository solicitudRepo = mock(SolicitudGarantiaRepository.class);
    private final UsuarioRepository usuarioRepo = mock(UsuarioRepository.class);
    private final ProductoRepository productoRepo = mock(ProductoRepository.class);
    private final PedidoRepository pedidoRepo = mock(PedidoRepository.class);
    private final TelegramNotificacionClienteService telegram = mock(TelegramNotificacionClienteService.class);
    private final CompanyScope companyScope = mock(CompanyScope.class);
    private final UserDetails principal = User.withUsername(CORREO).password("x").roles("CLIENTE").build();
    private SolicitudGarantiaController controller;

    @BeforeEach
    void setUp() {
        controller = new SolicitudGarantiaController();
        ReflectionTestUtils.setField(controller, "solicitudRepo", solicitudRepo);
        ReflectionTestUtils.setField(controller, "usuarioRepo", usuarioRepo);
        ReflectionTestUtils.setField(controller, "productoRepo", productoRepo);
        ReflectionTestUtils.setField(controller, "pedidoRepo", pedidoRepo);
        ReflectionTestUtils.setField(controller, "telegramNotificacion", telegram);
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        when(usuarioRepo.findByCorreo(CORREO)).thenReturn(Optional.of(usuario(USUARIO_ID)));
        when(productoRepo.findByIdForUpdate(PRODUCTO_ID)).thenReturn(Optional.of(producto(PRODUCTO_ID)));
    }

    @Test
    @DisplayName("pedido de otro comprador → 404 genérico y no se guarda")
    void pedidoAjeno404() {
        Pedido ajeno = pedido(OTRO_USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        ajeno.setFechaEntregaReal(hoy().minusDays(3));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(ajeno));

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody().getMessage()).isEqualTo(SolicitudGarantiaController.MSG_PEDIDO_NO_ENCONTRADO);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("pedido propio que no contiene el producto → mismo 404")
    void pedidoSinElProducto404() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, 999L);
        propio.setFechaEntregaReal(hoy().minusDays(3));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody().getMessage()).isEqualTo(SolicitudGarantiaController.MSG_PEDIDO_NO_ENCONTRADO);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("pedido inexistente → mismo 404")
    void pedidoInexistente404() {
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.empty());

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody().getMessage()).isEqualTo(SolicitudGarantiaController.MSG_PEDIDO_NO_ENCONTRADO);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("entregado hace 47 días (fecha_entrega_real) → 400 por plazo")
    void fueraDePlazoConFechaReal400() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(47));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("40 días");
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("histórico: ENTREGADO sin fecha_entrega_real, comprado hace 47 días → 400 (respaldo)")
    void historicoSinFechaRealUsaRespaldo400() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR).minusDays(47));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("histórico: el respaldo prefiere la fecha de envío a la del pedido")
    void historicoRespaldoPrefiereEnvio() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR).minusDays(60));
        propio.setFechaEnvio(LocalDateTime.now(Constants.ZONA_CR).minusDays(10));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        assertThat(controller.crear(body(PEDIDO_ID), principal).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("día 40 exacto → todavía en plazo")
    void dia40EnPlazo() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(40));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        assertThat(controller.crear(body(PEDIDO_ID), principal).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("pedido propio, con el producto y dentro de plazo → 200 y queda ligado al pedido")
    void dentroDePlazo200() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(10));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        ArgumentCaptor<SolicitudGarantia> cap = ArgumentCaptor.forClass(SolicitudGarantia.class);
        verify(solicitudRepo).save(cap.capture());
        assertThat(cap.getValue().getPedido()).isSameAs(propio);
    }

    @Test
    @DisplayName("pedido propio aún no entregado → el plazo no empezó, se acepta")
    void noEntregadoSinPlazo() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENVIADO, PRODUCTO_ID);
        propio.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR).minusDays(60));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        assertThat(controller.crear(body(PEDIDO_ID), principal).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("plazo configurable: con 7 días, una entrega de hace 10 días vence")
    void plazoConfigurable() {
        ReflectionTestUtils.setField(controller, "diasGarantia", 7);
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(10));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        assertThat(controller.crear(body(PEDIDO_ID), principal).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    @DisplayName("pedidoId no numérico → 400")
    void pedidoIdInvalido400() {
        Map<String, Object> b = body(null);
        b.put("pedidoId", "77");

        assertThat(controller.crear(b, principal).getStatusCode().value()).isEqualTo(400);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("sin pedidoId → se mantiene el comportamiento anterior (200, sin pedido)")
    void sinPedido200() {
        ResponseEntity<ResponseDTO> r = controller.crear(body(null), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        ArgumentCaptor<SolicitudGarantia> cap = ArgumentCaptor.forClass(SolicitudGarantia.class);
        verify(solicitudRepo).save(cap.capture());
        assertThat(cap.getValue().getPedido()).isNull();
    }

    // ── S-025: aviso al negocio y estados válidos ────────────────────────────

    @Test
    @DisplayName("S-025: al crear la solicitud se avisa al negocio del producto, con el número de pedido")
    void creaYAvisaAlNegocio() {
        Producto conNegocio = producto(PRODUCTO_ID);
        conNegocio.setNombreProducto("Audífonos");
        conNegocio.setEmpresa(empresa(3L));
        when(productoRepo.findByIdForUpdate(PRODUCTO_ID)).thenReturn(Optional.of(conNegocio));
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setNumeroPedido("HC-77");
        propio.setFechaEntregaReal(hoy().minusDays(2));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));

        assertThat(controller.crear(body(PEDIDO_ID), principal).getStatusCode().value()).isEqualTo(200);
        verify(telegram).notificarGarantiaSolicitada(3L, "Audífonos", "HC-77");
    }

    @Test
    @DisplayName("S-025: producto sin negocio → se guarda igual y no se avisa a nadie")
    void sinNegocioNoAvisa() {
        assertThat(controller.crear(body(null), principal).getStatusCode().value()).isEqualTo(200);
        verify(solicitudRepo).save(any());
        verifyNoInteractions(telegram);
    }

    @Test
    @DisplayName("S-025: si el aviso falla, la solicitud igual queda guardada (200)")
    void avisoFallaNoRompe() {
        Producto conNegocio = producto(PRODUCTO_ID);
        conNegocio.setEmpresa(empresa(3L));
        when(productoRepo.findByIdForUpdate(PRODUCTO_ID)).thenReturn(Optional.of(conNegocio));
        doThrow(new IllegalStateException("bot caído")).when(telegram)
            .notificarGarantiaSolicitada(any(), any(), any());

        assertThat(controller.crear(body(null), principal).getStatusCode().value()).isEqualTo(200);
        verify(solicitudRepo).save(any());
    }

    @Test
    @DisplayName("S-025: el negocio cambia el estado a EN_REVISION con nota")
    void cambiarEstadoValido() {
        SolicitudGarantia s = new SolicitudGarantia();
        when(solicitudRepo.findById(9L)).thenReturn(Optional.of(s));

        ResponseEntity<ResponseDTO> r = controller.cambiarEstado(9L, Map.of("estado", "EN_REVISION", "notasAdmin", " Lo revisamos "));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(s.getEstado()).isEqualTo("EN_REVISION");
        assertThat(s.getNotasAdmin()).isEqualTo("Lo revisamos");
        verify(companyScope).assertCanAccessNullable(any());
    }

    @Test
    @DisplayName("S-025: estado fuera de la lista → 400 y no se guarda")
    void cambiarEstadoInvalido400() {
        SolicitudGarantia s = new SolicitudGarantia();
        when(solicitudRepo.findById(9L)).thenReturn(Optional.of(s));

        ResponseEntity<ResponseDTO> r = controller.cambiarEstado(9L, Map.of("estado", "CUALQUIERA"));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(s.getEstado()).isEqualTo("PENDIENTE");
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("S-025: el texto del aviso no lleva datos del comprador y omite el pedido si no hay")
    void textoAviso() {
        String conPedido = TelegramNotificacionClienteService.textoGarantia("Audífonos", "HC-77");
        assertThat(conPedido).contains("Audífonos").contains("HC-77").doesNotContain("@");
        assertThat(TelegramNotificacionClienteService.textoGarantia("Audífonos", null)).doesNotContain("Pedido:");
    }

    private static Empresa empresa(long id) {
        Empresa e = new Empresa();
        e.setId(id);
        return e;
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static LocalDate hoy() {
        return LocalDate.now(Constants.ZONA_CR);
    }

    private static Map<String, Object> body(Long pedidoId) {
        Map<String, Object> b = new HashMap<>();
        b.put("productoId", PRODUCTO_ID);
        b.put("descripcion", "No enciende");
        if (pedidoId != null) b.put("pedidoId", pedidoId);
        return b;
    }

    private static Usuario usuario(long id) {
        Usuario u = new Usuario();
        u.setId(id);
        return u;
    }

    private static Producto producto(long id) {
        Producto p = new Producto();
        p.setId(id);
        return p;
    }

    /** Forma real: estado ENTREGADO y fecha_entrega_real vacía salvo que el test la ponga. */
    private static Pedido pedido(long usuarioId, String estado, long productoId) {
        Pedido p = new Pedido();
        p.setId(PEDIDO_ID);
        p.setUsuarioFinal(usuario(usuarioId));
        p.setEstadoPedido(estado);
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR).minusDays(50));
        PedidoItem item = new PedidoItem();
        item.setProducto(producto(productoId));
        item.setPedido(p);
        p.setItems(List.of(item));
        return p;
    }
}
