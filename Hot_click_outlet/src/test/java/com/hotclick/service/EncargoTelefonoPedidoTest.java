package com.hotclick.service;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EncargoPersonalizadoRepository;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EncargoTelefonoPedidoTest {

    @Test
    void elEncargoDeUnInvitadoGuardaElTelefonoDelPedido() {
        Usuario cuenta = new Usuario();
        cuenta.setNombre("Cuenta");
        cuenta.setTelefono("61111111");
        Pedido pedido = new Pedido();
        pedido.setUsuarioFinal(cuenta);
        pedido.setClienteNombre("Nombre escrito");
        pedido.setClienteTel("70000000");
        Producto producto = new Producto();
        producto.setEsPersonalizado(true);
        ProductoRepository productos = mock(ProductoRepository.class);
        when(productos.findById(10L)).thenReturn(Optional.of(producto));
        EncargoPersonalizadoRepository encargos = mock(EncargoPersonalizadoRepository.class);
        EncargoService service = mock(EncargoService.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "productoRepo", productos);
        ReflectionTestUtils.setField(service, "encargoRepo", encargos);
        PaymentCheckoutRequest.ItemDTO item = new PaymentCheckoutRequest.ItemDTO();
        item.setProductoId(10L);
        item.setPersonalizacion(new PaymentCheckoutRequest.PersonalizacionDTO());

        service.crearEncargosDesdeCheckout(pedido, List.of(item), cuenta);

        ArgumentCaptor<EncargoPersonalizado> guardado = ArgumentCaptor.forClass(EncargoPersonalizado.class);
        verify(encargos).save(guardado.capture());
        assertThat(guardado.getValue().getTelefono()).isEqualTo("70000000");
    }
}
