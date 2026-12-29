package com.hotclick.service.analytics;

import com.hotclick.model.AtribucionPedido;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.AdsGastoDiarioRepository;
import com.hotclick.repository.AdsInsightDiarioRepository;
import com.hotclick.repository.AtribucionPedidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * resumen/LTV con periodo fijo (2026-01-01..2026-01-31): el cálculo de LTV90 usa
 * UNA sola consulta batch de pedidos (findByUsuarioFinalIdInWithItems) en vez de
 * una por cliente, y devuelve el mismo valor que el cálculo por cliente.
 */
@ExtendWith(MockitoExtension.class)
class AdsMetricasServiceTest {

    private static final Long EMPRESA_ID = 5L;
    private static final LocalDate DESDE = LocalDate.of(2026, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 1, 31);

    @Mock AtribucionPedidoRepository atribucionRepo;
    @Mock AdsGastoDiarioRepository gastoRepo;
    @Mock AdsInsightDiarioRepository insightRepo;
    @Mock PedidoRepository pedidoRepository;
    @Mock EmpresaRepository empresaRepository;

    AdsMetricasService service;

    @BeforeEach
    void setUp() {
        service = new AdsMetricasService(atribucionRepo, gastoRepo, insightRepo, pedidoRepository, empresaRepository);
    }

    private Empresa empresa() {
        Empresa e = new Empresa();
        e.setId(EMPRESA_ID);
        return e;
    }

    private Usuario usuario(Long id) {
        Usuario u = new Usuario();
        u.setId(id);
        return u;
    }

    private Pedido pedido(Long id, Usuario u, String estado, int total, String fecha) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setUsuarioFinal(u);
        p.setEmpresa(empresa());
        p.setEstadoPedido(estado);
        p.setTotalPedido(total);
        p.setFechaPedido(LocalDateTime.parse(fecha));
        return p;
    }

    private AtribucionPedido atribucion(Pedido p) {
        AtribucionPedido a = new AtribucionPedido();
        a.setPedido(p);
        a.setLastUtmCampaign("C1");
        return a;
    }

    @Test
    @DisplayName("resumen: LTV90 con periodo fijo usa 1 consulta batch y valor idéntico al cálculo por cliente")
    void resumenLtv90UnaConsultaBatch() {
        Usuario uA = usuario(1L);
        Usuario uB = usuario(2L);

        Pedido pA1 = pedido(11L, uA, "PAGADO", 10000, "2026-01-05T10:00:00");   // atribuido, primer pedido
        Pedido pA2 = pedido(12L, uA, "PAGADO", 5000, "2026-02-20T10:00:00");    // dentro de 90 días
        Pedido pA3 = pedido(13L, uA, "PAGADO", 7000, "2026-04-10T10:00:00");    // fuera de 90 días
        Pedido pA4 = pedido(14L, uA, "ANULADO", 999, "2026-01-06T10:00:00");    // estado no pagado
        Pedido pB1 = pedido(21L, uB, "PAGADO", 20000, "2026-01-05T10:00:00");   // atribuido, primer pedido
        Pedido pB2 = pedido(22L, uB, "PAGADO", 1000, "2026-03-01T10:00:00");    // dentro de 90 días

        List<Pedido> pedidosA = List.of(pA1, pA2, pA3, pA4);
        List<Pedido> pedidosB = List.of(pB1, pB2);
        List<Pedido> todos = new ArrayList<>(pedidosA);
        todos.addAll(pedidosB);

        when(atribucionRepo.findPagadosEnPeriodo(eq(EMPRESA_ID), any(), any()))
            .thenReturn(List.of(atribucion(pA1), atribucion(pB1), atribucion(pA4)));
        when(pedidoRepository.findByUsuarioFinalIdWithItems(1L)).thenReturn(pedidosA);
        when(pedidoRepository.findByUsuarioFinalIdWithItems(2L)).thenReturn(pedidosB);
        when(pedidoRepository.findByUsuarioFinalIdInWithItems(anyCollection())).thenReturn(todos);

        Map<String, Object> out = service.resumen(EMPRESA_ID, DESDE, HASTA, 7);

        assertEquals(2, out.get("nuevosClientes"));
        // Cliente A: 10000 + 5000 (pA3 fuera de ventana, pA4 anulado). Cliente B: 20000 + 1000. (15000 + 21000) / 2 = 18000
        assertEquals(18000, out.get("ltv90"));
        verify(pedidoRepository, times(1)).findByUsuarioFinalIdInWithItems(anyCollection());
    }
}
