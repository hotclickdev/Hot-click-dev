package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PedidoDetailMapperClienteTest {

    @Test
    void invitadoDeTiendaMuestraLoQueEscribio() {
        Usuario proxy = new Usuario();
        proxy.setNombre("Invitado");
        Pedido p = new Pedido();
        p.setUsuarioFinal(proxy);
        p.setClienteNombre("Ana Mora");
        p.setClienteTel("00000004");
        assertThat(PedidoDetailMapper.nombreCliente(p)).isEqualTo("Ana Mora");
        assertThat(PedidoDetailMapper.telefonoCliente(p)).isEqualTo("00000004");
    }

    @Test
    void listaResumidaMuestraElNombreEscrito() {
        Usuario cuenta = new Usuario();
        cuenta.setNombre("Invitado");
        Pedido p = new Pedido();
        p.setId(1L);
        p.setUsuarioFinal(cuenta);
        p.setClienteNombre("Ana Mora");
        p.setClienteTel("00000004");
        var repo = org.mockito.Mockito.mock(com.hotclick.repository.PedidoRepository.class);
        org.mockito.Mockito.when(repo.findIdsByEmpresaIdRecientes(org.mockito.ArgumentMatchers.eq(7L),
            org.mockito.ArgumentMatchers.any())).thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(1L)));
        org.mockito.Mockito.when(repo.findAllWithDetailsByIdIn(org.mockito.ArgumentMatchers.any()))
            .thenReturn(java.util.List.of(p));
        PedidoDetailMapper mapper = new PedidoDetailMapper();
        org.springframework.test.util.ReflectionTestUtils.setField(mapper, "pedidoRepository", repo);

        assertThat(mapper.listarResumenPaginadoPorEmpresa(0, 10, 7L))
            .singleElement().extracting(m -> m.get("nombreCliente")).isEqualTo("Ana Mora");
    }

    @Test
    void sinDatosEnElPedidoElNombreEsElDeLaCuentaYElTelefonoNoSale() {
        Usuario u = new Usuario();
        u.setNombre("Luis");
        u.setTelefono("00000008");
        Pedido p = new Pedido();
        p.setUsuarioFinal(u);
        assertThat(PedidoDetailMapper.nombreCliente(p)).isEqualTo("Luis");
        assertThat(PedidoDetailMapper.telefonoCliente(p)).isEmpty();
    }
}
