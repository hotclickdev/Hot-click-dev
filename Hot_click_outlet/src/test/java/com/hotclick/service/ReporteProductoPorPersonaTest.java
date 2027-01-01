package com.hotclick.service;

import com.hotclick.dto.ReporteProductoCreateRequest;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.ReporteProducto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.ReporteProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ReporteProductoService — un reporte pendiente por persona")
class ReporteProductoPorPersonaTest {

    @Mock ReporteProductoRepository repo;
    @Mock ProductoRepository productoRepository;
    @Mock CompanyScope companyScope;
    @Mock InputSanitizer sanitizer;
    @Mock ModeracionAdminAvisoService moderacionAdminAvisoService;
    @Mock ModeracionAvisoService moderacionAvisoService;
    @Mock com.hotclick.service.producto.ProductoCacheEvictor cacheEvictor;
    @InjectMocks ReporteProductoService service;

    private final List<ReporteProducto> filas = new ArrayList<>();
    private Producto producto;
    private Usuario actual;

    @BeforeEach
    void setUp() {
        Empresa empresa = new Empresa();
        empresa.setId(44L);
        producto = new Producto();
        producto.setId(10L);
        producto.setNombreProducto("Audífonos QA");
        producto.setVisibleCatalogo(true);
        producto.setEmpresa(empresa);

        when(companyScope.getCurrentUser()).thenAnswer(inv -> actual);
        when(productoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(producto));
        when(repo.save(any())).thenAnswer(inv -> {
            ReporteProducto r = inv.getArgument(0);
            if (!filas.contains(r)) {
                r.setId((long) (filas.size() + 1));
                filas.add(r);
            }
            return r;
        });
        when(repo.findFirstByProducto_IdAndUsuario_IdAndEstadoOrderByIdDesc(anyLong(), anyLong(), eq(ReporteProducto.PENDIENTE)))
            .thenAnswer(inv -> filas.stream()
                .filter(r -> r.getProducto().getId().equals(inv.getArgument(0)))
                .filter(r -> r.getUsuario() != null && r.getUsuario().getId().equals(inv.getArgument(1)))
                .filter(r -> ReporteProducto.PENDIENTE.equals(r.getEstado()))
                .max(Comparator.comparing(ReporteProducto::getId)));
        when(repo.countDistinctPersonasPendientes(anyLong(), eq(ReporteProducto.PENDIENTE)))
            .thenAnswer(inv -> filas.stream()
                .filter(r -> r.getProducto().getId().equals(inv.getArgument(0)))
                .filter(r -> ReporteProducto.PENDIENTE.equals(r.getEstado()))
                .map(ReporteProducto::getUsuario)
                .filter(Objects::nonNull)
                .map(Usuario::getId)
                .distinct()
                .count());
    }

    @Test
    void repetido_mismaPersona_unSoloReporte_productoVisible() {
        Usuario u1 = usuario(1L);
        actual = u1;

        Map<String, Object> primero = service.crear(request());
        Map<String, Object> segundo = service.crear(request());
        Map<String, Object> tercero = service.crear(request());

        assertThat(segundo.get("id")).isEqualTo(primero.get("id"));
        assertThat(tercero.get("id")).isEqualTo(primero.get("id"));
        assertThat(filas).hasSize(1);
        verify(moderacionAdminAvisoService).avisarReporteProducto(1L, "Audífonos QA");
        verify(moderacionAvisoService, never()).avisarProductoModerado(any(), any(), anyBoolean(), any());
        assertThat(producto.getVisibleCatalogo()).isTrue();
    }

    @Test
    void repetido_despuesDeResolver_puedeReportarDeNuevo() {
        Usuario u1 = usuario(1L);
        actual = u1;
        service.crear(request());
        when(repo.findById(1L)).thenReturn(Optional.of(filas.get(0)));
        service.resolver(1L, ReporteProducto.RESUELTO, null, false);

        Map<String, Object> nuevo = service.crear(request());

        assertThat(nuevo.get("id")).isEqualTo(2L);
        assertThat(filas).hasSize(2);
        assertThat(filas.get(1).getEstado()).isEqualTo(ReporteProducto.PENDIENTE);
    }

    @Test
    void tresPersonas_pausan_productoOculto() {
        crearComo(usuario(1L));
        crearComo(usuario(2L));
        assertThat(producto.getVisibleCatalogo()).isTrue();
        when(productoRepository.pausarCatalogoSiVisible(10L)).thenReturn(1);

        crearComo(usuario(3L));

        verify(productoRepository).pausarCatalogoSiVisible(10L);
        verify(cacheEvictor).evictProducto(producto);
        verify(moderacionAvisoService).avisarProductoModerado(
            eq(44L), eq("Audífonos QA"), eq(true),
            contains("3 personas con reporte pendiente"));
    }

    @Test
    void tresPersonas_otraPeticionYaPauso_actualizaCeroFilas_noAvisaDeNuevo() {
        crearComo(usuario(1L));
        crearComo(usuario(2L));
        // Otra petición concurrente ya pausó el producto en BD: el UPDATE condicional no mueve filas.
        when(productoRepository.pausarCatalogoSiVisible(10L)).thenReturn(0);

        crearComo(usuario(3L));

        assertThat(filas).hasSize(3);
        verify(moderacionAvisoService, never()).avisarProductoModerado(any(), any(), anyBoolean(), any());
    }

    @Test
    void reportesSinUsuario_noSumanParaPausa() {
        for (int i = 0; i < 3; i++) {
            ReporteProducto viejo = new ReporteProducto();
            viejo.setId((long) (i + 1));
            viejo.setProducto(producto);
            viejo.setMotivo("SPAM");
            viejo.setEstado(ReporteProducto.PENDIENTE);
            filas.add(viejo);
        }
        crearComo(usuario(1L));

        assertThat(filas).hasSize(4);
        assertThat(producto.getVisibleCatalogo()).isTrue();
        verify(moderacionAvisoService, never()).avisarProductoModerado(any(), any(), anyBoolean(), any());
    }

    @Test
    void productoYaOculto_noVuelveAAvisar() {
        producto.setVisibleCatalogo(false);
        crearComo(usuario(1L));
        crearComo(usuario(2L));
        crearComo(usuario(3L));

        assertThat(filas).hasSize(3);
        verify(productoRepository, never()).pausarCatalogoSiVisible(any());
        verify(moderacionAvisoService, never()).avisarProductoModerado(any(), any(), anyBoolean(), any());
    }

    private Usuario usuario(Long id) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre("Persona " + id);
        return u;
    }

    private Map<String, Object> crearComo(Usuario u) {
        actual = u;
        return service.crear(request());
    }

    private ReporteProductoCreateRequest request() {
        ReporteProductoCreateRequest req = new ReporteProductoCreateRequest();
        req.setProductoId(10L);
        req.setMotivo("SPAM");
        return req;
    }
}
