package com.hotclick.service;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** La venta manual usa la misma regla de cliente que la caja: solo la cartera del negocio. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("VentaService — el cliente debe ser de la cartera del negocio")
class VentaClienteDelNegocioTest {

    private static final Long NEGOCIO = 1L;

    @Mock private PedidoService pedidoService;
    @Mock private StockService stockService;
    @Mock private ProductoRepository productoRepository;
    @Mock private BodegaRepository bodegaRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private EmpresaRepository empresaRepository;
    @Mock private CrmAccessGuard crmAccessGuard;

    @InjectMocks private VentaService service;

    @BeforeEach
    void negocio() {
        when(empresaRepository.findById(NEGOCIO)).thenReturn(Optional.of(new Empresa()));
        when(usuarioRepository.findById(any())).thenReturn(Optional.of(new Usuario()));
    }

    private static VentaRequestDTO venta(Long clienteId) {
        VentaRequestDTO.ItemVentaDTO item = new VentaRequestDTO.ItemVentaDTO();
        item.setProductoId(10L);
        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setClienteId(clienteId);
        dto.setItems(List.of(item));
        return dto;
    }

    @Test
    void clienteFueraDeLaCartera_404SinTocarPedidoNiStock() {
        assertThatThrownBy(() -> service.crearVenta(venta(77L), "caja@test.cr", NEGOCIO))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Cliente no encontrado");
        verifyNoInteractions(pedidoService, stockService, productoRepository, bodegaRepository);
    }

    @Test
    void clienteDeLaCarteraYMostradorSiguenPasando() {
        when(crmAccessGuard.clientePerteneceAEmpresa(any(), any())).thenReturn(true);
        sigueHastaLaBodega(77L);
        when(crmAccessGuard.clientePerteneceAEmpresa(any(), any())).thenReturn(false);
        sigueHastaLaBodega(Constants.ID_USUARIO_MOSTRADOR);
    }

    /** Sin bodegas configuradas la venta se detiene justo después de resolver el cliente. */
    private void sigueHastaLaBodega(Long clienteId) {
        assertThatThrownBy(() -> service.crearVenta(venta(clienteId), "caja@test.cr", NEGOCIO))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("bodegas");
    }
}
