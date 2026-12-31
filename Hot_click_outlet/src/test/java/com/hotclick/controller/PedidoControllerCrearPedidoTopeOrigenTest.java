package com.hotclick.controller;

import com.hotclick.dto.CrearPedidoRequest;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.OrigenPedido;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.PedidoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PedidoControllerCrearPedidoTopeOrigenTest {

    private PedidoService pedidoService;
    private CompanyScope companyScope;
    private EmpresaRepository empresaRepository;
    private ProductoRepository productoRepository;
    private PedidoController controller;

    @BeforeEach
    void setUp() {
        pedidoService = mock(PedidoService.class);
        companyScope = mock(CompanyScope.class);
        empresaRepository = mock(EmpresaRepository.class);
        productoRepository = mock(ProductoRepository.class);
        controller = new PedidoController();
        ReflectionTestUtils.setField(controller, "pedidoService", pedidoService);
        ReflectionTestUtils.setField(controller, "companyScope", companyScope);
        ReflectionTestUtils.setField(controller, "empresaRepository", empresaRepository);
        ReflectionTestUtils.setField(controller, "productoRepository", productoRepository);
    }

    private static CrearPedidoRequest pedidoConItems(int n) {
        List<CrearPedidoRequest.Item> items = LongStream.rangeClosed(1, n)
            .mapToObj(i -> new CrearPedidoRequest.Item(new CrearPedidoRequest.Referencia(i), 1))
            .toList();
        return new CrearPedidoRequest(null, null, null, null, items, null, null, null, null, null, null);
    }

    private void stubProductos() {
        stubProductos(100, 60);
    }

    private void stubProductos(int precioVenta, int precioCompra) {
        com.hotclick.model.Empresa emp = new com.hotclick.model.Empresa();
        emp.setId(1L);
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(1L);
        when(empresaRepository.findById(1L)).thenReturn(Optional.of(emp));
        when(productoRepository.findByIdAndEmpresaId(any(), org.mockito.ArgumentMatchers.eq(1L))).thenAnswer(inv -> {
            Producto prod = new Producto();
            prod.setId(inv.getArgument(0));
            prod.setPrecioVenta(precioVenta);
            prod.setPrecioCompra(precioCompra);
            return Optional.of(prod);
        });
        when(pedidoService.crearPedido(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void masDelTopeDevuelve400SinTocarBd() {
        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConItems(PaymentCheckoutRequest.MAX_ITEMS + 1));

        assertEquals(400, r.getStatusCode().value());
        assertTrue(r.getBody().getMessage().contains("más de 50 productos distintos"));
        verifyNoInteractions(productoRepository, pedidoService, empresaRepository, companyScope);
    }

    @Test
    void justoEnElTopePasaElChequeo() {
        stubProductos();

        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConItems(PaymentCheckoutRequest.MAX_ITEMS));

        assertEquals(200, r.getStatusCode().value());
        verify(pedidoService).crearPedido(any(Pedido.class));
    }

    @Test
    void elPedidoNaceManualYConIdsNulos() {
        stubProductos();

        controller.crearPedido(pedidoConItems(1));

        ArgumentCaptor<Pedido> cap = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoService).crearPedido(cap.capture());
        assertEquals(OrigenPedido.MANUAL.codigo(), cap.getValue().getOrigen());
        assertNull(cap.getValue().getId());
        assertNull(cap.getValue().getItems().get(0).getId());
    }

    private CrearPedidoRequest pedidoConCantidad(int cantidad) {
        return new CrearPedidoRequest(null, null, null, null,
            List.of(new CrearPedidoRequest.Item(new CrearPedidoRequest.Referencia(1L), cantidad)),
            null, null, null, null, null, null);
    }

    @Test
    void cantidadCeroSeRechazaSinCrear() {
        stubProductos();

        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConCantidad(0));

        assertEquals(400, r.getStatusCode().value());
        assertTrue(r.getBody().getMessage().contains("al menos 1"));
        verify(pedidoService, org.mockito.Mockito.never()).crearPedido(any());
    }

    @Test
    void cantidadExcesivaSeRechazaSinCrear() {
        stubProductos();

        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConCantidad(CrearPedidoRequest.MAX_CANTIDAD + 1));

        assertEquals(400, r.getStatusCode().value());
        assertTrue(r.getBody().getMessage().contains("demasiado alta"));
        verify(pedidoService, org.mockito.Mockito.never()).crearPedido(any());
    }

    @Test
    void desbordamientoDeTotalDevuelve400() {
        stubProductos(Integer.MAX_VALUE, 0);

        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConCantidad(2));

        assertEquals(400, r.getStatusCode().value());
        assertEquals("Total del pedido fuera de rango", r.getBody().getMessage());
        verify(pedidoService, org.mockito.Mockito.never()).crearPedido(any());
    }

    @Test
    void errorDeBaseNoDevuelveLaFilaRechazada() {
        stubProductos();
        when(pedidoService.crearPedido(any())).thenThrow(
            new org.springframework.dao.DataIntegrityViolationException("Failing row contains (Ana, 8888-0000)"));

        ResponseEntity<ResponseDTO> r = controller.crearPedido(pedidoConItems(1));

        assertEquals(400, r.getStatusCode().value());
        assertEquals("No se pudo crear el pedido.", r.getBody().getMessage());
    }
}
