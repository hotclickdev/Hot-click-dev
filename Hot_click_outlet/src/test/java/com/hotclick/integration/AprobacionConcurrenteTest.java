package com.hotclick.integration;

import com.hotclick.controller.aprobacion.SolicitudOfertaHandler;
import com.hotclick.dto.MetodoCobroCreateRequest;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.MetodoCobro;
import com.hotclick.model.Producto;
import com.hotclick.model.SolicitudAprobacion;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudAprobacionRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.MetodoCobroCambioService;
import com.hotclick.service.MetodoCobroNotificacionService;
import com.hotclick.service.ModeracionAvisoService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CONC-07: dos personas del equipo de la plataforma resuelven la misma solicitud a la vez. El efecto (cuenta donde
 * cobra el negocio, promoción) solo puede quedar aplicado si la solicitud quedó aprobada.
 */
@DisplayName("[CONC-07] Aprobar y rechazar la misma solicitud a la vez")
class AprobacionConcurrenteTest extends BaseIntegrationTest {

    private static final String DESTINO_VIEJO = "00000001";
    private static final String DESTINO_NUEVO = "00000002";
    private static final String APROBADO = "APROBADO";
    private static final String RECHAZADO = "RECHAZADO";

    @MockitoBean private CompanyScope companyScope;
    @MockitoBean private MetodoCobroNotificacionService notificacionService;
    @MockitoBean private ModeracionAvisoService moderacionAvisoService;
    @MockitoSpyBean private MetodoCobroRepository metodos;

    @Autowired private MetodoCobroCambioService cambioService;
    @Autowired private SolicitudOfertaHandler ofertaHandler;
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
        e.setNombreEmpresa("aprobacion-paralela");
        e.setSlug("aprobacion-paralela");
        e.setCorreoEmpresa("aprobacion-paralela@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);
        when(companyScope.isAdminIT()).thenReturn(true);
        when(companyScope.getCurrentUser()).thenReturn(adminUser);
    }

