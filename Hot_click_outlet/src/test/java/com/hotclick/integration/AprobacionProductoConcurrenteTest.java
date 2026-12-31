package com.hotclick.integration;

import com.hotclick.controller.aprobacion.SolicitudProductoHandler;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.SolicitudAprobacion;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudAprobacionRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.producto.ProductoCacheEvictor;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CONC-08: dos personas del equipo de la plataforma resuelven la misma solicitud de producto a la vez.
 * El efecto (producto publicado) solo puede quedar si la solicitud quedó aprobada, y el aviso sale una sola vez.
 */
@DisplayName("[CONC-08] Aprobar y rechazar la misma solicitud de producto a la vez")
class AprobacionProductoConcurrenteTest extends BaseIntegrationTest {

    private static final String APROBADO = "APROBADO";
    private static final String RECHAZADO = "RECHAZADO";

    @MockitoBean private CompanyScope companyScope;
    @MockitoBean private TelegramNotificacionClienteService telegram;
    @MockitoSpyBean private ProductoCacheEvictor cacheEvictor;

    @Autowired private SolicitudProductoHandler productoHandler;
    @Autowired private SolicitudAprobacionRepository solicitudes;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;

    /** Solo el hilo que la define se detiene; los demás pasan de largo. */
    private final ThreadLocal<Pausa> pausa = new ThreadLocal<>();
    private Empresa empresa;

    /** El que rechaza ya leyó «pendiente» y espera a que la aprobación termine, como mucho {@code MAX_MS}. */
    private static final class Pausa {
        // Menor que el lock timeout de H2: con el arreglo (fila bloqueada) la aprobación espera y luego ve el rechazo.
        private static final long MAX_MS = 1_000;
        private final CountDownLatch leyo = new CountDownLatch(1);
        private final CountDownLatch otroTermino = new CountDownLatch(1);

        void detener() throws InterruptedException {
            leyo.countDown();
            otroTermino.await(MAX_MS, TimeUnit.MILLISECONDS);
        }
    }

    @BeforeEach
    void datos() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("producto-paralelo");
        e.setSlug("producto-paralelo");
        e.setCorreoEmpresa("producto-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);
        when(companyScope.isAdminIT()).thenReturn(true);
        when(companyScope.getCurrentUser()).thenReturn(adminUser);
    }

