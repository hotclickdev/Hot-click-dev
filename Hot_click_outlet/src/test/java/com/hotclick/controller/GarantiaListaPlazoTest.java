package com.hotclick.controller;

import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("S-030: la lista de garantías usa el mismo plazo que valida la solicitud")
class GarantiaListaPlazoTest {

    @SuppressWarnings("unchecked")
    private Map<String, Object> primeraFila(int garantiaProducto, Integer diasDesdeEntrega, boolean sinFechaReal) {
        PedidoRepository pedidoRepo = mock(PedidoRepository.class);
        UsuarioRepository usuarioRepo = mock(UsuarioRepository.class);
        Usuario u = new Usuario();
        u.setId(5L);
        when(usuarioRepo.findByCorreo("a@x.com")).thenReturn(Optional.of(u));
        Producto prod = new Producto();
        prod.setId(143L);
        prod.setGarantiaDias(garantiaProducto);
        PedidoItem item = new PedidoItem();
        item.setProducto(prod);
        Pedido pedido = new Pedido();
        pedido.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        LocalDate entrega = LocalDate.now(Constants.ZONA_CR).minusDays(diasDesdeEntrega);
        if (sinFechaReal) pedido.setFechaPedido(entrega.atStartOfDay());
        else pedido.setFechaEntregaReal(entrega);
        pedido.setItems(List.of(item));
        when(pedidoRepo.findEntregadosConItemsByUsuarioId(5L)).thenReturn(List.of(pedido));
        GarantiaController c = new GarantiaController();
        ReflectionTestUtils.setField(c, "pedidoRepo", pedidoRepo);
        ReflectionTestUtils.setField(c, "usuarioRepo", usuarioRepo);
        UserDetails ud = mock(UserDetails.class);
        when(ud.getUsername()).thenReturn("a@x.com");
        var resp = c.misGarantias(ud);
        List<Map<String, Object>> lista = (List<Map<String, Object>>) resp.getBody().getData();
        return lista.isEmpty() ? null : lista.get(0);
    }

    @Test
    @DisplayName("30 días de garantía y 35 de entrega: sigue activa (plazo efectivo 40)")
    void treintaDiasYTreintaYCinco() {
        Map<String, Object> fila = primeraFila(30, 35, false);
        assertThat(fila).isNotNull();
        assertThat(fila.get("activa")).isEqualTo(true);
        assertThat(fila.get("diasRestantes")).isEqualTo(5L);
    }

    @Test
    @DisplayName("producto sin garantía propia (0) usa el mínimo legal")
    void sinGarantiaPropia() {
        Map<String, Object> fila = primeraFila(0, 10, false);
        assertThat(fila).isNotNull();
        assertThat(fila.get("activa")).isEqualTo(true);
    }

    @Test
    @DisplayName("pedido entregado sin fecha_entrega_real usa la fecha del pedido como base")
    void sinFechaReal() {
        Map<String, Object> fila = primeraFila(30, 10, true);
        assertThat(fila).isNotNull();
        assertThat(fila.get("activa")).isEqualTo(true);
    }

    @Test
    @DisplayName("365 días de garantía y 60 de entrega: activa con 305 restantes")
    void anio() {
        Map<String, Object> fila = primeraFila(365, 60, false);
        assertThat(fila.get("diasRestantes")).isEqualTo(305L);
    }
}
