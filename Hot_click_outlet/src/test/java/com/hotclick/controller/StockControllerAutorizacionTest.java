package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.stock.AjusteEntradaRequest;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.StockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** SEC-02: /api/stock solo para la empresa duenia del producto (o ADMIN). */
@DisplayName("[SEC-02] StockController: rol y empresa del producto")
class StockControllerAutorizacionTest {

    private StockService stockService;
    private ProductoRepository productoRepository;
    private CompanyScope companyScope;
    private StockController controller;
    private final UserDetails yo = User.withUsername("duenio@test.cr").password("x").roles("EMPRENDEDOR").build();

    @BeforeEach
    void setUp() {
        stockService = mock(StockService.class);
        productoRepository = mock(ProductoRepository.class);
        companyScope = mock(CompanyScope.class);
        controller = new StockController(stockService, productoRepository, companyScope);
        when(productoRepository.findEmpresaIdByProductoId(10L)).thenReturn(Optional.of(1L));
        when(productoRepository.existsById(10L)).thenReturn(true);
    }

    @Test
    @DisplayName("La clase exige rol ADMIN o EMPRENDEDOR")
    void exigeRol() {
        PreAuthorize pa = StockController.class.getAnnotation(PreAuthorize.class);
        assertThat(pa).isNotNull();
        assertThat(pa.value()).isEqualTo("hasAnyRole('ADMIN','EMPRENDEDOR')");
    }

    @Test
    @DisplayName("Duenio: historial 200 y ajuste 200")
    void duenio_200() {
        when(stockService.historialPorProducto(10L, 0, 50)).thenReturn(Page.empty());
        assertThat(controller.historial(10L, 0, 50).getStatusCode().value()).isEqualTo(200);
        assertThat(controller.ajustarEntrada(10L, new AjusteEntradaRequest(3, null), yo).getStatusCode().value()).isEqualTo(200);
        verify(stockService).ajustarEntrada(10L, 3, "", "duenio@test.cr");
    }

    @Test
    @DisplayName("Otra empresa: 404 identico a inexistente y no toca el stock ni lee el historial")
    void otraEmpresa_404Uniforme() {
        doThrow(new TenantAccessDeniedException("Acceso denegado: el recurso pertenece a otra empresa"))
            .when(companyScope).assertCanAccessNullable(1L);
        ResponseEntity<ResponseDTO> hAjena = controller.historial(10L, 0, 50);
        ResponseEntity<ResponseDTO> aAjena = controller.ajustarEntrada(10L, new AjusteEntradaRequest(3, null), yo);
        assertThat(hAjena.getStatusCode().value()).isEqualTo(404);
        assertThat(aAjena.getStatusCode().value()).isEqualTo(404);
        verify(stockService, never()).historialPorProducto(anyLong(), anyInt(), anyInt());
        verify(stockService, never()).ajustarEntrada(anyLong(), anyInt(), anyString(), anyString());
    }

    @Test
    @DisplayName("Producto inexistente: 404 con el mismo estado y mensaje que otra empresa")
    void inexistente_404() {
        when(productoRepository.findEmpresaIdByProductoId(99L)).thenReturn(Optional.empty());
        when(productoRepository.existsById(99L)).thenReturn(false);
        ResponseEntity<ResponseDTO> hInex = controller.historial(99L, 0, 50);
        ResponseEntity<ResponseDTO> aInex = controller.ajustarEntrada(99L, new AjusteEntradaRequest(3, null), yo);
        assertThat(hInex.getStatusCode().value()).isEqualTo(404);
        assertThat(hInex.getBody().getMessage()).isEqualTo(StockController.PRODUCTO_NO_ENCONTRADO).doesNotContain("otra empresa");
        assertThat(hInex.getBody().getData()).isNull();
        assertThat(aInex.getStatusCode().value()).isEqualTo(404);
        assertThat(aInex.getBody().getMessage()).isEqualTo(StockController.PRODUCTO_NO_ENCONTRADO);
        assertThat(aInex.getBody().getData()).isNull();
        verify(companyScope, never()).assertCanAccessNullable(any());
    }
}
