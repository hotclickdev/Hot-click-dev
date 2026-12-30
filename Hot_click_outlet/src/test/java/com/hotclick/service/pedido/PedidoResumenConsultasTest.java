package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PedidoResumenConsultasTest {

    @Mock private PedidoRepository repo;

    private PedidoDetailMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new PedidoDetailMapper();
        org.springframework.test.util.ReflectionTestUtils.setField(mapper, "pedidoRepository", repo);
    }

    private Pedido pedido(long id, String numeroPedido, String clienteNombre, String correo) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setNumeroPedido(numeroPedido);
        p.setFechaPedido(LocalDateTime.of(2026, 12, 28, 10, 0).minusMinutes(id));
        p.setEstadoPedido("PENDIENTE");
        p.setTotalPedido(10_000 + (int) id);
        p.setMetodoPago("SINPE");
        p.setMetodoEnvio("RETIRO");
        p.setOrigen("TIENDA");
        p.setCostoEnvio(1_500);
        p.setClienteNombre(clienteNombre);
        Usuario cuenta = new Usuario();
        cuenta.setCorreo(correo);
        p.setUsuarioFinal(cuenta);
        return p;
    }

    private void idsDelNegocio(Long empresaId, List<Long> ids) {
        when(repo.findIdsByEmpresaIdRecientes(eq(empresaId), any())).thenReturn(new PageImpl<>(ids));
        when(repo.findIdsRecientes(any())).thenReturn(new PageImpl<>(ids));
    }

    @Test
    void clientesEnUnaConsultaAunqueSeanVarios() {
        // ids del negocio en su orden reciente; el fetch los puede devolver en otro orden.
        idsDelNegocio(7L, List.of(3L, 1L, 2L));
        when(repo.findAllWithDetailsByIdIn(any())).thenReturn(List.of(
            pedido(1L, "PV-1", "Luis", "luis@x.com"),
            pedido(3L, "PV-3", "Ana Mora", "ana@x.com"),
            pedido(2L, "PV-2", "Beto", "beto@x.com")));

        List<Map<String, Object>> resumen = mapper.listarResumenPaginadoPorEmpresa(0, 300, 7L);

        verify(repo, times(1)).findIdsByEmpresaIdRecientes(eq(7L), any());
        verify(repo, times(1)).findAllWithDetailsByIdIn(any());
        verify(repo, never()).findByEmpresaIdOrderByFechaPedidoDesc(any(), any());
        verify(repo, never()).findAllByOrderByFechaPedidoDesc(any());
        assertThat(resumen).extracting(m -> m.get("id")).containsExactly(3L, 1L, 2L);
    }

    @Test
    void mismosCamposYValoresQueAntes() {
        idsDelNegocio(7L, List.of(5L));
        when(repo.findAllWithDetailsByIdIn(any())).thenReturn(List.of(pedido(5L, "PV-5", "Ana Mora", "ana@x.com")));

        Map<String, Object> m = mapper.listarResumenPaginadoPorEmpresa(0, 300, 7L).get(0);

        assertThat(m).containsOnlyKeys("id", "numeroPedido", "fechaCreacion", "estado", "total", "metodoPago",
            "metodoEnvio", "origen", "costoEnvio", "nombreCliente", "clienteCorreo", "items");
        assertThat(m)
            .containsEntry("id", 5L)
            .containsEntry("numeroPedido", "PV-5")
            .containsEntry("fechaCreacion", LocalDateTime.of(2026, 12, 28, 10, 0).minusMinutes(5))
            .containsEntry("estado", "PENDIENTE")
            .containsEntry("total", 10_005)
            .containsEntry("metodoPago", "SINPE")
            .containsEntry("metodoEnvio", "RETIRO")
            .containsEntry("origen", "TIENDA")
            .containsEntry("costoEnvio", 1_500)
            .containsEntry("nombreCliente", "Ana Mora")
            .containsEntry("clienteCorreo", "ana@x.com")
            .containsEntry("items", List.of());
    }

    @Test
    void paginaVaciaNoConsultaElDetalle() {
        when(repo.findIdsByEmpresaIdRecientes(eq(7L), any())).thenReturn(new PageImpl<>(List.of()));

        assertThat(mapper.listarResumenPaginadoPorEmpresa(0, 300, 7L)).isEmpty();
        verify(repo, never()).findAllWithDetailsByIdIn(any());
    }

    @Test
    void limitesDePaginaYOrdenReciente() {
        idsDelNegocio(7L, List.of(1L));
        when(repo.findAllWithDetailsByIdIn(any())).thenReturn(List.of(pedido(1L, "PV-1", "Luis", "luis@x.com")));
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);

        mapper.listarResumenPaginadoPorEmpresa(-5, 0, 7L);
        verify(repo).findIdsByEmpresaIdRecientes(eq(7L), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(1);
        assertThat(pageable.getValue().getPageNumber()).isZero();

        mapper.listarResumenPaginadoPorEmpresa(2, 5_000, 7L);
        verify(repo, times(2)).findIdsByEmpresaIdRecientes(eq(7L), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(PedidoDetailMapper.TOPE_LISTA_SIN_PAGINAR);

        mapper.listarResumenPaginadoPorEmpresa(0, 300, 7L);
        verify(repo, times(3)).findIdsByEmpresaIdRecientes(eq(7L), pageable.capture());
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by("fechaPedido").descending());
    }

    @Test
    void sinEmpresaUsaLaConsultaGlobal() {
        idsDelNegocio(null, List.of(4L));
        when(repo.findAllWithDetailsByIdIn(any())).thenReturn(List.of(pedido(4L, "PV-4", "Beto", "beto@x.com")));

        assertThat(mapper.listarResumenPaginadoPorEmpresa(0, 300, null))
            .singleElement().extracting(m -> m.get("id")).isEqualTo(4L);
        verify(repo, times(1)).findIdsRecientes(any());
        verify(repo, never()).findIdsByEmpresaIdRecientes(any(), any());
    }
}
