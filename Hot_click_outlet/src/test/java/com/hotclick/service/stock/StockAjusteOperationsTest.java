package com.hotclick.service.stock;

import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Producto;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** El Producto leído con FOR UPDATE se refresca desde la fila bloqueada: la copia en sesión L1
 *  puede estar stale (stockActual/stockReservado/@Version viejos) si ya se había cargado antes. */
@ExtendWith(MockitoExtension.class)
@DisplayName("[Stock] StockAjusteOperations: refresh bajo FOR UPDATE")
class StockAjusteOperationsTest {

    @Mock private ProductoRepository productoRepository;
    @Mock private MovimientoStockRepository movimientoStockRepository;
    @Mock private StockMovimientoSupport movimientoSupport;
    @Mock private EntityManager entityManager;
    @InjectMocks private StockAjusteOperations ops;

    private Producto productoEnSesion(int stock) {
        Producto p = new Producto();
        p.setId(10L);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setStockActual(stock);
        when(productoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(p));
        when(entityManager.contains(p)).thenReturn(true);
        when(movimientoSupport.buildMovimiento(any(), any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(),
            any(), any())).thenReturn(new MovimientoStock());
        return p;
    }

    @Test
    @DisplayName("ajustarEntrada: refresca el producto bloqueado cuando hay EntityManager")
    void ajustarEntrada_refresca() {
        Producto p = productoEnSesion(5);
        ops.ajustarEntrada(this, 10L, 3, "repos", "ref", "PEDIDO", 50L, "a@b.cr");
        verify(entityManager).refresh(p);
        assertThat(p.getStockActual()).isEqualTo(8);
    }

    @Test
    @DisplayName("ajustarAExistencia: refresca el producto bloqueado cuando hay EntityManager")
    void ajustarAExistencia_refresca() {
        Producto p = productoEnSesion(5);
        ops.ajustarAExistencia(this, 10L, 9, "conteo", "a@b.cr");
        verify(entityManager).refresh(p);
        assertThat(p.getStockActual()).isEqualTo(9);
    }

    @Test
    @DisplayName("ajustarPorDelta: refresca el producto bloqueado cuando hay EntityManager")
    void ajustarPorDelta_refresca() {
        Producto p = productoEnSesion(5);
        ops.ajustarPorDelta(this, 10L, 4, "delta", "edicion", "a@b.cr");
        verify(entityManager).refresh(p);
        assertThat(p.getStockActual()).isEqualTo(9);
    }

    @Test
    @DisplayName("Sin EntityManager (pruebas fuera de Spring): mismo comportamiento, sin NPE")
    void sinEntityManager_funciona() {
        StockAjusteOperations sinEm = new StockAjusteOperations();
        Producto p = new Producto();
        p.setId(10L);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setStockActual(5);
        when(productoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(p));
        when(movimientoSupport.buildMovimiento(any(), any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(),
            any(), any())).thenReturn(new MovimientoStock());
        ReflectionTestUtils.setField(sinEm, "productoRepository", productoRepository);
        ReflectionTestUtils.setField(sinEm, "movimientoStockRepository", movimientoStockRepository);
        ReflectionTestUtils.setField(sinEm, "movimientoSupport", movimientoSupport);
        sinEm.ajustarEntrada(this, 10L, 3, "repos", "ref", "PEDIDO", 50L, "a@b.cr");
        verifyNoInteractions(entityManager);
        assertThat(p.getStockActual()).isEqualTo(8);
    }
}
