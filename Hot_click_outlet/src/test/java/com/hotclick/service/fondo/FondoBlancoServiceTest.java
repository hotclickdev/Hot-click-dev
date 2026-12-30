package com.hotclick.service.fondo;

import com.hotclick.service.SupabaseStorageService;
import com.hotclick.service.fondo.FondoBlancoService.Codigo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class FondoBlancoServiceTest {

    private static final String BASE = "https://bucket.example/o/";
    private static final String FOTO = BASE + "productos/abc.jpg";

    private SupabaseStorageService storage;
    private CupoFondoBlancoService cupos;
    private FondoBlancoService service;
    private ClienteFalso cliente;

    /** Cliente del sidecar sin red: devuelve lo que diga el test. */
    static class ClienteFalso extends ClienteQuitaFondo {
        volatile boolean sano = true;
        volatile Supplier<byte[]> respuesta;
        volatile CountDownLatch bloqueo;
        volatile int llamadas;

        ClienteFalso() {
            super("http://127.0.0.1:1", "u2net", Duration.ofSeconds(1));
        }

        @Override
        public boolean disponible() {
            return sano;
        }

        @Override
        public byte[] quitarFondo(byte[] imagen) {
            llamadas++;
            if (bloqueo != null) {
                try {
                    bloqueo.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return respuesta.get();
        }
    }

    static byte[] png(int w, int h, boolean alfa) {
        BufferedImage img = new BufferedImage(w, h, alfa ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void setUp() {
        storage = mock(SupabaseStorageService.class);
        cupos = mock(CupoFondoBlancoService.class);
        when(storage.claveDeUrlPublica(anyString())).thenAnswer(inv -> {
            String u = inv.getArgument(0);
            return u.startsWith(BASE) ? u.substring(BASE.length()) : null;
        });
        when(storage.leerPublico("productos/abc.jpg")).thenReturn(png(1600, 800, false));
        when(cupos.reservar(anyLong())).thenReturn(true);
        when(cupos.hoy()).thenReturn(LocalDate.of(2026, 12, 1));
        service = new FondoBlancoService(storage, cupos);
        cliente = new ClienteFalso();
        cliente.respuesta = () -> png(1024, 512, true);
    }

    @AfterEach
    void tearDown() {
        service.detener();
    }

    private FondoBlancoService.Estado esperar(String id, Long empresa, Long usuario) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            FondoBlancoService.Estado e = service.estado(id, empresa, usuario).orElseThrow();
            if (!e.estado().equals(FondoBlancoService.EN_COLA) && !e.estado().equals(FondoBlancoService.PROCESANDO)) {
                return e;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("el trabajo no terminó");
    }

    private Codigo rechazo(Runnable r) {
        try {
            r.run();
        } catch (FondoBlancoService.RechazoException e) {
            return e.codigo();
        }
        throw new AssertionError("no rechazó");
    }

    @Test
    void apagadoPorDefecto() {
        service.iniciar();
        assertThat(service.activo()).isFalse();
        assertThat(rechazo(() -> service.encolar(FOTO, 1L, 10L))).isEqualTo(Codigo.APAGADO);
        verifyNoInteractions(cupos);
    }

    @Test
    void conUnModeloNoPermitidoQuedaApagado() {
        service.enabled = true;
        service.modelo = "bria-rmbg";
        service.iniciar();
        assertThat(service.activo()).isFalse();
    }

    @Test
    void prendidoConU2netQuedaActivo() {
        service.enabled = true;
        service.iniciar();
        assertThat(service.activo()).isTrue();
    }

    @Test
    void fotoListaSobreBlancoSinGuardarNada() throws Exception {
        service.iniciarCon(cliente);
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        FondoBlancoService.Estado fin = esperar(e.id(), 1L, 10L);

        assertThat(fin.estado()).isEqualTo(FondoBlancoService.LISTO);
        assertThat(fin.imagenJpg()[0] & 0xFF).isEqualTo(0xFF);
        assertThat(fin.imagenJpg()[1] & 0xFF).isEqualTo(0xD8);
        verify(cupos).reservar(1L);
        verify(cupos, never()).devolver(anyLong(), any());
        // Ni la original ni el resultado se suben ni se borran aquí: "Usar" pasa por /api/productos/imagen.
        verify(storage, never()).subirImagenBytes(any(), any(), any());
        verify(storage, never()).subirImagen(any(), any());
    }

    @Test
    void otroNegocioNoVeElTrabajo() throws Exception {
        service.iniciarCon(cliente);
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        esperar(e.id(), 1L, 10L);
        assertThat(service.estado(e.id(), 2L, 20L)).isEmpty();
        assertThat(service.estado(e.id(), null, 20L)).isEmpty();
        assertThat(service.estado("no-existe", 1L, 10L)).isEmpty();
    }

    @Test
    void soloFotosDeProductoDelBucketPropio() {
        service.iniciarCon(cliente);
        assertThat(rechazo(() -> service.encolar("http://169.254.169.254/latest/meta-data", 1L, 10L)))
            .isEqualTo(Codigo.URL_INVALIDA);
        assertThat(rechazo(() -> service.encolar("http://hotclick-fondo:7000/salud", 1L, 10L)))
            .isEqualTo(Codigo.URL_INVALIDA);
        assertThat(rechazo(() -> service.encolar(BASE + "logos/x.png", 1L, 10L))).isEqualTo(Codigo.URL_INVALIDA);
        assertThat(rechazo(() -> service.encolar(BASE + "privado/comprobantes-sinpe/x.png", 1L, 10L)))
            .isEqualTo(Codigo.URL_INVALIDA);
        assertThat(rechazo(() -> service.encolar(null, 1L, 10L))).isEqualTo(Codigo.URL_INVALIDA);
        assertThat(rechazo(() -> service.encolar("/api/public/imagenes/uuid", 1L, 10L)))
            .isEqualTo(Codigo.EN_REVISION);
        verifyNoInteractions(cupos);
    }

    @Test
    void sinCupoNoEncola() {
        service.iniciarCon(cliente);
        when(cupos.reservar(1L)).thenReturn(false);
        assertThat(rechazo(() -> service.encolar(FOTO, 1L, 10L))).isEqualTo(Codigo.SIN_CUPO);
        assertThat(cliente.llamadas).isZero();
    }

    @Test
    void servicioCaidoAvisaSinGastarCupo() {
        service.iniciarCon(cliente);
        cliente.sano = false;
        assertThat(rechazo(() -> service.encolar(FOTO, 1L, 10L))).isEqualTo(Codigo.NO_DISPONIBLE);
        verify(cupos, never()).reservar(anyLong());
    }

    @Test
    void siElServicioFallaSeDevuelveElCupo() throws Exception {
        service.iniciarCon(cliente);
        cliente.respuesta = () -> {
            throw new ClienteQuitaFondo.ServicioNoDisponibleException("timeout");
        };
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        FondoBlancoService.Estado fin = esperar(e.id(), 1L, 10L);
        assertThat(fin.estado()).isEqualTo(FondoBlancoService.ERROR);
        assertThat(fin.codigo()).isEqualTo(Codigo.NO_DISPONIBLE);
        assertThat(fin.imagenJpg()).isNull();
        verify(cupos, timeout(1000)).devolver(1L, LocalDate.of(2026, 12, 1));
    }

    @Test
    void respuestaQueNoEsImagenSeDevuelveElCupo() throws Exception {
        service.iniciarCon(cliente);
        cliente.respuesta = () -> "<html>".getBytes();
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        FondoBlancoService.Estado fin = esperar(e.id(), 1L, 10L);
        assertThat(fin.codigo()).isEqualTo(Codigo.IMAGEN_INVALIDA);
        verify(cupos, timeout(1000)).devolver(1L, LocalDate.of(2026, 12, 1));
    }

    @Test
    void unaFotoALaVezYTopePorNegocio() throws Exception {
        service.porNegocioMax = 2;
        service.iniciarCon(cliente);
        cliente.bloqueo = new CountDownLatch(1);
        FondoBlancoService.Estado a = service.encolar(FOTO, 1L, 10L);
        FondoBlancoService.Estado b = service.encolar(FOTO, 1L, 10L);
        assertThat(rechazo(() -> service.encolar(FOTO, 1L, 10L))).isEqualTo(Codigo.COLA_LLENA);
        // Otro negocio sí puede encolar; el trabajador sigue siendo uno solo.
        FondoBlancoService.Estado c = service.encolar(FOTO, 2L, 20L);
        assertThat(cliente.llamadas).isLessThanOrEqualTo(1);
        cliente.bloqueo.countDown();
        assertThat(esperar(a.id(), 1L, 10L).estado()).isEqualTo(FondoBlancoService.LISTO);
        assertThat(esperar(b.id(), 1L, 10L).estado()).isEqualTo(FondoBlancoService.LISTO);
        assertThat(esperar(c.id(), 2L, 20L).estado()).isEqualTo(FondoBlancoService.LISTO);
        assertThat(cliente.llamadas).isEqualTo(3);
    }

    @Test
    void colaGlobalLlenaRechazaYDevuelve() {
        service.colaMax = 1;
        service.porNegocioMax = 10;
        service.iniciarCon(cliente);
        cliente.bloqueo = new CountDownLatch(1);
        service.encolar(FOTO, 1L, 10L); // lo toma el trabajador
        // espera a que el trabajador lo saque de la cola
        for (int i = 0; i < 100 && cliente.llamadas == 0; i++) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        service.encolar(FOTO, 2L, 20L); // queda en la cola (1 lugar)
        assertThat(rechazo(() -> service.encolar(FOTO, 3L, 30L))).isEqualTo(Codigo.COLA_LLENA);
        cliente.bloqueo.countDown();
    }

    @Test
    void adminSinNegocioNoGastaCupo() throws Exception {
        service.iniciarCon(cliente);
        FondoBlancoService.Estado e = service.encolar(FOTO, null, 7L);
        assertThat(esperar(e.id(), null, 7L).estado()).isEqualTo(FondoBlancoService.LISTO);
        assertThat(service.estado(e.id(), null, 8L)).isEmpty();
        verifyNoInteractions(cupos);
    }

    @Test
    void imagenEnormeSeRechazaSinLlamarAlServicio() throws Exception {
        service.iniciarCon(cliente);
        // Cabecera PNG de 20000 x 20000: se mide antes de decodificar.
        when(storage.leerPublico("productos/abc.jpg")).thenReturn(png(1, 1, false));
        byte[] p = png(1, 1, false);
        p[16] = 0; p[17] = 0; p[18] = 0x4E; p[19] = 0x20; // ancho 20000
        p[20] = 0; p[21] = 0; p[22] = 0x4E; p[23] = 0x20; // alto 20000
        when(storage.leerPublico("productos/abc.jpg")).thenReturn(p);
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        FondoBlancoService.Estado fin = esperar(e.id(), 1L, 10L);
        assertThat(fin.codigo()).isEqualTo(Codigo.IMAGEN_INVALIDA);
        assertThat(cliente.llamadas).isZero();
    }

    @Test
    void losResultadosViejosSeBorranDeLaMemoria() throws Exception {
        service.retencionMs = 0;
        service.iniciarCon(cliente);
        FondoBlancoService.Estado e = service.encolar(FOTO, 1L, 10L);
        esperar(e.id(), 1L, 10L);
        Thread.sleep(5);
        service.limpiar();
        assertThat(service.trabajosEnMemoria()).isZero();
    }

    @Test
    void rechazoAlEncolarNoCreaTrabajo() {
        service.iniciarCon(cliente);
        assertThatThrownBy(() -> service.encolar("x", 1L, 10L)).isInstanceOf(FondoBlancoService.RechazoException.class);
        assertThat(service.trabajosEnMemoria()).isZero();
    }
}
