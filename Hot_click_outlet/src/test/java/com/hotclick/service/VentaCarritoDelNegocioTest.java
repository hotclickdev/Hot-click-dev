package com.hotclick.service;

import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Carrito;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CarritoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("VentaService — el carrito de origen es del negocio")
class VentaCarritoDelNegocioTest {

    private static final Long NEGOCIO = 1L;
    private static final Long CARRITO = 50L;

    @Mock private PedidoService pedidoService;
    @Mock private StockService stockService;
    @Mock private ProductoRepository productoRepository;
    @Mock private BodegaRepository bodegaRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private EmpresaRepository empresaRepository;
    @Mock private CarritoRepository carritoRepository;

    @InjectMocks private VentaService service;

    @BeforeEach
    void negocio() {
        when(empresaRepository.findById(NEGOCIO)).thenReturn(Optional.of(new Empresa()));
        when(usuarioRepository.findByCorreo(any())).thenReturn(Optional.of(new Usuario()));
    }

    private static VentaRequestDTO venta() {
        VentaRequestDTO.ItemVentaDTO item = new VentaRequestDTO.ItemVentaDTO();
        item.setProductoId(10L);
        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setCarritoId(CARRITO);
        dto.setItems(List.of(item));
        return dto;
    }

    private void carritoDe(Long empresaId) {
        Empresa empresa = mock(Empresa.class);
        when(empresa.getId()).thenReturn(empresaId);
        Carrito carrito = new Carrito();
        carrito.setEmpresa(empresa);
        when(carritoRepository.findById(CARRITO)).thenReturn(Optional.of(carrito));
    }

    @Test
    void carritoDeOtroNegocio_404SinTocarPedidoNiStock() {
        carritoDe(2L);
        rechazado();
    }

    @Test
    void carritoInexistente_404SinTocarPedidoNiStock() {
        when(carritoRepository.findById(CARRITO)).thenReturn(Optional.empty());
        rechazado();
    }

    /** Sin bodegas configuradas la venta se detiene justo después de validar el carrito. */
    @Test
    void carritoPropioSiguePasando() {
        carritoDe(NEGOCIO);
        assertThatThrownBy(() -> service.crearVenta(venta(), "caja@test.cr", NEGOCIO))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("bodegas");
    }

    private void rechazado() {
        assertThatThrownBy(() -> service.crearVenta(venta(), "caja@test.cr", NEGOCIO))
            .isInstanceOf(RecursoNoEncontradoException.class)
            .hasMessage("Carrito no encontrado");
        verifyNoInteractions(pedidoService, stockService, productoRepository, bodegaRepository);
    }
}
