package com.hotclick.service.reposicion;

import com.hotclick.model.Producto;
import com.hotclick.model.SuscripcionReposicion;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SuscripcionReposicionRepository;
import com.hotclick.service.ResendEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** El correo «¡Volvió!» solo sale si el producto se puede abrir y comprar; si no, la suscripción queda pendiente. */
class AvisoReposicionVisibleTest {

    private final SuscripcionReposicionRepository suscripciones = mock(SuscripcionReposicionRepository.class);
    private final ProductoRepository productos = mock(ProductoRepository.class);
    private final ResendEmailService email = mock(ResendEmailService.class);
    private final ReposicionEmailBuilder plantilla = mock(ReposicionEmailBuilder.class);
    private final AvisoReposicionService service = new AvisoReposicionService(suscripciones, productos, email, plantilla);

    @BeforeEach
    void setUp() {
        when(plantilla.asunto(any())).thenReturn("asunto");
        when(plantilla.html(any())).thenReturn("<html/>");
        when(productos.esPublicable(7L)).thenReturn(true);
    }

    @Test
    void tiendaNoPublica_noEnviaYQuedaPendiente() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        when(productos.esPublicable(7L)).thenReturn(false);
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void tiendaPausada_noEnviaYQuedaPendiente() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        when(productos.contarDeTiendasPausadas(List.of(7L))).thenReturn(1L);
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void sinCargaPrevia_noEsTransicion() {
        assertFalse(productoVisible().seHizoVisibleConStock());
    }

    private Producto productoVisible() {
        Producto p = new Producto();
        p.setId(7L);
        p.setStockActual(3);
        p.setStockReservado(0);
        return p;
    }

    private SuscripcionReposicion suscripcion(Long id, String correo) {
        SuscripcionReposicion s = new SuscripcionReposicion();
        s.setId(id);
        s.setCorreo(correo);
        return s;
    }

    private void pendientes(SuscripcionReposicion... lista) {
        when(suscripciones.findByProducto_IdAndNotificadoFalse(7L)).thenReturn(List.of(lista));
    }

