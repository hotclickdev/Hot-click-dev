package com.hotclick.service.moderacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModeracionEvento;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.Producto;
import com.hotclick.model.ProductoOcultoFoto;
import com.hotclick.repository.ImagenModeracionEventoRepository;
import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.repository.ProductoImagenRepository;
import com.hotclick.repository.ProductoOcultoFotoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.ModeracionAdminAvisoService;
import com.hotclick.service.ModeracionAvisoService;
import com.hotclick.service.TelegramService;
import com.hotclick.service.producto.ProductoCacheEvictor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Decisión del dueño (4-dic-2026): foto rechazada de un producto publicado → se oculta solo y se avisa. */
class ProductoOcultoPorFotoTest {

    private static final String URL_FOTO = "https://cdn.test/productos/foto-mala.png";
    private static final String UUID_FOTO = "11111111-2222-3333-4444-555555555555";

    private ProductoOcultoFotoRepository ocultos;
    private ProductoRepository productos;
    private ProductoImagenRepository galeria;
    private ImagenModeradaRepository imagenes;
    private ImagenModeracionEventoRepository eventos;
    private ModeracionAvisoService vendedor;
    private TelegramService telegram;
    private ProductoCacheEvictor cache;
    private ProductoOcultoPorFoto service;
    private ImagenModerada fila;
    private Producto producto;

    @BeforeEach
    void setUp() {
        ocultos = mock(ProductoOcultoFotoRepository.class);
        productos = mock(ProductoRepository.class);
        galeria = mock(ProductoImagenRepository.class);
        imagenes = mock(ImagenModeradaRepository.class);
        eventos = mock(ImagenModeracionEventoRepository.class);
        vendedor = mock(ModeracionAvisoService.class);
        telegram = mock(TelegramService.class);
        cache = mock(ProductoCacheEvictor.class);
        var avisos = new ProductoOcultoPorFoto.AvisosProductoOculto(vendedor, new ModeracionAdminAvisoService(telegram));
        service = new ProductoOcultoPorFoto(ocultos, productos, galeria, imagenes, eventos, avisos, cache);

        fila = new ImagenModerada();
        fila.setId(55L);
        fila.setUuid(UUID_FOTO);
        fila.setOrigen("PRODUCTO");
        fila.setUrlPublica(URL_FOTO);
        fila.setEstado(ImagenModerada.RECHAZADA);
        fila.setMotivo(PoliticaModeracionImagen.MOTIVO_SEXUAL);
        when(imagenes.findById(55L)).thenReturn(Optional.of(fila));

        producto = new Producto();
        producto.setId(10L);
        producto.setNombreProducto("Camisa roja");
        Empresa empresa = new Empresa();
        empresa.setId(7L);
        producto.setEmpresa(empresa);
        producto.setVisibleCatalogo(true);
        when(productos.findById(10L)).thenReturn(Optional.of(producto));
        when(galeria.urlsDeProducto(anyLong())).thenReturn(List.of());
    }

