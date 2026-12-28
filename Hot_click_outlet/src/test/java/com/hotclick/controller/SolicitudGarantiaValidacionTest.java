package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudGarantiaRepository;
import com.hotclick.repository.UsuarioRepository;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * La solicitud de garantía valida los datos que recibe (tipos y tope de texto) y no se duplica
 * mientras el comprador tenga una abierta del mismo producto y pedido.
 */
class SolicitudGarantiaValidacionTest {

    private static final String CORREO = "comprador@example.test";
    private static final long USUARIO_ID = 10L;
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
    @DisplayName("descripcion numérica → 400, no 500, y no se guarda")
    void descripcionNumerica400() {
        Map<String, Object> b = body(null);
        b.put("descripcion", 12345);

        ResponseEntity<ResponseDTO> r = controller.crear(b, principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("productoId como texto → 400, no 500")
    void productoIdTexto400() {
        Map<String, Object> b = body(null);
        b.put("productoId", "5");

        ResponseEntity<ResponseDTO> r = controller.crear(b, principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("descripcion de 2001 caracteres → 400 y no se guarda")
    void descripcionLarga400() {
        Map<String, Object> b = body(null);
        b.put("descripcion", "x".repeat(SolicitudGarantiaController.MAX_CARACTERES_TEXTO + 1));

        ResponseEntity<ResponseDTO> r = controller.crear(b, principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("2000");
        verify(solicitudRepo, never()).save(any());
    }

    @Test
    @DisplayName("descripcion de 2000 caracteres exactos → se acepta")
    void descripcionEnElTope200() {
        Map<String, Object> b = body(null);
        b.put("descripcion", "y".repeat(SolicitudGarantiaController.MAX_CARACTERES_TEXTO));

        assertThat(controller.crear(b, principal).getStatusCode().value()).isEqualTo(200);
        verify(solicitudRepo).save(any());
    }

    @Test
    @DisplayName("repetida con pedido: ya hay una abierta del mismo producto y pedido → 400, sin guardar ni avisar")
    void repetidaConPedido400() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(2));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));
        when(solicitudRepo.existeAbierta(USUARIO_ID, PRODUCTO_ID, PEDIDO_ID)).thenReturn(true);

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).isEqualTo("Ya tienes una solicitud abierta para este producto");
        verify(solicitudRepo, never()).save(any());
        verifyNoInteractions(telegram);
    }

    @Test
    @DisplayName("repetida sin pedido: ya hay una abierta sin pedido → 400")
    void repetidaSinPedido400() {
        when(solicitudRepo.existeAbierta(USUARIO_ID, PRODUCTO_ID, null)).thenReturn(true);

        ResponseEntity<ResponseDTO> r = controller.crear(body(null), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).isEqualTo("Ya tienes una solicitud abierta para este producto");
        verify(solicitudRepo, never()).save(any());
        verifyNoInteractions(telegram);
    }

    @Test
    @DisplayName("la anterior se resolvió: la consulta no encuentra abierta → se acepta la nueva")
    void nuevaDespuesDeResuelta200() {
        Pedido propio = pedido(USUARIO_ID, Constants.PEDIDO_ENTREGADO, PRODUCTO_ID);
        propio.setFechaEntregaReal(hoy().minusDays(2));
        when(pedidoRepo.findByIdWithDetails(PEDIDO_ID)).thenReturn(Optional.of(propio));
        when(solicitudRepo.existeAbierta(USUARIO_ID, PRODUCTO_ID, PEDIDO_ID)).thenReturn(false);

        ResponseEntity<ResponseDTO> r = controller.crear(body(PEDIDO_ID), principal);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        ArgumentCaptor<com.hotclick.model.SolicitudGarantia> cap =
            ArgumentCaptor.forClass(com.hotclick.model.SolicitudGarantia.class);
        verify(solicitudRepo).save(cap.capture());
        assertThat(cap.getValue().getPedido()).isSameAs(propio);
    }

    @Test
    @DisplayName("nota del negocio de 2001 caracteres → 400 y no se guarda")
    void notaLarga400() {
        com.hotclick.model.SolicitudGarantia s = new com.hotclick.model.SolicitudGarantia();
        when(solicitudRepo.findById(9L)).thenReturn(Optional.of(s));

        ResponseEntity<ResponseDTO> r = controller.cambiarEstado(9L, Map.of(
            "notasAdmin", "n".repeat(SolicitudGarantiaController.MAX_CARACTERES_TEXTO + 1)));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).contains("2000");
        assertThat(s.getNotasAdmin()).isNull();
        verify(solicitudRepo, never()).save(any());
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