    @Test
    void productoVisible_envia() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        SuscripcionReposicion sus = suscripcion(1L, "ana@test.cr");
        pendientes(sus);
        when(suscripciones.reclamarParaAviso(eq(1L), any())).thenReturn(1);
        service.avisarSuscriptores(7L);
        verify(email, times(1)).send("ana@test.cr", "asunto", "<html/>");
        verify(suscripciones, never()).liberarAviso(any());
    }

    @Test
    void productoOculto_noEnviaYQuedaPendiente() {
        Producto p = productoVisible();
        p.setVisibleCatalogo(false);
        when(productos.findById(7L)).thenReturn(Optional.of(p));
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void productoInactivo_noEnviaYQuedaPendiente() {
        Producto p = productoVisible();
        p.setEstado(2);
        when(productos.findById(7L)).thenReturn(Optional.of(p));
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void productoVendido_noEnviaYQuedaPendiente() {
        Producto p = productoVisible();
        p.setVendido(true);
        when(productos.findById(7L)).thenReturn(Optional.of(p));
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void stockNulo_noEnvia() {
        Producto p = productoVisible();
        p.setStockActual(null);
        when(productos.findById(7L)).thenReturn(Optional.of(p));
        pendientes(suscripcion(1L, "ana@test.cr"));
        service.avisarSuscriptores(7L);
        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void suscripcionSinCorreo_noSeReclamaYLaListaSigue() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        SuscripcionReposicion sinCorreo = suscripcion(1L, " ");
        SuscripcionReposicion conCorreo = suscripcion(2L, "beto@test.cr");
        pendientes(sinCorreo, conCorreo);
        when(suscripciones.reclamarParaAviso(eq(2L), any())).thenReturn(1);
        service.avisarSuscriptores(7L);
        verify(suscripciones, never()).reclamarParaAviso(eq(1L), any());
        verify(email, times(1)).send("beto@test.cr", "asunto", "<html/>");
    }

    @Test
    void reclamoFallaEnLaPrimera_laSegundaSigue() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        SuscripcionReposicion primera = suscripcion(1L, "ana@test.cr");
        SuscripcionReposicion segunda = suscripcion(2L, "beto@test.cr");
        pendientes(primera, segunda);
        when(suscripciones.reclamarParaAviso(eq(1L), any())).thenThrow(new RuntimeException("bd caída"));
        when(suscripciones.reclamarParaAviso(eq(2L), any())).thenReturn(1);
        service.avisarSuscriptores(7L);
        verify(email, times(1)).send("beto@test.cr", "asunto", "<html/>");
    }

    @Test
    void reclamoFalla_noSeLiberaLaSuscripcion() {
        // Si el reclamo mismo falló, liberar sin condición podría revertir un aviso ya enviado por otra reposición concurrente.
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        pendientes(suscripcion(1L, "ana@test.cr"));
        when(suscripciones.reclamarParaAviso(eq(1L), any())).thenThrow(new RuntimeException("bd caída"));
        service.avisarSuscriptores(7L);
        verify(suscripciones, never()).liberarAviso(any());
    }

    @Test
    void envioFalla_laSuscripcionSiSeLibera() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        pendientes(suscripcion(1L, "ana@test.cr"));
        when(suscripciones.reclamarParaAviso(eq(1L), any())).thenReturn(1);
        doThrow(new RuntimeException("resend caído")).when(email).send(eq("ana@test.cr"), any(), any());
        service.avisarSuscriptores(7L);
        verify(suscripciones, times(1)).liberarAviso(1L);
    }

    @Test
    void productoOcultoAlCargar_luegoVisible_enviaElAviso() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        pendientes(suscripcion(1L, "ana@test.cr"));
        when(suscripciones.reclamarParaAviso(eq(1L), any())).thenReturn(1);

        ProductoStockListener listener = listenerQueAgenda(service);
        Producto p = productoVisible();
        p.setVisibleCatalogo(false);
        listener.alCargar(p); // quedó oculto al cargar: la suscripción sigue pendiente
        p.setVisibleCatalogo(true);
        listener.alActualizar(p); // se hace visible con stock: ahora sí se puede avisar

        verify(email, times(1)).send("ana@test.cr", "asunto", "<html/>");
    }

    @Test
    void productoSigueOculto_actualizacionNoDisparaAviso() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        pendientes(suscripcion(1L, "ana@test.cr"));

        ProductoStockListener listener = listenerQueAgenda(service);
        Producto p = productoVisible();
        p.setVisibleCatalogo(false);
        listener.alCargar(p);
        p.setStockActual(5);
        listener.alActualizar(p); // sigue oculto: sin aviso

        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void productoYaVisibleAlCargar_actualizacionNoReenviaAviso() {
        when(productos.findById(7L)).thenReturn(Optional.of(productoVisible()));
        pendientes(suscripcion(1L, "ana@test.cr"));

        ProductoStockListener listener = listenerQueAgenda(service);
        Producto p = productoVisible();
        listener.alCargar(p); // ya estaba visible con stock al cargar: sin transición
        p.setNombreProducto("nuevo nombre");
        listener.alActualizar(p);

        verifyNoInteractions(email);
        verify(suscripciones, never()).reclamarParaAviso(any(), any());
    }

    @Test
    void transicionVisibleConStock_modeloLaDetecta() {
        Producto p = productoVisible();
        p.setVisibleCatalogo(false);
        p.recordarStockDisponibleCargado();
        p.recordarVisibleConStockCargado();
        assertFalse(p.seHizoVisibleConStock());
        p.setVisibleCatalogo(true);
        assertTrue(p.seHizoVisibleConStock());
        p.recordarVisibleConStockCargado();
        assertFalse(p.seHizoVisibleConStock());
    }

    private ProductoStockListener listenerQueAgenda(AvisoReposicionService servicio) {
        ProductoStockListener listener = new ProductoStockListener();
        @SuppressWarnings("unchecked")
        ObjectProvider<AvisoReposicionService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(servicio);
        ReflectionTestUtils.setField(listener, "avisoReposicion", provider);
        return listener;
    }
}