    @Test
    @DisplayName("modo activo + rechazo: oculta el producto visible, guarda el motivo y avisa al vendedor y al admin sin la foto")
    void activoOcultaYAvisa() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));
        when(ocultos.ocultarSiVisible(10L)).thenReturn(1);

        service.alRechazar(fila, true);

        verify(ocultos).ocultarSiVisible(10L);
        ArgumentCaptor<ProductoOcultoFoto> oc = ArgumentCaptor.forClass(ProductoOcultoFoto.class);
        verify(ocultos).save(oc.capture());
        assertThat(oc.getValue().getProductoId()).isEqualTo(10L);
        assertThat(oc.getValue().getImagenId()).isEqualTo(55L);
        assertThat(oc.getValue().getMotivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_SEXUAL);
        assertThat(oc.getValue().getRestauradoEn()).isNull();

        verify(vendedor).avisarProductoModerado(7L, "Camisa roja", true, ProductoOcultoPorFoto.TEXTO_VENDEDOR);
        assertThat(ProductoOcultoPorFoto.TEXTO_VENDEDOR)
            .isEqualTo("Ocultamos tu producto porque una foto no pasó la revisión. Cambiá la foto o pedí revisión.");

        ArgumentCaptor<String> msg = ArgumentCaptor.forClass(String.class);
        verify(telegram).enviar(msg.capture());
        assertThat(msg.getValue()).contains("producto #10").contains("#55")
            .doesNotContain(URL_FOTO).doesNotContain(UUID_FOTO).doesNotContain("cdn.test");
        verify(cache).evictProductosPublicos();
    }

    @Test
    @DisplayName("la consulta busca la foto por su URL pública y por la URL 'en revisión'")
    void buscaPorAmbasUrls() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of());
        service.alRechazar(fila, true);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> urls = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(ocultos).productosVisiblesConFoto(urls.capture(), eq("/api/public/imagenes/" + UUID_FOTO));
        assertThat(urls.getValue()).contains(URL_FOTO, "/api/public/imagenes/" + UUID_FOTO);
    }

    @Test
    @DisplayName("modo sombra: no oculta nada ni avisa; solo registra lo que habría pasado")
    void sombraNoOculta() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));

        service.alRechazar(fila, false);

        verify(ocultos, never()).ocultarSiVisible(anyLong());
        verify(ocultos, never()).save(any());
        verifyNoInteractions(vendedor, telegram);
        ArgumentCaptor<ImagenModeracionEvento> ev = ArgumentCaptor.forClass(ImagenModeracionEvento.class);
        verify(eventos).save(ev.capture());
        assertThat(ev.getValue().getAccion()).isEqualTo(ProductoOcultoPorFoto.ACCION_HABRIA);
        assertThat(ev.getValue().getDetalle()).contains("producto #10");
    }

    @Test
    @DisplayName("producto ya oculto: no cambia, no se registra ocultamiento ni se avisa")
    void yaOcultoNoCambia() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));
        when(ocultos.ocultarSiVisible(10L)).thenReturn(0); // se ocultó entre la consulta y el UPDATE

        service.alRechazar(fila, true);

        verify(ocultos, never()).save(any());
        verifyNoInteractions(vendedor, telegram);
    }

    @Test
    @DisplayName("una foto aprobada o privada no oculta nada")
    void noRechazadaOPrivadaNoOculta() {
        fila.setEstado(ImagenModerada.APROBADA);
        service.alRechazar(fila, true);
        fila.setEstado(ImagenModerada.RECHAZADA);
        fila.setOrigen("SOLICITUD");
        service.alRechazar(fila, true);
        verifyNoInteractions(productos, vendedor, telegram);
        verify(ocultos, never()).productosVisiblesConFoto(anyCollection(), anyString());
    }

    @Test
    @DisplayName("aprobación del admin: vuelve a mostrar el producto que este flujo ocultó")
    void aprobacionRestaura() {
        ProductoOcultoFoto o = new ProductoOcultoFoto(10L, 55L, "x");
        when(ocultos.findByImagenIdAndRestauradoEnIsNull(55L)).thenReturn(List.of(o));
        when(ocultos.existsByProductoIdAndRestauradoEnIsNull(10L)).thenReturn(false);
        when(ocultos.mostrar(10L)).thenReturn(1);

        service.alAprobar(fila, 3L);

        verify(ocultos).mostrar(10L);
        assertThat(o.getRestauradoEn()).isNotNull();
        assertThat(o.getRestauradoPor()).isEqualTo("admin:3");
        verify(cache).evictProductosPublicos();
    }

    @Test
    @DisplayName("aprobación del admin: si el producto tiene otra foto rechazada, sigue oculto")
    void aprobacionConOtraFotoRechazadaNoRestaura() {
        ProductoOcultoFoto o = new ProductoOcultoFoto(10L, 55L, "x");
        when(ocultos.findByImagenIdAndRestauradoEnIsNull(55L)).thenReturn(List.of(o));
        when(ocultos.existsByProductoIdAndRestauradoEnIsNull(10L)).thenReturn(true);

        service.alAprobar(fila, 3L);

        verify(ocultos, never()).mostrar(anyLong());
    }

    @Test
    @DisplayName("aprobación del admin de una foto que no ocultó nada: no toca productos (no muestra los que ya estaban ocultos)")
    void aprobacionSinOcultamientoNoMuestra() {
        when(ocultos.findByImagenIdAndRestauradoEnIsNull(55L)).thenReturn(List.of());
        service.alAprobar(fila, 3L);
        verifyNoInteractions(productos);
    }

    @Test
    @DisplayName("el vendedor cambia la foto rechazada: el producto vuelve a mostrarse")
    void vendedorCambiaFotoRestaura() {
        producto.setVisibleCatalogo(false);
        producto.setImagenPrincipalUrl("https://cdn.test/productos/foto-nueva.png");
        ProductoOcultoFoto o = new ProductoOcultoFoto(10L, 55L, "x");
        when(ocultos.findByProductoIdAndRestauradoEnIsNull(10L)).thenReturn(List.of(o));

        service.revisarTrasCambioDeFotos(10L);

        assertThat(producto.getVisibleCatalogo()).isTrue();
        assertThat(o.getRestauradoPor()).isEqualTo(ProductoOcultoPorFoto.ACTOR_VENDEDOR);
        verify(productos).save(producto);
    }

    @Test
    @DisplayName("con la foto rechazada todavía puesta (galería o 'en revisión') no se puede volver a publicar")
    void conFotoRechazadaNoPublica() {
        producto.setVisibleCatalogo(false);
        ProductoOcultoFoto o = new ProductoOcultoFoto(10L, 55L, "x");
        when(ocultos.findByProductoIdAndRestauradoEnIsNull(10L)).thenReturn(List.of(o));
        when(galeria.urlsDeProducto(10L)).thenReturn(List.of("https://hotclick.lat/api/public/imagenes/" + UUID_FOTO));

        service.revisarTrasCambioDeFotos(10L);
        assertThat(producto.getVisibleCatalogo()).isFalse();
        verify(productos, never()).save(any());

        assertThatThrownBy(() -> service.exigirPuedePublicar(10L, "https://cdn.test/otra.png"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(ProductoOcultoPorFoto.TEXTO_BLOQUEO);
        assertThat(service.evaluar(10L, Set.of(URL_FOTO))).isEqualTo(ProductoOcultoPorFoto.Estado.SIGUE_OCULTO);
        assertThat(service.evaluar(10L, Set.of())).isEqualTo(ProductoOcultoPorFoto.Estado.PUEDE_MOSTRARSE);
    }

    @Test
    @DisplayName("producto sin ocultamiento: publicar no se frena")
    void sinOcultamientoPublica() {
        when(ocultos.findByProductoIdAndRestauradoEnIsNull(10L)).thenReturn(List.of());
        service.exigirPuedePublicar(10L, URL_FOTO);
        assertThat(service.evaluar(10L, Set.of(URL_FOTO))).isEqualTo(ProductoOcultoPorFoto.Estado.SIN_OCULTAMIENTO);
    }
}
