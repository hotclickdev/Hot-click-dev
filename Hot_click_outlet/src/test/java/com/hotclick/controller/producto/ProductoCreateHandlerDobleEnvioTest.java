package com.hotclick.controller.producto;

import com.hotclick.config.CacheConfig;
import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.TenantService;
import com.hotclick.service.producto.EmpresaDestinoAlta;
import com.hotclick.service.producto.ProductoAltaService;
import com.hotclick.service.producto.ProductoApprovalService;
import com.hotclick.service.producto.ProductoIdempotencyService;
import com.hotclick.service.producto.ProductoRequestSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("N-032 - Doble envío del alta de producto")
class ProductoCreateHandlerDobleEnvioTest {

    private static final long EMPRESA = 7L;

    private final ProductoAltaService alta = mock(ProductoAltaService.class);
    private final TenantService tenant = mock(TenantService.class);
    private final EmpresaDestinoAlta destino = mock(EmpresaDestinoAlta.class);
    private final ProductoCreateHandler handler = new ProductoCreateHandler();
    private final ProductoRequestDTO dto = new ProductoRequestDTO();
    private ProductoApprovalService.ProductoCreationResult creado;

    @BeforeEach
    void preparar() {
        Empresa empresa = new Empresa();
        empresa.setId(EMPRESA);
        when(destino.resolver(any())).thenReturn(empresa);
        Producto p = new Producto();
        p.setId(100L);
        p.setNombreProducto("PRUEBA QA");
        creado = new ProductoApprovalService.ProductoCreationResult("Producto creado", p);
        when(alta.crearYPublicar(any(), any(), any())).thenReturn(creado);

        ReflectionTestUtils.setField(handler, "productoAltaService", alta);
        ReflectionTestUtils.setField(handler, "tenantService", tenant);
        ReflectionTestUtils.setField(handler, "empresaDestinoAlta", destino);
        ReflectionTestUtils.setField(handler, "productoRequestSanitizer", new ProductoRequestSanitizer());
        ReflectionTestUtils.setField(handler, "auditoriaAdminRegistroService", mock(AuditoriaAdminRegistroService.class));
        ReflectionTestUtils.setField(handler, "productoIdempotencyService",
            new ProductoIdempotencyService(new CacheConfig().cacheManager()));
    }

    private int crear(String clave) {
        return handler.crearProducto(dto, clave, null).getStatusCode().value();
    }

    @Test
    @DisplayName("el segundo envío con la misma clave responde 409 y no crea otro producto")
    void segundoEnvio409() {
        assertThat(crear("k1")).isEqualTo(200);
        assertThat(crear("k1")).isEqualTo(409);
        verify(alta, times(1)).crearYPublicar(any(), any(), any());
    }

    @Test
    @DisplayName("un envío que llega mientras el primero sigue guardando también responde 409")
    void envioDuranteElAltaEnCurso() {
        int[] segundo = new int[1];
        when(alta.crearYPublicar(any(), any(), any())).thenAnswer(inv -> {
            segundo[0] = crear("k2");
            return creado;
        });

        assertThat(crear("k2")).isEqualTo(200);
        assertThat(segundo[0]).isEqualTo(409);
        verify(alta, times(1)).crearYPublicar(any(), any(), any());
    }

    @Test
    @DisplayName("si el alta falla, la misma clave puede reintentarse")
    void falloLiberaLaClave() {
        when(alta.crearYPublicar(any(), any(), any()))
            .thenThrow(new IllegalArgumentException("Debe seleccionar una categoría"))
            .thenReturn(creado);

        assertThat(crear("k3")).isEqualTo(400);
        assertThat(crear("k3")).isEqualTo(200);
    }

    @Test
    @DisplayName("si el límite del plan corta el alta, la clave queda libre")
    void limiteDelPlanLiberaLaClave() {
        doThrow(new IllegalStateException("limite")).doNothing().when(tenant).verificarLimiteProductos(EMPRESA);

        assertThatThrownBy(() -> crear("k4")).isInstanceOf(IllegalStateException.class);
        assertThat(crear("k4")).isEqualTo(200);
    }

    @Test
    @DisplayName("claves distintas, o sin clave, son altas independientes")
    void altasIndependientes() {
        assertThat(crear("k5")).isEqualTo(200);
        assertThat(crear("k6")).isEqualTo(200);
        assertThat(crear(null)).isEqualTo(200);
        assertThat(crear(null)).isEqualTo(200);
        verify(alta, times(4)).crearYPublicar(any(), any(), any());
    }
}