    @AfterEach
    void limpiar() {
        solicitudes.deleteAll();
        metodos.deleteAll();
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

    // ── Cuenta de cobro ──────────────────────────────────────────────────────

    private Long solicitudDeCobro() {
        MetodoCobro m = new MetodoCobro();
        m.setEmpresa(empresa);
        m.setTipo(MetodoCobro.TIPO_SINPE);
        m.setDestino(DESTINO_VIEJO);
        m.setMascara("••••-0001");
        m = metodos.saveAndFlush(m);
        MetodoCobroCreateRequest req = new MetodoCobroCreateRequest();
        req.setTipo("sinpe");
        req.setDato(DESTINO_NUEVO);
        cambioService.solicitarCambio(m.getId(), req);
        return solicitudes.findAll().get(0).getId();
    }

    private String destinoGuardado() {
        return metodos.findAll().get(0).getDestino();
    }

    private String estadoDe(Long solicitudId) {
        return solicitudes.findById(solicitudId).orElseThrow().getEstadoSolicitud();
    }

    @Test
    @DisplayName("cuenta de cobro: si la solicitud termina rechazada, el destino del dinero no cambió")
    void cobro_rechazada_noCambiaDestino() throws Exception {
        Long id = solicitudDeCobro();
        doAnswer(inv -> {
            if (pausa.get() != null) pausa.get().detener();
            return HilosEnParalelo.real(inv);
        }).when(metodos).findActivoById(anyLong());

        List<Object> r = aprobarEnMedioDelRechazo(
            () -> { cambioService.aprobar(id); return APROBADO; },
            () -> { cambioService.rechazar(id, "no coincide"); return RECHAZADO; });

        String estado = estadoDe(id);
        assertThat(estado).isIn(APROBADO, RECHAZADO);
        assertThat(destinoGuardado()).as("estado %s, resultados %s", estado, r)
            .isEqualTo(APROBADO.equals(estado) ? DESTINO_NUEVO : DESTINO_VIEJO);
        assertThat(HilosEnParalelo.exitos(r)).as("una sola resolución: %s", r).isEqualTo(1);
    }

    @Test
    @DisplayName("cuenta de cobro: dos aprobaciones a la vez resuelven una sola vez")
    void cobro_dobleAprobacion_unaSola() throws Exception {
        Long id = solicitudDeCobro();
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(2);
        doAnswer(inv -> {
            cita.esperar();
            return HilosEnParalelo.real(inv);
        }).when(metodos).findActivoById(anyLong());

        List<Object> r = HilosEnParalelo.repetir(2, () -> { cambioService.aprobar(id); return APROBADO; });

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(HilosEnParalelo.de(r, IllegalStateException.class)).as("resultados %s", r).isEqualTo(1);
        assertThat(destinoGuardado()).isEqualTo(DESTINO_NUEVO);
    }

    @Test
    @DisplayName("protege: una solicitud ya aprobada no se puede rechazar después y el destino nuevo se mantiene")
    void cobro_enSerie_laSegundaSeRechaza() throws Exception {
        Long id = solicitudDeCobro();
        cambioService.aprobar(id);
        assertThatThrownBy(() -> cambioService.aprobar(id)).isInstanceOf(IllegalStateException.class);

        List<Object> r = HilosEnParalelo.repetir(4, () -> { cambioService.rechazar(id, "tarde"); return RECHAZADO; });

        assertThat(HilosEnParalelo.de(r, IllegalStateException.class)).as("resultados %s", r).isEqualTo(4);
        assertThat(estadoDe(id)).isEqualTo(APROBADO);
        assertThat(destinoGuardado()).isEqualTo(DESTINO_NUEVO);
    }

    @Test
    @DisplayName("protege: en serie, una solicitud rechazada no se puede aprobar y el destino no cambia")
    void cobro_enSerie_rechazadaNoSeAprueba() {
        Long id = solicitudDeCobro();
        cambioService.rechazar(id, "no coincide");

        assertThatThrownBy(() -> cambioService.aprobar(id)).isInstanceOf(IllegalStateException.class);
        assertThat(estadoDe(id)).isEqualTo(RECHAZADO);
        assertThat(destinoGuardado()).isEqualTo(DESTINO_VIEJO);
    }

    // ── Promoción ────────────────────────────────────────────────────────────

    private Producto producto() {
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Aprobacion");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        c = categoriaRepository.saveAndFlush(c);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Aprobacion");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000009");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b = bodegaRepository.saveAndFlush(b);
        Producto p = new Producto();
        p.setNombreProducto("Taza");
        p.setSku("APROB-1");
        p.setPrecioVenta(10000);
        p.setPrecioCompra(5000);
        p.setStockActual(5);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(c);
        p.setEmpresa(empresa);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private static Object exigirOk(ResponseEntity<?> respuesta) {
        if (!respuesta.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("HTTP " + respuesta.getStatusCode().value());
        }
        return "OK";
    }

    private Long solicitudDeOferta(Producto p) {
        SolicitudAprobacion s = new SolicitudAprobacion();
        s.setTipoEntidad("OFERTA");
        s.setAccionSolicitada("UPDATE_SENSIBLE");
        s.setIdEntidad(p.getId());
        s.setDatosSnapshot("{\"enOferta\":true,\"porcentajeDescuento\":10}");
        s.setEmpresa(empresa);
        s.setUsuarioPide(adminUser);
        return solicitudes.saveAndFlush(s).getId();
    }

    @Test
    @DisplayName("protege: en serie, una promoción rechazada no se puede aprobar y el producto no queda en oferta")
    void oferta_enSerie_rechazadaNoSeAprueba() {
        Producto p = producto();
        Long id = solicitudDeOferta(p);
        exigirOk(ofertaHandler.rechazarOferta(id, Map.of("comentario", "no")));

        assertThat(ofertaHandler.aprobarOferta(id).getStatusCode().value()).isEqualTo(400);
        assertThat(estadoDe(id)).isEqualTo(RECHAZADO);
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getEnOferta()).isNotEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("promoción: dos aprobaciones a la vez resuelven una sola vez y avisan una sola vez")
    void oferta_dobleAprobacion_unaSola() throws Exception {
        Producto p = producto();
        Long id = solicitudDeOferta(p);
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(2);
        when(companyScope.getCurrentUser()).thenAnswer(inv -> {
            cita.esperar();
            return adminUser;
        });

        List<Object> r = HilosEnParalelo.repetir(2, () -> exigirOk(ofertaHandler.aprobarOferta(id)));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        assertThat(estadoDe(id)).isEqualTo(APROBADO);
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getEnOferta()).isTrue();
        verify(moderacionAvisoService, times(1)).avisarAprobado(empresa.getId(), "Tu promoción", "Taza");
    }

    @Test
    @DisplayName("protege: si la promoción no se puede aplicar, la solicitud sigue pendiente")
    void oferta_queNoSePuedeAplicar_siguePendiente() {
        Producto p = producto();
        Long id = solicitudDeOferta(p);
        SolicitudAprobacion s = solicitudes.findById(id).orElseThrow();
        s.setDatosSnapshot("{\"enOferta\":true,\"precioOferta\":20000}");
        solicitudes.saveAndFlush(s);

        assertThat(ofertaHandler.aprobarOferta(id).getStatusCode().value()).isEqualTo(400);
        assertThat(estadoDe(id)).isEqualTo("PENDIENTE");
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getEnOferta()).isNotEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("promoción: si la solicitud termina rechazada, el producto no queda en oferta")
    void oferta_rechazada_noQuedaAplicada() throws Exception {
        Producto p = producto();
        Long id = solicitudDeOferta(p);
        // El rechazo pide el usuario actual entre leer «pendiente» y guardar el estado.
        when(companyScope.getCurrentUser()).thenAnswer(inv -> {
            if (pausa.get() != null) pausa.get().detener();
            return adminUser;
        });

        List<Object> r = aprobarEnMedioDelRechazo(
            () -> exigirOk(ofertaHandler.aprobarOferta(id)),
            () -> exigirOk(ofertaHandler.rechazarOferta(id, Map.of("comentario", "no"))));

        boolean enOferta = Boolean.TRUE.equals(productoRepository.findById(p.getId()).orElseThrow().getEnOferta());
        String estado = estadoDe(id);
        assertThat(estado).isIn(APROBADO, RECHAZADO);
        assertThat(enOferta).as("estado %s, resultados %s", estado, r).isEqualTo(APROBADO.equals(estado));
        assertThat(HilosEnParalelo.exitos(r)).as("una sola resolución: %s", r).isEqualTo(1);
    }
}
