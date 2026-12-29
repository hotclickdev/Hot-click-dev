package com.hotclick.service.cotizacion;

import com.hotclick.dto.CotizacionB2BRequestDTO;
import com.hotclick.model.Cotizacion;
import com.hotclick.model.CotizacionItem;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.when;

class CotizacionItemMapperTest {

    private ProductoRepository productoRepository;
    private CotizacionItemMapper mapper;
    private Empresa empresaPropia;
    private Empresa empresaAjena;

    @BeforeEach
    void setUp() {
        productoRepository = Mockito.mock(ProductoRepository.class);
        mapper = new CotizacionItemMapper();
        org.springframework.test.util.ReflectionTestUtils.setField(mapper, "productoRepository", productoRepository);
        empresaPropia = new Empresa();
        empresaPropia.setId(1L);
        empresaAjena = new Empresa();
        empresaAjena.setId(2L);
    }

    private Cotizacion cotizacionConEmpresa(Empresa empresa) {
        Cotizacion c = new Cotizacion();
        c.setEmpresa(empresa);
        c.setItems(new ArrayList<>());
        return c;
    }

    private CotizacionB2BRequestDTO.ItemDTO dtoCatalogo(Long productoId) {
        CotizacionB2BRequestDTO.ItemDTO d = new CotizacionB2BRequestDTO.ItemDTO();
        d.setTipo(CotizacionItem.TIPO_CATALOGO);
        d.setProductoId(productoId);
        d.setCantidad(2);
        d.setPrecioUnitario(null);
        return d;
    }

    private CotizacionB2BRequestDTO.ItemDTO dtoTemporal(String nombre) {
        CotizacionB2BRequestDTO.ItemDTO d = new CotizacionB2BRequestDTO.ItemDTO();
        d.setTipo(CotizacionItem.TIPO_TEMPORAL);
        d.setNombre(nombre);
        return d;
    }

    private Producto producto(Long id, Empresa empresa) {
        Producto p = new Producto();
        p.setId(id);
        p.setEmpresa(empresa);
        p.setNombreProducto("Producto " + id);
        p.setPrecioVenta(1000);
        return p;
    }

    @Test
    void productoPropioQuedaEnlazado() {
        Producto propio = producto(10L, empresaPropia);
        when(productoRepository.findAllById(anyIterable())).thenReturn(List.of(propio));
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoCatalogo(10L))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_CATALOGO, item.getTipo());
        assertEquals(propio, item.getProducto());
        assertEquals("Producto 10", item.getNombre());
        assertEquals(2000, item.getSubtotalLinea());
    }

    @Test
    void productoAjenoQuedaTemporalSinDatosDelAjeno() {
        Producto ajeno = producto(20L, empresaAjena);
        when(productoRepository.findAllById(anyIterable())).thenReturn(List.of(ajeno));
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoCatalogo(20L))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_TEMPORAL, item.getTipo());
        assertNull(item.getProducto());
        assertEquals("Ítem sin nombre", item.getNombre());
        assertNull(item.getDescripcion());
        assertNull(item.getImagenUrl());
        assertEquals(0, item.getPrecioUnitario());
        assertEquals(0, item.getSubtotalLinea());
    }

    @Test
    void productoInexistenteQuedaTemporal() {
        when(productoRepository.findAllById(anyIterable())).thenReturn(List.of());
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoCatalogo(99L))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_TEMPORAL, item.getTipo());
        assertNull(item.getProducto());
    }

    @Test
    void cotizacionSinEmpresaNoEnlaza() {
        Producto propio = producto(10L, empresaPropia);
        when(productoRepository.findAllById(anyIterable())).thenReturn(List.of(propio));
        Cotizacion c = cotizacionConEmpresa(null);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoCatalogo(10L))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_TEMPORAL, item.getTipo());
        assertNull(item.getProducto());
    }

    @Test
    void productoSinEmpresaNoEnlaza() {
        Producto sinEmpresa = producto(30L, null);
        when(productoRepository.findAllById(anyIterable())).thenReturn(List.of(sinEmpresa));
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoCatalogo(30L))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_TEMPORAL, item.getTipo());
        assertNull(item.getProducto());
    }

    @Test
    void mezclaPropioAjenoMantieneOrden() {
        when(productoRepository.findAllById(anyIterable()))
            .thenReturn(List.of(producto(10L, empresaPropia), producto(20L, empresaAjena)));
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(
            dtoCatalogo(10L), dtoTemporal("Manual"), dtoCatalogo(20L), dtoCatalogo(10L))));

        assertEquals(4, c.getItems().size());
        assertEquals(CotizacionItem.TIPO_CATALOGO, c.getItems().get(0).getTipo());
        assertEquals("Producto 10", c.getItems().get(0).getNombre());
        assertEquals(0, c.getItems().get(0).getOrden());
        assertEquals(CotizacionItem.TIPO_TEMPORAL, c.getItems().get(1).getTipo());
        assertEquals("Manual", c.getItems().get(1).getNombre());
        assertEquals(1, c.getItems().get(1).getOrden());
        assertEquals(CotizacionItem.TIPO_TEMPORAL, c.getItems().get(2).getTipo());
        assertNull(c.getItems().get(2).getProducto());
        assertEquals(2, c.getItems().get(2).getOrden());
        assertEquals(CotizacionItem.TIPO_CATALOGO, c.getItems().get(3).getTipo());
        assertEquals("Producto 10", c.getItems().get(3).getNombre());
        assertEquals(3, c.getItems().get(3).getOrden());
    }

    @Test
    void itemTemporalSeConserva() {
        Cotizacion c = cotizacionConEmpresa(empresaPropia);

        mapper.mapearItems(c, new ArrayList<>(List.of(dtoTemporal("Servicio manual"))));

        CotizacionItem item = c.getItems().get(0);
        assertEquals(CotizacionItem.TIPO_TEMPORAL, item.getTipo());
        assertEquals("Servicio manual", item.getNombre());
        assertEquals(0, item.getSubtotalLinea());
    }
}