    @AfterEach
    void limpiar() {
        solicitudes.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    /** Corre {@code rechazar} detenido después de leer la solicitud y {@code aprobar} completo en ese hueco. */
    private List<Object> aprobarEnMedioDelRechazo(Callable<?> aprobar, Callable<?> rechazar) throws Exception {
        Pausa p = new Pausa();
        return HilosEnParalelo.correr(List.<Callable<?>>of(
            () -> {
                assertThat(p.leyo.await(10, TimeUnit.SECONDS)).as("el rechazo leyó la solicitud").isTrue();
                try {
                    return aprobar.call();
                } finally {
                    p.otroTermino.countDown();
                }
            },
            () -> {
                pausa.set(p);
                try {
                    return rechazar.call();
                } finally {
                    pausa.remove();
                }
            }));
    }

    private Producto producto() {
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-ProductoParalelo");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        c = categoriaRepository.saveAndFlush(c);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega ProductoParalelo");
        b.setDireccionExacta("Calle 2");
        b.setTelefono("00000008");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b = bodegaRepository.saveAndFlush(b);
        Producto p = new Producto();
        p.setNombreProducto("Taza");
        p.setSku("APROB-P-1");
        p.setPrecioVenta(10000);
        p.setPrecioCompra(5000);
        p.setStockActual(5);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(false); // con la solicitud pendiente, el producto no aparece en el catálogo
        p.setCategoria(c);
        p.setEmpresa(empresa);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private Long solicitudDeProducto(Producto p) {
        SolicitudAprobacion s = new SolicitudAprobacion();
        s.setTipoEntidad("PRODUCTO");
        s.setAccionSolicitada("UPDATE_SENSIBLE");
        s.setIdEntidad(p.getId());
        s.setEmpresa(empresa);
        s.setUsuarioPide(adminUser);
        return solicitudes.saveAndFlush(s).getId();
    }

    private String estadoDe(Long solicitudId) {
        return solicitudes.findById(solicitudId).orElseThrow().getEstadoSolicitud();
    }

    private Producto productoGuardado(Producto p) {
        return productoRepository.findById(p.getId()).orElseThrow();
    }

    private List<ResponseEntity<ResponseDTO>> comoRespuestas(List<Object> resultados) {
        return resultados.stream().map(r -> (ResponseEntity<ResponseDTO>) r).collect(Collectors.toList());
    }

    @Test
    @DisplayName("producto: dos aprobaciones a la vez resuelven una sola vez, publican y avisan una sola vez")
    void producto_dobleAprobacion_unaSola() throws Exception {
        Producto p = producto();
        Long id = solicitudDeProducto(p);
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(2);
        when(companyScope.getCurrentUser()).thenAnswer(inv -> {
            cita.esperar();
            return adminUser;
        });

        List<Object> r = HilosEnParalelo.repetir(2, () -> productoHandler.aprobarProducto(id));
        List<ResponseEntity<ResponseDTO>> rs = comoRespuestas(r);

        assertThat(rs.stream().filter(x -> x.getStatusCode().is2xxSuccessful()).count())
            .as("resultados %s", rs).isEqualTo(1);
        ResponseEntity<ResponseDTO> perdedor = rs.stream()
            .filter(x -> !x.getStatusCode().is2xxSuccessful()).findFirst().orElseThrow();
        assertThat(perdedor.getStatusCode().value()).isEqualTo(400);
        assertThat(perdedor.getBody().getMessage()).isEqualTo("Esta solicitud ya fue resuelta");
        assertThat(estadoDe(id)).isEqualTo(APROBADO);
        assertThat(productoGuardado(p).getVisibleCatalogo()).isTrue();
        verify(cacheEvictor, times(1)).evictProducto(any());
        verify(telegram, times(1)).notificarSolicitudAprobada(empresa.getId(), "Tu producto", "Taza");
        verify(telegram, never()).notificarSolicitudRevision(anyLong(),
            anyString(), anyString(), any());
    }

    @Test
    @DisplayName("producto: si la solicitud termina rechazada, el producto no queda publicado y el aviso sale una vez")
    void producto_aprobarContraRechazar_unaResolucion() throws Exception {
        Producto p = producto();
        Long id = solicitudDeProducto(p);
        // El rechazo pide el usuario actual entre leer «pendiente» y guardar el estado.
        when(companyScope.getCurrentUser()).thenAnswer(inv -> {
            if (pausa.get() != null) pausa.get().detener();
            return adminUser;
        });

        List<Object> r = aprobarEnMedioDelRechazo(
            () -> productoHandler.aprobarProducto(id),
            () -> productoHandler.rechazarProducto(id, Map.of("comentario", "no")));
        List<ResponseEntity<ResponseDTO>> rs = comoRespuestas(r);

        assertThat(rs.stream().filter(x -> x.getStatusCode().is2xxSuccessful()).count())
            .as("una sola resolución: %s", rs).isEqualTo(1);
        String estado = estadoDe(id);
        assertThat(estado).isIn(APROBADO, RECHAZADO);
        boolean visible = Boolean.TRUE.equals(productoGuardado(p).getVisibleCatalogo());
        assertThat(visible).as("estado %s, resultados %s", estado, rs).isEqualTo(APROBADO.equals(estado));
        if (APROBADO.equals(estado)) {
            verify(telegram, times(1)).notificarSolicitudAprobada(empresa.getId(), "Tu producto", "Taza");
            verify(telegram, never()).notificarSolicitudRevision(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
        } else {
            verify(telegram, times(1)).notificarSolicitudRevision(empresa.getId(), "Tu producto", "Taza", "no");
            verify(telegram, never()).notificarSolicitudAprobada(anyLong(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("protege: en serie, una solicitud aprobada no se puede rechazar y el aviso salió una sola vez")
    void producto_enSerie_unSoloAviso() throws Exception {
        Producto p = producto();
        Long id = solicitudDeProducto(p);
        assertThat(productoHandler.aprobarProducto(id).getStatusCode().value()).isEqualTo(200);

        List<Object> r = HilosEnParalelo.repetir(4, () -> productoHandler.rechazarProducto(id, Map.of("comentario", "tarde")));
        List<ResponseEntity<ResponseDTO>> rs = comoRespuestas(r);

        assertThat(rs).as("resultados %s", rs).allSatisfy(x -> {
            assertThat(x.getStatusCode().value()).isEqualTo(400);
            assertThat(x.getBody().getMessage()).isEqualTo("Esta solicitud ya fue resuelta");
        });
        assertThat(estadoDe(id)).isEqualTo(APROBADO);
        assertThat(productoGuardado(p).getVisibleCatalogo()).isTrue();
        verify(telegram, times(1)).notificarSolicitudAprobada(empresa.getId(), "Tu producto", "Taza");
        verify(telegram, never()).notificarSolicitudRevision(anyLong(),
            anyString(), anyString(), any());
    }
}
