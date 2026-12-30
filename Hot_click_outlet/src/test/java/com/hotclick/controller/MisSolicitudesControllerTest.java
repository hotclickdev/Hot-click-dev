package com.hotclick.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Producto;
import com.hotclick.model.SolicitudAprobacion;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudAprobacionRepository;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class MisSolicitudesControllerTest {

    private SolicitudAprobacionRepository solicitudes;
    private ProductoRepository productos;
    private CompanyScope scope;
    private MisSolicitudesController controller;

    @BeforeEach
    void setUp() {
        solicitudes = mock(SolicitudAprobacionRepository.class);
        productos = mock(ProductoRepository.class);
        scope = mock(CompanyScope.class);
        controller = new MisSolicitudesController();
        ReflectionTestUtils.setField(controller, "solicitudAprobacionRepository", solicitudes);
        ReflectionTestUtils.setField(controller, "productoRepository", productos);
        ReflectionTestUtils.setField(controller, "companyScope", scope);
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());
    }

    private SolicitudAprobacion oferta(Long id, Long productoId, String snapshot) {
        SolicitudAprobacion s = new SolicitudAprobacion();
        s.setId(id);
        s.setTipoEntidad("OFERTA");
        s.setIdEntidad(productoId);
        s.setDatosSnapshot(snapshot);
        s.setEstadoSolicitud("PENDIENTE");
        return s;
    }

    private Producto producto(Long id) {
        Producto p = new Producto();
        p.setId(id);
        p.setNombreProducto("Zapatos " + id);
        p.setImagenPrincipalUrl("img-" + id + ".png");
        p.setPrecioVenta(5000);
        return p;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> data(ResponseEntity<ResponseDTO> r) {
        return (List<Map<String, Object>>) r.getBody().getData();
    }

    @Test
    void sinNegocioNoConsultaProductos() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(null);
        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        assertThat(r.getBody().getData()).isEqualTo(List.of());
        verifyNoInteractions(solicitudes, productos);
    }

    @Test
    void treintaOfertasDelMismoProductoHacenUnaSolaConsulta() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L))
            .thenReturn(IntStream.range(0, 30)
                .mapToObj(i -> oferta((long) i, 7L, "{\"porcentajeDescuento\":10,\"precioOferta\":4500}"))
                .toList());
        when(productos.findAllById(List.of(7L))).thenReturn(List.of(producto(7L)));

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(30);
        assertThat(filas.get(0)).containsEntry("productoId", 7L)
            .containsEntry("porcentajeDescuento", 10)
            .containsEntry("precioOferta", 4500);
        verify(productos, times(1)).findAllById(anyList());
        verify(productos, never()).findById(anyLong());
    }

    @Test
    void productosDiferentesSeBuscanJuntosSinRepetidos() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L)).thenReturn(List.of(
            oferta(1L, 10L, "{\"porcentajeDescuento\":5}"),
            oferta(2L, 10L, null),
            oferta(3L, 20L, "{}"),
            oferta(4L, 30L, "{\"precioOferta\":100}")
        ));
        when(productos.findAllById(List.of(10L, 20L, 30L)))
            .thenReturn(List.of(producto(10L), producto(20L), producto(30L)));

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(4);
        ArgumentCaptor<List<Long>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(productos, times(1)).findAllById(captor.capture());
        assertThat(captor.getValue()).containsExactly(10L, 20L, 30L);
        verify(productos, never()).findById(anyLong());
    }

    @Test
    void productoInexistenteMantieneLaSolicitudSinDatosDelProducto() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L)).thenReturn(List.of(
            oferta(1L, 99L, "{\"porcentajeDescuento\":10}")
        ));
        when(productos.findAllById(List.of(99L))).thenReturn(List.of());

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(1);
        assertThat(filas.get(0)).containsEntry("id", 1L)
            .containsEntry("porcentajeDescuento", 10)
            .doesNotContainKeys("productoId", "nombreProducto", "imagenUrl", "precioVenta");
    }

    @Test
    void datosDanadosNoRompenLaRespuesta() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L)).thenReturn(List.of(
            oferta(1L, 10L, "{corrupto")
        ));
        when(productos.findAllById(List.of(10L))).thenReturn(List.of(producto(10L)));

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(1);
        assertThat(filas.get(0)).containsEntry("nombreProducto", "Zapatos 10")
            .doesNotContainKeys("porcentajeDescuento", "precioOferta");
    }

    @Test
    void datosAusentesNoRompenLaRespuesta() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L)).thenReturn(List.of(
            oferta(1L, 10L, null),
            oferta(2L, 10L, "   ")
        ));
        when(productos.findAllById(List.of(10L))).thenReturn(List.of(producto(10L)));

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(2);
        assertThat(filas.get(0)).doesNotContainKeys("porcentajeDescuento", "precioOferta");
        assertThat(filas.get(1)).doesNotContainKeys("porcentajeDescuento", "precioOferta");
    }

    @Test
    void soloSeListanLasSolicitudesDeOfertas() {
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(1L);
        SolicitudAprobacion otra = new SolicitudAprobacion();
        otra.setId(9L);
        otra.setTipoEntidad("PRODUCTO");
        otra.setIdEntidad(10L);
        when(solicitudes.findByEmpresa_IdOrderByFechaSolicitudDesc(1L)).thenReturn(List.of(
            oferta(1L, 10L, "{\"porcentajeDescuento\":10}"),
            otra
        ));
        when(productos.findAllById(List.of(10L))).thenReturn(List.of(producto(10L)));

        ResponseEntity<ResponseDTO> r = controller.misOfertas();
        List<Map<String, Object>> filas = data(r);

        assertThat(filas).hasSize(1);
        assertThat(filas.get(0)).containsEntry("id", 1L);
        verify(productos, times(1)).findAllById(anyList());
        verify(productos, never()).findById(anyLong());
    }
}
