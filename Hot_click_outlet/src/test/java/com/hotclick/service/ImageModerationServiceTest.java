package com.hotclick.service;

import com.hotclick.model.ImagenModerada;
import com.hotclick.repository.ImagenModeracionEventoRepository;
import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.moderacion.AnalizadorImagen;
import com.hotclick.service.moderacion.ImagenRechazadaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Orquestador del filtro: modo prueba (sombra) no bloquea; modo real (activo) publica, pone en cuarentena o rechaza. */
class ImageModerationServiceTest {

    private AnalizadorImagen analizador;
    private SupabaseStorageService storage;
    private ImagenModeradaRepository repo;
    private ImagenModeracionEventoRepository eventos;
    private ImageModerationService service;
    private com.hotclick.service.moderacion.AvisoModeracionAdmin aviso;
    private MockMultipartFile foto;
    private final AtomicLong ids = new AtomicLong(1);
    private final java.util.Map<Long, ImagenModerada> guardadas = new java.util.HashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        analizador = mock(AnalizadorImagen.class);
        storage = mock(SupabaseStorageService.class);
        repo = mock(ImagenModeradaRepository.class);
        eventos = mock(ImagenModeracionEventoRepository.class);
        CompanyScope scope = mock(CompanyScope.class);
        when(scope.getCurrentEmpresaIdOrOwn()).thenReturn(7L);
        when(repo.save(any())).thenAnswer(inv -> {
            ImagenModerada f = inv.getArgument(0);
            if (f.getId() == null) f.setId(ids.getAndIncrement());
            guardadas.put(f.getId(), f);
            return f;
        });
        when(repo.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(guardadas.get((Long) inv.getArgument(0))));
        when(repo.findFirstBySha256AndEstadoInOrderByIdDesc(anyString(), any())).thenReturn(Optional.empty());
        when(storage.claveDeUrlPublica(anyString())).thenAnswer(inv -> "productos/x.png");
        // executor síncrono: el análisis "en segundo plano" corre en el test
        aviso = mock(com.hotclick.service.moderacion.AvisoModeracionAdmin.class);
        service = new ImageModerationService(analizador, storage, repo, eventos, scope, Runnable::run, aviso);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", out);
        foto = new MockMultipartFile("file", "f.png", "image/png", out.toByteArray());
    }

    private void veredicto(String estado, String motivo) {
        when(analizador.analizar(any(), anyLong())).thenReturn(new AnalizadorImagen.Veredicto(estado, motivo, "{}", 5));
    }

    @Test
    @DisplayName("modo sombra (prueba): publica como siempre, registra el veredicto y NO bloquea aunque sea rechazo")
    void sombraNoBloquea() throws Exception {
        service.modo = "sombra";
        when(storage.subirImagen(any(), eq("productos"))).thenReturn("https://cdn.test/productos/x.png");
        veredicto(ImagenModerada.RECHAZADA, "Desnudez o contenido sexual");

        String url = service.subirPublica(foto, "productos", "PRODUCTO");

        assertThat(url).isEqualTo("https://cdn.test/productos/x.png");
        ArgumentCaptor<ImagenModerada> cap = ArgumentCaptor.forClass(ImagenModerada.class);
        verify(repo, atLeastOnce()).save(cap.capture());
        ImagenModerada fila = cap.getValue();
        assertThat(fila.getEstado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(fila.getModo()).isEqualTo("sombra");
        assertThat(fila.getEmpresaId()).isEqualTo(7L);
        assertThat(fila.getSha256()).hasSize(64);
        verify(storage, never()).subirCuarentena(any(), anyString());
    }

    @Test
    @DisplayName("modo sombra: si registrar falla, la subida igual funciona")
    void sombraTolerante() throws Exception {
        service.modo = "sombra";
        when(storage.subirImagen(any(), anyString())).thenReturn("https://cdn.test/a.png");
        doThrow(new RuntimeException("db caída")).when(repo).save(any());
        assertThat(service.subirPublica(foto, "Marcas", "LOGO_MARCA")).isEqualTo("https://cdn.test/a.png");
    }

    @Test
    @DisplayName("modo activo: segura → se publica en el bucket público")
    void activoAprueba() throws Exception {
        service.modo = "activo";
        veredicto(ImagenModerada.APROBADA, null);
        when(storage.subirImagen(any(), eq("productos"))).thenReturn("https://cdn.test/productos/x.png");

        assertThat(service.subirPublica(foto, "productos", "PRODUCTO")).isEqualTo("https://cdn.test/productos/x.png");
        verify(storage, never()).subirCuarentena(any(), anyString());
    }

    @Test
    @DisplayName("modo activo: duda o servicio caído → cuarentena privada y URL 'en revisión' (fail-closed)")
    void activoDuda() throws Exception {
        service.modo = "activo";
        veredicto(ImagenModerada.PENDIENTE_REVISION, "No se pudo analizar");
        when(storage.subirCuarentena(any(), eq("png"))).thenReturn("cuarentena/abc.png");

        String url = service.subirPublica(foto, "productos", "PRODUCTO");

        assertThat(url).startsWith(ImageModerationService.RUTA_PUBLICA);
        verify(storage, never()).subirImagen(any(), anyString());
        ArgumentCaptor<ImagenModerada> cap = ArgumentCaptor.forClass(ImagenModerada.class);
        verify(repo, atLeastOnce()).save(cap.capture());
        assertThat(cap.getValue().getClaveCuarentena()).isEqualTo("cuarentena/abc.png");
        assertThat(cap.getValue().getEstado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
    }

    @Test
    @DisplayName("modo activo: claramente prohibida → 400 con motivo genérico, evidencia en privado, nada público")
    void activoRechaza() throws Exception {
        service.modo = "activo";
        veredicto(ImagenModerada.RECHAZADA, "Drogas ilegales");
        when(storage.subirCuarentena(any(), anyString())).thenReturn("cuarentena/x.png");

        assertThatThrownBy(() -> service.subirPublica(foto, "productos", "PRODUCTO"))
            .isInstanceOf(ImagenRechazadaException.class)
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Imagen rechazada: Drogas ilegales");
        verify(storage, never()).subirImagen(any(), anyString());
        verify(storage).subirCuarentena(any(), anyString());
    }

    @Test
    @DisplayName("misma foto ya resuelta → se reutiliza el veredicto sin volver a pagar el análisis")
    void reutilizaPorSha() throws Exception {
        service.modo = "activo";
        ImagenModerada previa = new ImagenModerada();
        previa.setId(99L);
        previa.setEstado(ImagenModerada.RECHAZADA);
        previa.setMotivo("Desnudez o contenido sexual");
        when(repo.findFirstBySha256AndEstadoInOrderByIdDesc(anyString(), any())).thenReturn(Optional.of(previa));
        when(storage.subirCuarentena(any(), anyString())).thenReturn("cuarentena/y.png");

        assertThatThrownBy(() -> service.subirPublica(foto, "productos", "PRODUCTO"))
            .isInstanceOf(ImagenRechazadaException.class);
        verify(analizador, never()).analizar(any(), anyLong());
    }

    @Test
    @DisplayName("modo off: sube directo, sin analizar ni registrar")
    void off() throws Exception {
        service.modo = "off";
        when(storage.subirImagen(any(), anyString())).thenReturn("https://cdn.test/a.png");
        assertThat(service.subirPublica(foto, "productos", "PRODUCTO")).isEqualTo("https://cdn.test/a.png");
        verifyNoInteractions(analizador, repo);
    }

    @Test
    @DisplayName("un valor raro en el flag cae en sombra (nunca apaga el registro por error de tipeo)")
    void modoDesconocido() {
        service.modo = "ACTIVADO";
        assertThat(service.modo()).isEqualTo("sombra");
        service.modo = " Activo ";
        assertThat(service.modo()).isEqualTo("activo");
    }

    @Test
    @DisplayName("admin aprueba una imagen en cuarentena → se publica y deja de estar en privado")
    void adminAprueba() {
        ImagenModerada f = new ImagenModerada();
        f.setId(5L);
        f.setEstado(ImagenModerada.PENDIENTE_REVISION);
        f.setClaveCuarentena("cuarentena/a.jpg");
        f.setExtension("jpg");
        f.setCarpeta("productos");
        when(repo.findById(5L)).thenReturn(Optional.of(f));
        when(storage.publicarDesdeCuarentena("cuarentena/a.jpg", "jpg", "productos")).thenReturn("https://cdn.test/productos/a.jpg");

        ImagenModerada r = service.aprobar(5L, 1L);

        assertThat(r.getEstado()).isEqualTo(ImagenModerada.APROBADA);
        assertThat(r.getUrlPublica()).isEqualTo("https://cdn.test/productos/a.jpg");
        assertThat(r.getClaveCuarentena()).isNull();
        assertThat(r.getRevisadoPor()).isEqualTo(1L);
        verify(eventos).save(any());
    }

    @Test
    @DisplayName("admin rechaza: queda RECHAZADA con el motivo y la evidencia sigue privada")
    void adminRechaza() {
        ImagenModerada f = new ImagenModerada();
        f.setId(6L);
        f.setClaveCuarentena("cuarentena/b.jpg");
        when(repo.findById(6L)).thenReturn(Optional.of(f));

        ImagenModerada r = service.rechazar(6L, 1L, "foto de otro producto");

        assertThat(r.getEstado()).isEqualTo(ImagenModerada.RECHAZADA);
        assertThat(r.getMotivo()).isEqualTo("foto de otro producto");
        assertThat(r.getClaveCuarentena()).isEqualTo("cuarentena/b.jpg");
        verify(storage, never()).publicarDesdeCuarentena(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("admin rechaza en modo activo → pide ocultar los productos publicados que usan la foto")
    void adminRechazaActivoOcultaProductos() {
        var oculto = mock(com.hotclick.service.moderacion.ProductoOcultoPorFoto.class);
        service.setOcultoPorFoto(oculto);
        service.modo = "activo";
        ImagenModerada f = new ImagenModerada();
        f.setId(8L);
        when(repo.findById(8L)).thenReturn(Optional.of(f));

        service.rechazar(8L, 1L, "no corresponde");

        verify(oculto).alRechazar(f, true);
    }

    @Test
    @DisplayName("admin rechaza en modo sombra → solo registra (ocultar con modoActivo=false)")
    void adminRechazaSombraNoOculta() {
        var oculto = mock(com.hotclick.service.moderacion.ProductoOcultoPorFoto.class);
        service.setOcultoPorFoto(oculto);
        service.modo = "sombra";
        ImagenModerada f = new ImagenModerada();
        f.setId(9L);
        when(repo.findById(9L)).thenReturn(Optional.of(f));

        service.rechazar(9L, 1L, null);

        verify(oculto).alRechazar(f, false);
    }

    @Test
    @DisplayName("admin aprueba → restaura los productos que este flujo ocultó")
    void adminApruebaRestaura() {
        var oculto = mock(com.hotclick.service.moderacion.ProductoOcultoPorFoto.class);
        service.setOcultoPorFoto(oculto);
        ImagenModerada f = new ImagenModerada();
        f.setId(11L);
        f.setEstado(ImagenModerada.RECHAZADA);
        when(repo.findById(11L)).thenReturn(Optional.of(f));

        service.aprobar(11L, 2L);

        verify(oculto).alAprobar(f, 2L);
    }

    @Test
    @DisplayName("re-moderación: analiza solo las fotos sin fila, respeta el límite y nunca toca el bucket público")
    void remoderacion() throws Exception {
        when(storage.prefijoUrlPublica()).thenReturn("https://cdn.test");
        when(repo.urlsDeProductosConPrefijo("https://cdn.test/")).thenReturn(List.of(
            "https://cdn.test/productos/1.jpg", "https://cdn.test/productos/2.jpg", "https://cdn.test/productos/3.jpg"));
        when(storage.claveDeUrlPublica(anyString())).thenAnswer(inv -> ((String) inv.getArgument(0)).substring("https://cdn.test/".length()));
        when(repo.clavesPublicasRegistradas()).thenReturn(new java.util.HashSet<>(java.util.Set.of("productos/1.jpg")));
        when(storage.leerPublico(anyString())).thenReturn(new byte[]{1, 2, 3});
        veredicto(ImagenModerada.APROBADA, null);

        var r = new com.hotclick.service.moderacion.RemoderacionImagenes(service, storage, repo).lote(1);

        assertThat(r.get("procesadas")).isEqualTo(1);
        assertThat(r.get("restantes")).isEqualTo(1);
        verify(storage, never()).subirImagen(any(), anyString());
        verify(storage, never()).subirCuarentena(any(), anyString());
    }

    @Test
    @DisplayName("rechazo grave en modo activo → avisa al admin (el aviso decide si es grave), y sigue el 400")
    void activoRechazoAvisaAlAdmin() throws Exception {
        service.modo = "activo";
        veredicto(ImagenModerada.RECHAZADA, "Posible menor en contexto inapropiado");
        when(storage.subirCuarentena(any(), anyString())).thenReturn("cuarentena/m.png");

        assertThatThrownBy(() -> service.subirPublica(foto, "productos", "PRODUCTO"))
            .isInstanceOf(ImagenRechazadaException.class);
        ArgumentCaptor<ImagenModerada> cap = ArgumentCaptor.forClass(ImagenModerada.class);
        verify(aviso).avisar(cap.capture());
        assertThat(cap.getValue().getModo()).isEqualTo("activo");
        assertThat(cap.getValue().getClaveCuarentena()).isEqualTo("cuarentena/m.png");
    }

    @Test
    @DisplayName("rechazo en modo sombra → también avisa (el aviso lo marca como modo prueba); en duda no avisa")
    void sombraRechazoAvisa() throws Exception {
        service.modo = "sombra";
        when(storage.subirImagen(any(), eq("productos"))).thenReturn("https://cdn.test/productos/x.png");
        veredicto(ImagenModerada.RECHAZADA, "Desnudez o contenido sexual");
        service.subirPublica(foto, "productos", "PRODUCTO");
        verify(aviso, times(1)).avisar(argThat(f -> "sombra".equals(f.getModo())));

        veredicto(ImagenModerada.PENDIENTE_REVISION, "Contenido dudoso");
        service.subirPublica(foto, "productos", "PRODUCTO");
        verify(aviso, times(1)).avisar(any());
    }

    // ── Hallazgo 2: fotos privadas (solicitudes de servicio) y URLs registradas ──

    @Test
    @DisplayName("foto de solicitud en modo activo: va a privado, pasa por el filtro y si es prohibida se rechaza")
    void solicitudActivoRechazada() throws Exception {
        service.modo = "activo";
        when(storage.subirPrivadaLimpia(any(), eq("png"), eq("privado/servicios-solicitudes")))
            .thenReturn("privado/servicios-solicitudes/a.png");
        veredicto(ImagenModerada.RECHAZADA, "Desnudez o contenido sexual");

        assertThatThrownBy(() -> service.subirPrivadaModerada(foto, "privado/servicios-solicitudes", ImageModerationService.ORIGEN_SOLICITUD))
            .isInstanceOf(ImagenRechazadaException.class);
        verify(storage, never()).subirImagen(any(), anyString());
        ImagenModerada fila = guardadas.values().iterator().next();
        assertThat(fila.getOrigen()).isEqualTo(ImageModerationService.ORIGEN_SOLICITUD);
        assertThat(fila.getClaveCuarentena()).isEqualTo("privado/servicios-solicitudes/a.png");
        assertThat(fila.getClavePublica()).isNull();
    }

    @Test
    @DisplayName("foto de solicitud en modo sombra: se guarda en privado, se registra y se analiza")
    void solicitudSombraSeAnaliza() throws Exception {
        service.modo = "sombra";
        when(storage.subirPrivadaLimpia(any(), eq("png"), anyString())).thenReturn("privado/servicios-solicitudes/b.png");
        veredicto(ImagenModerada.APROBADA, null);

        String clave = service.subirPrivadaModerada(foto, "privado/servicios-solicitudes", ImageModerationService.ORIGEN_SOLICITUD);

        assertThat(clave).isEqualTo("privado/servicios-solicitudes/b.png");
        verify(analizador).analizar(any(), anyLong());
        assertThat(guardadas.values()).singleElement().extracting(ImagenModerada::getEstado).isEqualTo(ImagenModerada.APROBADA);
    }

    @Test
    @DisplayName("aprobar una foto privada de solicitud NO la publica")
    void aprobarPrivadaNoPublica() {
        ImagenModerada f = new ImagenModerada();
        f.setId(9L);
        f.setOrigen(ImageModerationService.ORIGEN_SOLICITUD);
        f.setEstado(ImagenModerada.PENDIENTE_REVISION);
        f.setClaveCuarentena("privado/servicios-solicitudes/c.jpg");
        when(repo.findById(9L)).thenReturn(Optional.of(f));

        ImagenModerada r = service.aprobar(9L, 1L);

        assertThat(r.getEstado()).isEqualTo(ImagenModerada.APROBADA);
        assertThat(r.getClaveCuarentena()).isEqualTo("privado/servicios-solicitudes/c.jpg");
        verify(storage, never()).publicarDesdeCuarentena(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("clavePublicaUsable: sin fila → no; activo exige APROBADA; sombra basta registrada; nunca una privada")
    void clavePublicaUsable() {
        ImagenModerada pendiente = new ImagenModerada();
        pendiente.setEstado(ImagenModerada.PENDIENTE_ANALISIS);
        pendiente.setOrigen("PRODUCTO");
        when(repo.findFirstByClavePublicaOrderByIdDesc("productos/p.jpg")).thenReturn(Optional.of(pendiente));
        when(repo.findFirstByClavePublicaOrderByIdDesc("productos/nadie.jpg")).thenReturn(Optional.empty());

        service.modo = "activo";
        assertThat(service.clavePublicaUsable("productos/nadie.jpg")).isFalse();
        assertThat(service.clavePublicaUsable("productos/p.jpg")).isFalse();
        pendiente.setEstado(ImagenModerada.APROBADA);
        assertThat(service.clavePublicaUsable("productos/p.jpg")).isTrue();

        service.modo = "sombra";
        pendiente.setEstado(ImagenModerada.PENDIENTE_ANALISIS);
        assertThat(service.clavePublicaUsable("productos/p.jpg")).isTrue();
        assertThat(service.clavePublicaUsable("productos/nadie.jpg")).isFalse();
        pendiente.setOrigen(ImageModerationService.ORIGEN_SOLICITUD);
        assertThat(service.clavePublicaUsable("productos/p.jpg")).isFalse();
    }
}
