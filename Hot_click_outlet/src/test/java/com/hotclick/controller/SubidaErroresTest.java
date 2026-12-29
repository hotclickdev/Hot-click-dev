package com.hotclick.controller;

import com.hotclick.controller.producto.ProductoDeleteImagenHandler;
import com.hotclick.service.EncargoService;
import com.hotclick.service.TicketSoporteService;
import com.hotclick.service.SupabaseStorageService;
import com.hotclick.service.inventario.InventarioPaqueteService;
import com.hotclick.service.producto.ProductoModerationFacade;
import com.hotclick.service.solicitud.SolicitudServicioFotos;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Ante fallos internos de storage, ninguna respuesta HTTP expone mensajes internos
 * ni nombres de excepción: el cliente recibe un mensaje fijo y el detalle queda en el log.
 */
class SubidaErroresTest {

    /** Excepción de la dependencia de subida con texto interno (host, puerto y clase interna). */
    private static RuntimeException falloDeStorage() {
        RuntimeException interna = null;
        try {
            throw new IllegalStateException("Connection refused: db.supabase.co:5432 (java.net.ConnectException)");
        } catch (IllegalStateException e) {
            interna = e;
        }
        return interna;
    }

    private static MockMultipartFile foto() {
        try {
            var img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            var out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return new MockMultipartFile("file", "foto.png", "image/png", out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("POST /api/servicios/fotos: fallo de storage → mensaje fijo sin texto interno")
    void serviciosFotos() throws Exception {
        SolicitudServicioFotos fotos = mock(SolicitudServicioFotos.class);
        when(fotos.subir(any())).thenAnswer(inv -> { throw falloDeStorage(); });
        SolicitudServicioController c = new SolicitudServicioController();
        ReflectionTestUtils.setField(c, "fotos", fotos);
        var body = c.subirFoto(foto()).getBody();
        assertThat(body.getMessage()).isEqualTo("No se pudo subir la foto. Intentá de nuevo.");
        assertThat(body.getMessage()).doesNotContain("supabase", "ConnectException", "Exception");
    }

    @Test
    @DisplayName("POST /api/public/encargos/imagenes: fallo de storage → mensaje fijo sin texto interno")
    void encargosImagenes() throws Exception {
        EncargoService encargoService = mock(EncargoService.class);
        when(encargoService.subirImagen(any())).thenAnswer(inv -> { throw falloDeStorage(); });
        EncargoPublicController c = new EncargoPublicController();
        ReflectionTestUtils.setField(c, "encargoService", encargoService);
        var body = c.subirImagen(foto()).getBody();
        assertThat(body.getMessage()).isEqualTo("No se pudo subir la imagen. Intentá de nuevo.");
        assertThat(body.getMessage()).doesNotContain("supabase", "ConnectException", "Exception");
    }

    @Test
    @DisplayName("POST /api/productos/imagen: fallo de storage → mensaje fijo sin texto interno")
    void productosImagen() throws Exception {
        ProductoModerationFacade facade = mock(ProductoModerationFacade.class);
        when(facade.subirImagen(any(), any())).thenAnswer(inv -> { throw falloDeStorage(); });
        ProductoDeleteImagenHandler c = new ProductoDeleteImagenHandler();
        ReflectionTestUtils.setField(c, "productoModerationFacade", facade);
        var body = c.subirImagen(foto(), null).getBody();
        assertThat(body.getMessage()).isEqualTo("No se pudo subir la imagen. Intentá de nuevo.");
        assertThat(body.getMessage()).doesNotContain("supabase", "ConnectException", "Exception");
    }

    @Test
    @DisplayName("POST /api/inventario/imagen: fallo de storage → mensaje fijo sin texto interno")
    void inventarioImagen() throws Exception {
        InventarioPaqueteService service = mock(InventarioPaqueteService.class);
        when(service.subirImagen(any())).thenAnswer(inv -> { throw falloDeStorage(); });
        var body = new InventarioPaqueteController(service).subirImagen(foto()).getBody();
        assertThat(body.getMessage()).isEqualTo("No se pudo subir la imagen. Intentá de nuevo.");
        assertThat(body.getMessage()).doesNotContain("supabase", "ConnectException", "Exception");
    }

    @Test
    @DisplayName("POST /api/soporte/tickets/fotos: fallo de storage → mensaje fijo sin texto interno")
    void soporteFotos() throws Exception {
        SupabaseStorageService storage = mock(SupabaseStorageService.class);
        when(storage.subirImagenPrivada(any(), anyString())).thenAnswer(inv -> { throw falloDeStorage(); });
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        TicketSoporteController c = new TicketSoporteController(
            mock(TicketSoporteService.class), storage);
        ReflectionTestUtils.setField(c, "companyScope", scope);
        var body = c.subirFoto(foto()).getBody();
        assertThat(body.getMessage()).isEqualTo("No se pudo subir la foto. Intentá de nuevo.");
        assertThat(body.getMessage()).doesNotContain("supabase", "ConnectException", "Exception");
    }
}
