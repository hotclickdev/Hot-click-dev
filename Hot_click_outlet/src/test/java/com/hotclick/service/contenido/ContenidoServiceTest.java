package com.hotclick.service.contenido;

import com.hotclick.dto.contenido.ContenidoRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModerada;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.contacto.ContactoPublicoService;
import com.hotclick.service.moderacion.ImagenRechazadaException;
import com.hotclick.service.moderacion.PoliticaModeracionImagen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContenidoServiceTest {

    private static final Long A = 7L;
    private static final Long B = 8L;

    private ContenidoRepository repo;
    private EmpresaRepository empresas;
    private ProductoRepository productos;
    private ImageModerationService moderacion;
    private ContactoPublicoService contacto;
    private AlmacenVideoContenido almacen;
    private ContenidoSubidaService subidas;
    private ContenidoService service;

    @BeforeEach
    void preparar() {
        repo = mock(ContenidoRepository.class);
        empresas = mock(EmpresaRepository.class);
        productos = mock(ProductoRepository.class);
        moderacion = mock(ImageModerationService.class);
        contacto = mock(ContactoPublicoService.class);
        almacen = mock(AlmacenVideoContenido.class);
        subidas = mock(ContenidoSubidaService.class);
        when(repo.save(any(Contenido.class))).thenAnswer(i -> {
            Contenido c = i.getArgument(0);
            if (c.getId() == null) c.setId(100L);
            return c;
        });
        when(empresas.findNombrePlanEfectivo(A)).thenReturn(Optional.of("PYME"));
        when(almacen.urlPublica(any())).thenAnswer(i -> "https://cdn.test/" + i.getArgument(0));
        service = new ContenidoService(repo, empresas, productos, moderacion, new TextModerationService(), contacto, almacen, new ContenidoPersistencia(repo), subidas,
            mock(com.hotclick.repository.AuditoriaAdminRepository.class));
    }

    private static ContenidoRequest req(List<String> imagenes, String videoUrl, String videoClave, List<Long> productos) {
        return new ContenidoRequest("detras", "Así hacemos el pan", "Desde las 4 a. m.", List.of("Amasar", "Hornear"),
            imagenes, videoUrl, videoClave, productos);
    }

    private static ContenidoRequest simple() {
        return req(List.of(), null, null, List.of());
    }

    private Contenido existente(Long empresa, String estado) {
        Contenido c = new Contenido();
        c.setId(5L);
        c.setEmpresaId(empresa);
        c.setTipo("DETRAS");
        c.setTitulo("Existente");
        c.setEstado(estado);
        return c;
    }

    // ── crear / editar ────────────────────────────────────────────────────────

    @Test
    @DisplayName("crear: el negocio es el del token (parámetro), el estado es BORRADOR y el tipo se normaliza")
    void crear() {
        var v = service.crear(A, simple());
        assertThat(v.empresaId()).isEqualTo(A);
        assertThat(v.estado()).isEqualTo(Contenido.BORRADOR);
        assertThat(v.tipo()).isEqualTo("DETRAS");
        assertThat(v.pasos()).containsExactly("Amasar", "Hornear");
        assertThat(v.vistas()).isZero();
    }

    @Test
    @DisplayName("tipo inválido o título vacío → error")
    void validaciones() {
        assertThatThrownBy(() -> service.crear(A, new ContenidoRequest("OTRO", "t", null, null, null, null, null, null)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.crear(A, new ContenidoRequest("USO", "   ", null, null, null, null, null, null)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("texto no permitido en la plataforma → error y no se guarda")
    void textoBloqueado() {
        var r = new ContenidoRequest("USO", "Video porno casero", null, null, null, null, null, null);
        assertThatThrownBy(() -> service.crear(A, r)).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El contenido de la publicación no está permitido en la plataforma");
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("productos relacionados: ajenos o inexistentes se rechazan; más de 3 se rechaza")
    void productosAjenos() {
        when(productos.contarPorIdsYEmpresa(anyCollection(), eq(A))).thenReturn(1L); // pidió 2, solo 1 es suyo
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, null, List.of(1L, 2L))))
            .hasMessage("Solo podés relacionar productos de tu negocio");
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, null, List.of(1L, 2L, 3L, 4L))))
            .isInstanceOf(IllegalArgumentException.class);
        when(productos.contarPorIdsYEmpresa(anyCollection(), eq(A))).thenReturn(2L);
        assertThat(service.crear(A, req(List.of(), null, null, List.of(1L, 2L, 2L))).productoIds()).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("fotos: solo las que el negocio subió por el espacio de contenido; las de otro negocio se rechazan")
    void fotosAjenas() {
        String propia = "https://cdn.test/contenido/a.jpg";
        String ajena = "https://cdn.test/contenido/b.jpg";
        when(moderacion.esImagenDeContenidoDe(propia, A)).thenReturn(true);
        when(moderacion.esImagenDeContenidoDe(ajena, A)).thenReturn(false);
        assertThat(service.crear(A, req(List.of(propia), null, null, List.of())).imagenes()).containsExactly(propia);
        assertThatThrownBy(() -> service.crear(A, req(List.of(ajena), null, null, List.of())))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.crear(A, req(List.of("a", "b", "c", "d", "e", "f"), null, null, List.of())))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("video por enlace: YouTube pasa; Instagram solo si el plan permite redes; otro dominio se rechaza")
    void videoPorEnlace() {
        when(contacto.permiteContacto(A)).thenReturn(false);
        assertThat(service.crear(A, req(List.of(), "https://youtu.be/abc", null, List.of())).videoUrl()).isEqualTo("https://youtu.be/abc");
        assertThatThrownBy(() -> service.crear(A, req(List.of(), "https://www.instagram.com/reel/x", null, List.of())))
            .isInstanceOf(IllegalArgumentException.class);
        when(contacto.permiteContacto(A)).thenReturn(true);
        assertThat(service.crear(A, req(List.of(), "https://www.instagram.com/reel/x", null, List.of())).videoUrl()).isNotNull();
        assertThatThrownBy(() -> service.crear(A, req(List.of(), "https://vimeo.com/1", null, List.of())))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("enlace y archivo de video a la vez → error")
    void videoDoble() {
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        assertThatThrownBy(() -> service.crear(A, req(List.of(), "https://youtu.be/abc", clave, List.of())))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("video archivo: la clave tiene que ser del negocio y estar registrada; el estado sale de la tabla de subidas, no del bucket")
    void videoArchivo() {
        String otra = "contenido/videos/8/" + UUID.randomUUID() + ".mp4";
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, otra, List.of()))).isInstanceOf(IllegalArgumentException.class);

        String propia = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        when(subidas.veredicto(A, propia)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, propia, List.of()))).isInstanceOf(IllegalArgumentException.class);

        when(subidas.veredicto(A, propia)).thenReturn(Optional.of(ContenidoSubida.EN_REVISION));
        var v = service.crear(A, req(List.of(), null, propia, List.of()));
        assertThat(v.videoEnRevision()).isTrue();
        assertThat(v.videoArchivoUrl()).isNull();

        when(subidas.veredicto(A, propia)).thenReturn(Optional.of(ContenidoSubida.APROBADA));
        var p = service.crear(A, req(List.of(), null, propia, List.of()));
        assertThat(p.videoEnRevision()).isFalse();
        assertThat(p.videoArchivoUrl()).isEqualTo("https://cdn.test/" + propia);
        assertThat(p.posterUrl()).endsWith(".jpg");
    }

    @Test
    @DisplayName("A1: un video que existe en el bucket pero no está registrado para el negocio no se puede adjuntar")
    void videoSinRegistro() {
        String propia = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        when(subidas.veredicto(A, propia)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, propia, List.of())))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("No encontramos el video");
    }

    @Test
    @DisplayName("B2: un video RECHAZADO no se puede volver a adjuntar")
    void videoRechazadoNoSeAdjunta() {
        String propia = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        when(subidas.veredicto(A, propia)).thenReturn(Optional.of(ContenidoSubida.RECHAZADA));
        assertThatThrownBy(() -> service.crear(A, req(List.of(), null, propia, List.of())))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no cumple las reglas");
    }

    @Test
    @DisplayName("editar vuelve el contenido a BORRADOR (hay que publicar de nuevo)")
    void editarVuelveABorrador() {
        Contenido c = existente(A, Contenido.PUBLICADO);
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var v = service.actualizar(A, 5L, simple());
        assertThat(v.estado()).isEqualTo(Contenido.BORRADOR);
        assertThat(v.publicadoEn()).isNull();
    }

    // ── IDOR ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IDOR: leer, editar, publicar o borrar el contenido de otro negocio es 'no encontrado'")
    void idor() {
        when(repo.findByIdAndEmpresaId(5L, B)).thenReturn(Optional.empty()); // el contenido 5 es de A
        assertThatThrownBy(() -> service.obtener(B, 5L)).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.actualizar(B, 5L, simple())).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.publicar(B, 5L)).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.eliminar(B, 5L)).isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> service.obtener(null, 5L)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(repo, never()).delete(any());
        verify(repo, never()).save(any());
    }

    // ── publicar ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("publicar con fotos aprobadas → PUBLICADO con fecha")
    void publicarDirecto() {
        Contenido c = existente(A, Contenido.BORRADOR);
        c.setImagenes(List.of("https://cdn.test/contenido/a.jpg"));
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var v = service.publicar(A, 5L);
        assertThat(v.estado()).isEqualTo(Contenido.PUBLICADO);
        assertThat(v.publicadoEn()).isNotNull();
    }

    @Test
    @DisplayName("publicar con una foto en revisión → EN_REVISION (no se publica)")
    void publicarConFotoEnRevision() {
        Contenido c = existente(A, Contenido.BORRADOR);
        c.setImagenes(List.of("https://cdn.test/contenido/a.jpg", ImageModerationService.RUTA_PUBLICA + UUID.randomUUID()));
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var v = service.publicar(A, 5L);
        assertThat(v.estado()).isEqualTo(Contenido.EN_REVISION);
        assertThat(v.publicadoEn()).isNull();
    }

    @Test
    @DisplayName("publicar con el video en revisión → EN_REVISION")
    void publicarConVideoEnRevision() {
        Contenido c = existente(A, Contenido.BORRADOR);
        c.setVideoClave("contenido/videos/7/" + UUID.randomUUID() + ".mp4");
        c.setVideoEnRevision(true);
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        assertThat(service.publicar(A, 5L).estado()).isEqualTo(Contenido.EN_REVISION);
    }

    @Test
    @DisplayName("publicar sin fotos ni video → error")
    void publicarSinMedia() {
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(existente(A, Contenido.BORRADOR)));
        assertThatThrownBy(() -> service.publicar(A, 5L)).isInstanceOf(IllegalArgumentException.class);
    }

    // ── borrar ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("borrar: el archivo de video se elimina solo si ningún otro contenido lo usa")
    void borrarVideo() {
        Contenido c = existente(A, Contenido.BORRADOR);
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        c.setVideoClave(clave);
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        when(repo.countByVideoClave(clave)).thenReturn(0L);
        service.eliminar(A, 5L);
        verify(almacen).eliminar(clave);
    }

    @Test
    @DisplayName("borrar: si otro contenido usa el mismo video, el archivo se conserva")
    void borrarVideoCompartido() {
        Contenido c = existente(A, Contenido.BORRADOR);
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        c.setVideoClave(clave);
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        when(repo.countByVideoClave(clave)).thenReturn(1L);
        service.eliminar(A, 5L);
        verify(almacen, never()).eliminar(any());
    }

    // ── fotos ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("subir foto rechazada: el vendedor ve el mensaje de la regla, con el código TEXTO_SUPERPUESTO")
    void fotoRechazada() throws IOException {
        var archivo = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});
        when(empresas.findById(A)).thenReturn(Optional.of(new Empresa()));
        when(moderacion.subirContenido(any(), anyBoolean()))
            .thenThrow(new ImagenRechazadaException(PoliticaModeracionImagen.MOTIVO_TEXTO_SUPERPUESTO));
        assertThatThrownBy(() -> service.subirImagen(archivo, A))
            .isInstanceOf(ContenidoRechazoException.class)
            .hasMessage("Subí la foto sin textos, precios ni marcas de agua encima")
            .satisfies(e -> assertThat(((ContenidoRechazoException) e).getCodigo()).isEqualTo("TEXTO_SUPERPUESTO"));
    }

    @Test
    @DisplayName("subir foto en duda: se devuelve la URL de 'en revisión' y enRevision=true; el negocio de moda se informa al filtro")
    void fotoEnRevision() throws IOException {
        var archivo = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});
        Empresa moda = new Empresa();
        moda.setCategoriaNegocio("Ropa");
        when(empresas.findById(A)).thenReturn(Optional.of(moda));
        String url = ImageModerationService.RUTA_PUBLICA + UUID.randomUUID();
        when(moderacion.subirContenido(any(), eq(true))).thenReturn(url);
        var r = service.subirImagen(archivo, A);
        assertThat(r.enRevision()).isTrue();
        assertThat(r.url()).isEqualTo(url);
    }

    // ── admin ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("aprobar: aprueba las fotos en duda, publica el video del bucket privado y deja PUBLICADO")
    void aprobar() throws IOException {
        Contenido c = existente(A, Contenido.EN_REVISION);
        String uuid = UUID.randomUUID().toString();
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".webm";
        c.setImagenes(List.of(ImageModerationService.RUTA_PUBLICA + uuid));
        c.setVideoClave(clave);
        c.setVideoEnRevision(true);
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        when(subidas.veredicto(A, clave)).thenReturn(Optional.of(ContenidoSubida.EN_REVISION));
        ImagenModerada pendiente = new ImagenModerada();
        pendiente.setEstado(ImagenModerada.PENDIENTE_REVISION);
        setId(pendiente, 33L);
        ImagenModerada aprobada = new ImagenModerada();
        aprobada.setUrlPublica("https://cdn.test/contenido/final.jpg");
        when(moderacion.porUuid(uuid)).thenReturn(Optional.of(pendiente));
        when(moderacion.aprobar(33L, 1L)).thenReturn(aprobada);

        var v = service.aprobar(5L, 1L, c.getActualizadoEn());

        assertThat(v.estado()).isEqualTo(Contenido.PUBLICADO);
        assertThat(v.imagenes()).containsExactly("https://cdn.test/contenido/final.jpg");
        assertThat(v.videoEnRevision()).isFalse();
        verify(almacen).publicar(clave, "video/webm");
        verify(subidas).marcar(clave, ContenidoSubida.APROBADA);
        assertThat(v.posterUrl()).endsWith(".jpg");
    }

    @Test
    @DisplayName("aprobar: si el admin ya rechazó una foto, no se puede aprobar el contenido")
    void aprobarConFotoRechazada() {
        Contenido c = existente(A, Contenido.EN_REVISION);
        String uuid = UUID.randomUUID().toString();
        c.setImagenes(List.of(ImageModerationService.RUTA_PUBLICA + uuid));
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        ImagenModerada rechazada = new ImagenModerada();
        rechazada.setEstado(ImagenModerada.RECHAZADA);
        when(moderacion.porUuid(uuid)).thenReturn(Optional.of(rechazada));
        assertThatThrownBy(() -> service.aprobar(5L, 1L, c.getActualizadoEn())).isInstanceOf(IllegalArgumentException.class);
        verify(moderacion, never()).aprobar(anyLong(), anyLong());
    }

    @Test
    @DisplayName("B1: aprobar con una fecha distinta a la que vio el admin (o sin fecha) da ContenidoCambioException (409) y no se publica nada")
    void aprobarContenidoCambiado() throws IOException {
        Contenido c = existente(A, Contenido.EN_REVISION);
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        c.setVideoClave(clave);
        c.setVideoEnRevision(true);
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        when(subidas.veredicto(A, clave)).thenReturn(Optional.of(ContenidoSubida.EN_REVISION));
        assertThatThrownBy(() -> service.aprobar(5L, 1L, c.getActualizadoEn().minusSeconds(5)))
            .isInstanceOf(ContenidoCambioException.class);
        assertThatThrownBy(() -> service.aprobar(5L, 1L, null)).isInstanceOf(ContenidoCambioException.class);
        verify(almacen, never()).publicar(any(), any());
        assertThat(c.getEstado()).isEqualTo(Contenido.EN_REVISION);
    }

    @Test
    @DisplayName("aprobar: si la tabla de subidas no dice EN_REVISION para el video (por ejemplo RECHAZADA), no se publica")
    void aprobarVideoNoEnRevision() throws IOException {
        Contenido c = existente(A, Contenido.EN_REVISION);
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        c.setVideoClave(clave);
        c.setVideoEnRevision(true);
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        when(subidas.veredicto(A, clave)).thenReturn(Optional.of(ContenidoSubida.RECHAZADA));
        assertThatThrownBy(() -> service.aprobar(5L, 1L, c.getActualizadoEn())).isInstanceOf(IllegalArgumentException.class);
        verify(almacen, never()).publicar(any(), any());
    }

    @Test
    @DisplayName("aprobar y rechazar solo aplican a lo que está EN_REVISION")
    void soloEnRevision() {
        when(repo.findById(5L)).thenReturn(Optional.of(existente(A, Contenido.BORRADOR)));
        assertThatThrownBy(() -> service.aprobar(5L, 1L, java.time.LocalDateTime.now())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.rechazar(5L, "no")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("rechazar: queda RECHAZADO con el motivo (recortado a 300) que ve el vendedor")
    void rechazar() {
        when(repo.findById(5L)).thenReturn(Optional.of(existente(A, Contenido.EN_REVISION)));
        var v = service.rechazar(5L, "  " + "x".repeat(400));
        assertThat(v.estado()).isEqualTo(Contenido.RECHAZADO);
        assertThat(v.motivo()).hasSize(300);
        when(repo.findById(6L)).thenReturn(Optional.of(existente(A, Contenido.EN_REVISION)));
        assertThat(service.rechazar(6L, null).motivo()).isEqualTo("No cumple las reglas del espacio de contenido");
    }

    @Test
    @DisplayName("B2: rechazar un contenido con video deja la clave RECHAZADA en la tabla y borra el archivo del bucket")
    void rechazarMarcaElVideo() {
        Contenido c = existente(A, Contenido.EN_REVISION);
        String clave = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        c.setVideoClave(clave);
        c.setVideoEnRevision(true);
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        service.rechazar(5L, "no cumple");
        verify(subidas).marcar(clave, ContenidoSubida.RECHAZADA);
        verify(almacen).eliminar(clave);
    }

    @Test
    @DisplayName("subir foto: queda registrada en la tabla de subidas con su veredicto")
    void fotoRegistrada() throws IOException {
        var archivo = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});
        String url = "https://cdn.test/contenido/ok.jpg";
        when(moderacion.subirContenido(any(), eq(false))).thenReturn(url);
        service.subirImagen(archivo, A);
        verify(subidas).registrarImagen(A, url, false);
    }

    // ── público ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("público: un contenido que no es PUBLICADO de tienda visible es 'no encontrado'")
    void publicoNoEncontrado() {
        when(repo.findPublicoPorId(5L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.publico(5L)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    private static void setId(ImagenModerada f, Long id) {
        try {
            var campo = ImagenModerada.class.getDeclaredField("id");
            campo.setAccessible(true);
            campo.set(f, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
