package com.hotclick.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.producto.ProductoCatalogQueries;
import org.hibernate.LazyInitializationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;
import static org.mockito.Mockito.when;

/**
 * Regresión QA B-14: {@code GET /api/cart/abandoned/recover/{token}} respondía 500 con
 * {@code LazyInitializationException [Empresa#n] - no session}. El controlador llama a
 * {@code itemsConDisponibilidad(json, maxItems)}, que leía {@code Producto.empresa} (LAZY) sin transacción
 * (con {@code spring.jpa.open-in-view=false} no hay sesión de Hibernate fuera del servicio).
 *
 * <p>La prueba pone el servicio detrás del mismo interceptor {@code @Transactional} que usa Spring y entrega una
 * empresa que, como un proxy LAZY de Hibernate, falla si se la toca sin transacción abierta.
 */
@DisplayName("CarritoAbandonadoService - la lectura LAZY del carrito recuperado ocurre dentro de una transacción (B-14)")
class CarritoAbandonadoServiceTransaccionTest {

    /** Gestor de transacciones mínimo: solo recuerda si hay una abierta y con qué definición. */
    private static final class TxEstado implements PlatformTransactionManager {
        int abiertas;
        final List<TransactionDefinition> definiciones = new ArrayList<>();

        boolean hayTransaccion() {
            return abiertas > 0;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            abiertas++;
            definiciones.add(definition);
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            abiertas--;
        }

        @Override
        public void rollback(TransactionStatus status) {
            abiertas--;
        }
    }

    private final ProductoRepository productoRepository = mock(ProductoRepository.class);
    private final TxEstado tx = new TxEstado();
    private CarritoAbandonadoService service;

    @BeforeEach
    void setUp() {
        ProductoCatalogQueries queries = new ProductoCatalogQueries(productoRepository);
        ReflectionTestUtils.setField(queries, "empresaPrincipalId", 1L);
        CarritoAbandonadoService target = new CarritoAbandonadoService();
        ReflectionTestUtils.setField(target, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(target, "productoRepository", productoRepository);
        ReflectionTestUtils.setField(target, "productoCatalogQueries", queries);

        ProxyFactory fabrica = new ProxyFactory(target);
        fabrica.setProxyTargetClass(true);
        fabrica.addAdvice(new TransactionInterceptor(tx, new AnnotationTransactionAttributeSource()));
        service = (CarritoAbandonadoService) fabrica.getProxy();
    }

    /** Empresa que lanza {@code LazyInitializationException} al leerla sin transacción (salvo {@code getId}, como Hibernate). */
    private Empresa empresaLazy(long id) {
        Empresa real = new Empresa();
        real.setId(id);
        real.setNombreEmpresa("Casa Luna S.A.");
        real.setNombreComercial("Casa Luna");
        real.setSlug("casa-luna");
        real.setVisibilidadPublica(true);
        return mock(Empresa.class, withSettings().spiedInstance(real).defaultAnswer(invocation -> {
            if (!tx.hayTransaccion() && !"getId".equals(invocation.getMethod().getName())) {
                throw new LazyInitializationException("could not initialize proxy [Empresa#" + id + "] - no session");
            }
            return invocation.callRealMethod();
        }));
    }

    private void productoActivoConEmpresaLazy() {
        Producto p = new Producto();
        p.setId(10L);
        p.setEstado(1);
        p.setStockActual(5);
        p.setStockReservado(2);
        p.setEmpresa(empresaLazy(7L));
        when(productoRepository.findAllById(anyList())).thenReturn(List.of(p));
    }

    @Test
    @DisplayName("La sobrecarga que usa el controlador de recuperación abre una transacción de solo lectura")
    void sobrecargaDelControladorLeeLaEmpresaDentroDeUnaTransaccion() {
        productoActivoConEmpresaLazy();

        List<CarritoAbandonadoRequestDTO.CartItemDTO> items = service.itemsConDisponibilidad(
            "[{\"productoId\":10,\"cantidad\":1}]", CarritoAbandonadoRequestDTO.MAX_LIST_ITEMS);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).getStock()).isEqualTo(3);
        assertThat(items.get(0).getEmpresaNombre()).isEqualTo("Casa Luna");
        assertThat(tx.definiciones).hasSize(1);
        assertThat(tx.definiciones.get(0).isReadOnly()).isTrue();
        assertThat(tx.hayTransaccion()).as("la transacción se cierra al terminar").isFalse();
    }

    @Test
    @DisplayName("La sobrecarga del scheduler de correos sigue leyendo dentro de una transacción")
    void sobrecargaDelSchedulerLeeLaEmpresaDentroDeUnaTransaccion() {
        productoActivoConEmpresaLazy();

        List<CarritoAbandonadoRequestDTO.CartItemDTO> items =
            service.itemsConDisponibilidad("[{\"productoId\":10,\"cantidad\":1}]");

        assertThat(items.get(0).getEmpresaNombre()).isEqualTo("Casa Luna");
        assertThat(tx.definiciones).hasSize(1);
        assertThat(tx.definiciones.get(0).isReadOnly()).isTrue();
    }
}
