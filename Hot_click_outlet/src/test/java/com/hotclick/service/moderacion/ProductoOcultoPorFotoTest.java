package com.hotclick.service.moderacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.Producto;
import com.hotclick.repository.ImagenModeracionEventoRepository;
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
import org.springframework.transaction.PlatformTransactionManager;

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
        eventos = mock(ImagenModeracionEventoRepository.class);
        vendedor = mock(ModeracionAvisoService.class);
        telegram = mock(TelegramService.class);
        cache = mock(ProductoCacheEvictor.class);
        var avisos = new AvisosProductoOculto(vendedor, new ModeracionAdminAvisoService(telegram));
        service = new ProductoOcultoPorFoto(ocultos, productos, galeria, eventos, avisos, cache,
            mock(PlatformTransactionManager.class));

        fila = new ImagenModerada();
        fila.setId(55L);
        fila.setUuid(UUID_FOTO);
        fila.setOrigen("PRODUCTO");
        fila.setUrlPublica(URL_FOTO);
        fila.setEstado(ImagenModerada.RECHAZADA);
        fila.setMotivo(PoliticaModeracionImagen.MOTIVO_SEXUAL);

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
    @DisplayName("modo activo + rechazo: oculta por lote, guarda el motivo y avisa al vendedor y al admin sin la foto")
    void activoOcultaYAvisa() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));
        when(ocultos.bloquearVisibles(List.of(10L))).thenReturn(List.of(10L));
        when(productos.findAllById(List.of(10L))).thenReturn(List.of(producto));

        service.alRechazar(fila, true);

        verify(ocultos).ocultarTodos(List.of(10L));
        verify(ocultos).registrarOcultos(List.of(10L), 55L, PoliticaModeracionImagen.MOTIVO_SEXUAL);
        verify(eventos).registrarPorProducto(List.of(10L), 55L, ProductoOcultoPorFoto.ACCION_OCULTADO, "");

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
        verify(ocultos, never()).bloquearVisibles(anyCollection());
    }

    @Test
    @DisplayName("modo sombra: no oculta nada ni avisa; solo registra lo que habría pasado")
    void sombraNoOculta() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));

        service.alRechazar(fila, false);

        verify(ocultos, never()).ocultarTodos(anyCollection());
        verify(ocultos, never()).registrarOcultos(anyCollection(), anyLong(), any());
        verifyNoInteractions(vendedor, telegram);
        verify(eventos).registrarPorProducto(List.of(10L), 55L, ProductoOcultoPorFoto.ACCION_HABRIA,
            ProductoOcultoPorFoto.SUFIJO_SOMBRA);
    }

    @Test
    @DisplayName("producto ya oculto: no cambia, no se registra ocultamiento ni se avisa")
    void yaOcultoNoCambia() {
        when(ocultos.productosVisiblesConFoto(anyCollection(), anyString())).thenReturn(List.of(10L));
        when(ocultos.bloquearVisibles(List.of(10L))).thenReturn(List.of()); // se ocultó entre la consulta y el lock

        service.alRechazar(fila, true);

        verify(ocultos, never()).ocultarTodos(anyCollection());
        verify(ocultos, never()).registrarOcultos(anyCollection(), anyLong(), any());
        verifyNoInteractions(vendedor, telegram, cache);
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
    @DisplayName("aprobación del admin: cierra los ocultamientos de la foto y vuelve a mostrar por lote")
    void aprobacionRestaura() {
        when(ocultos.productosOcultosPorFoto(55L)).thenReturn(List.of(10L));
        when(ocultos.conOcultamientoVigente(List.of(10L))).thenReturn(List.of());
        when(ocultos.mostrarTodos(List.of(10L))).thenReturn(1);

        service.alAprobar(fila, 3L);

        verify(ocultos).cerrarPorFoto(eq(55L), eq("admin:3"), any());
        verify(ocultos).mostrarTodos(List.of(10L));
        verify(cache).evictProductosPublicos();
    }

    @Test
    @DisplayName("aprobación del admin: si el producto tiene otra foto rechazada, sigue oculto")
    void aprobacionConOtraFotoRechazadaNoRestaura() {
        when(ocultos.productosOcultosPorFoto(55L)).thenReturn(List.of(10L));
        when(ocultos.conOcultamientoVigente(List.of(10L))).thenReturn(List.of(10L));

        service.alAprobar(fila, 3L);

        verify(ocultos, never()).mostrarTodos(anyCollection());
        verifyNoInteractions(cache);
    }

    @Test
    @DisplayName("aprobación del admin de una foto que no ocultó nada: no toca productos (no muestra los que ya estaban ocultos)")
    void aprobacionSinOcultamientoNoMuestra() {
        when(ocultos.productosOcultosPorFoto(55L)).thenReturn(List.of());
        service.alAprobar(fila, 3L);
        verify(ocultos, never()).cerrarPorFoto(anyLong(), anyString(), any());
        verify(ocultos, never()).mostrarTodos(anyCollection());
        verifyNoInteractions(productos);
    }

    @Test
    @DisplayName("el vendedor cambia la foto rechazada: el producto vuelve a mostrarse")
    void vendedorCambiaFotoRestaura() {
        producto.setVisibleCatalogo(false);
        producto.setImagenPrincipalUrl("https://cdn.test/productos/foto-nueva.png");
        when(ocultos.fotosQueLoOcultan(10L)).thenReturn(List.of(fila));

        service.revisarTrasCambioDeFotos(10L);

        assertThat(producto.getVisibleCatalogo()).isTrue();
        verify(ocultos).cerrarDeProducto(eq(10L), eq(List.of(55L)), eq(ProductoOcultoPorFoto.ACTOR_VENDEDOR), any());
        verify(productos).save(producto);
        verify(cache).evictProductosPublicos();
    }

    @Test
    @DisplayName("con la foto rechazada todavía puesta (galería o 'en revisión') no se puede volver a publicar")
    void conFotoRechazadaNoPublica() {
        producto.setVisibleCatalogo(false);
        when(ocultos.fotosQueLoOcultan(10L)).thenReturn(List.of(fila));
        when(galeria.urlsDeProducto(10L)).thenReturn(List.of("https://hotclick.lat/api/public/imagenes/" + UUID_FOTO));

        service.revisarTrasCambioDeFotos(10L);
        assertThat(producto.getVisibleCatalogo()).isFalse();
        verify(productos, never()).save(any());

        assertThatThrownBy(() -> service.exigirPuedePublicar(10L, "https://cdn.test/otra.png"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(ProductoOcultoPorFoto.TEXTO_BLOQUEO);
        assertThat(service.evaluar(10L, Set.of(URL_FOTO))).isEqualTo(ProductoOcultoPorFoto.Estado.SIGUE_OCULTO);
        assertThat(service.evaluar(10L, Set.of())).isEqualTo(ProductoOcultoPorFoto.Estado.PUEDE_MOSTRARSE);
        verify(ocultos, never()).cerrarDeProducto(anyLong(), anyCollection(), anyString(), any());
    }

    @Test
    @DisplayName("publicar sin la foto rechazada: se cierra el ocultamiento y no se frena")
    void sinFotoRechazadaPublicaYCierra() {
        when(ocultos.fotosQueLoOcultan(10L)).thenReturn(List.of(fila));
        service.exigirPuedePublicar(10L, "https://cdn.test/otra.png");
        verify(ocultos).cerrarDeProducto(eq(10L), eq(List.of(55L)), eq(ProductoOcultoPorFoto.ACTOR_VENDEDOR), any());
    }

    @Test
    @DisplayName("producto sin ocultamiento: publicar no se frena")
    void sinOcultamientoPublica() {
        when(ocultos.fotosQueLoOcultan(10L)).thenReturn(List.of());
        service.exigirPuedePublicar(10L, URL_FOTO);
        assertThat(service.evaluar(10L, Set.of(URL_FOTO))).isEqualTo(ProductoOcultoPorFoto.Estado.SIN_OCULTAMIENTO);
        verify(ocultos, never()).cerrarDeProducto(anyLong(), anyCollection(), anyString(), any());
    }
}
