package com.hotclick.service.contenido;

import com.hotclick.dto.contenido.ContenidoPublicoVista;
import com.hotclick.dto.contenido.ContenidoRequest;
import com.hotclick.model.Contenido;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.contacto.ContactoPublicoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContenidoPublicarTest {

    private static final Long A = 7L;
    private static final Long B = 8L;

    private ContenidoRepository repo;
    private EmpresaRepository empresas;
    private ProductoRepository productos;
    private ContactoPublicoService contacto;
    private Empresa empresaA;
    private ContenidoService service;

    @BeforeEach
    void preparar() {
        repo = mock(ContenidoRepository.class);
        empresas = mock(EmpresaRepository.class);
        productos = mock(ProductoRepository.class);
        contacto = mock(ContactoPublicoService.class);
        empresaA = new Empresa();
        empresaA.setId(A);
        when(repo.save(any(Contenido.class))).thenAnswer(i -> i.getArgument(0));
        when(empresas.findAllById(anyCollection())).thenReturn(List.of(empresaA));
        when(contacto.permiteContacto(A)).thenReturn(true);
        service = new ContenidoService(repo, empresas, productos, mock(ImageModerationService.class),
            new TextModerationService(), contacto, mock(AlmacenVideoContenido.class),
            new ContenidoPersistencia(repo), mock(ContenidoSubidaService.class));
    }

    private static ContenidoRequest req(String imagen) {
        return new ContenidoRequest("detras", "Título", null, List.of("Paso"), imagen == null ? List.of() : List.of(imagen),
            null, null, List.of());
    }

    private static Contenido vendedor(long id, String estado) {
        Contenido c = new Contenido();
        c.setId(id);
        c.setEmpresaId(A);
        c.setTipo("DETRAS");
        c.setTitulo("Título");
        c.setEstado(estado);
        c.setImagenes(List.of("https://cdn.test/contenido/" + id + ".jpg"));
        return c;
    }

    private static Contenido publicado(long id, List<Long> productoIds) {
        Contenido c = vendedor(id, Contenido.PUBLICADO);
        c.setProductoIds(productoIds);
        return c;
    }

    /** Producto "a la venta" por defecto: activo, visible y sin vender. */
    private static Producto producto(long id, Empresa de) {
        Producto p = new Producto();
        p.setId(id);
        p.setNombreProducto("Producto " + id);
        p.setPrecioVenta(1000);
        p.setImagenPrincipalUrl("https://cdn.test/p" + id + ".jpg");
        p.setEmpresa(de);
        return p;
    }

    private List<ContenidoPublicoVista.Producto> productosDePagina(Contenido c) {
        when(repo.findPublicos(any(), any(), any())).thenReturn(new PageImpl<>(List.of(c)));
        var page = service.publicos(null, null, 0, 30);
        assertThat(page.getContent()).hasSize(1);
        return page.getContent().get(0).productos();
    }

    // ── publicar ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("publicar dos veces: la segunda no guarda y conserva la fecha (no vuelve al primer lugar)")
    void publicarDosVeces() {
        Contenido c = vendedor(5L, Contenido.BORRADOR);
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var primera = service.publicar(A, 5L);
        var segunda = service.publicar(A, 5L);
        assertThat(primera.estado()).isEqualTo(Contenido.PUBLICADO);
        assertThat(primera.publicadoEn()).isNotNull();
        assertThat(segunda.publicadoEn()).isEqualTo(primera.publicadoEn());
        assertThat(segunda.estado()).isEqualTo(Contenido.PUBLICADO);
        verify(repo, times(1)).save(any());
    }

    @Test
    @DisplayName("en revisión dos veces: la segunda no guarda (el admin no vería «el contenido cambió»)")
    void enRevisionDosVeces() {
        Contenido c = vendedor(5L, Contenido.EN_REVISION);
        c.setImagenes(List.of(ImageModerationService.RUTA_PUBLICA + UUID.randomUUID()));
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var antes = c.getActualizadoEn();
        service.publicar(A, 5L);
        var v = service.publicar(A, 5L);
        assertThat(v.estado()).isEqualTo(Contenido.EN_REVISION);
        assertThat(v.publicadoEn()).isNull();
        assertThat(v.actualizadoEn()).isEqualTo(antes);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("editar y publicar de nuevo: editar lo vuelve borrador y publicar sí le da fecha nueva")
    void editarYVolverAPublicar() {
        Contenido c = vendedor(5L, Contenido.PUBLICADO);
        c.setPublicadoEn(LocalDateTime.now().minusDays(2));
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        var vieja = c.getPublicadoEn();
        var borrador = service.actualizar(A, 5L, req(c.getImagenes().get(0)));
        assertThat(borrador.estado()).isEqualTo(Contenido.BORRADOR);
        assertThat(borrador.publicadoEn()).isNull();
        var v = service.publicar(A, 5L);
        assertThat(v.estado()).isEqualTo(Contenido.PUBLICADO);
        assertThat(v.publicadoEn()).isNotNull().isNotEqualTo(vieja);
        verify(repo, times(2)).save(any());
    }

    @Test
    @DisplayName("lo rechazado vuelve a revisión aunque se edite, y repetir «Publicar» no lo publica")
    void rechazadoVuelveARevision() {
        Contenido c = vendedor(5L, Contenido.RECHAZADO);
        c.setMotivo("No cumple");
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        service.actualizar(A, 5L, req(c.getImagenes().get(0)));
        assertThat(service.publicar(A, 5L).estado()).isEqualTo(Contenido.EN_REVISION);
        assertThat(service.publicar(A, 5L).estado()).isEqualTo(Contenido.EN_REVISION);
    }

    @Test
    @DisplayName("el admin puede retirar algo ya publicado, y después necesita revisión")
    void retirarPublicado() {
        Contenido c = vendedor(5L, Contenido.PUBLICADO);
        when(repo.findById(5L)).thenReturn(Optional.of(c));
        when(repo.findByIdAndEmpresaId(5L, A)).thenReturn(Optional.of(c));
        assertThat(service.rechazar(5L, "No cumple").estado()).isEqualTo(Contenido.RECHAZADO);
        assertThat(service.publicar(A, 5L).estado()).isEqualTo(Contenido.EN_REVISION);
    }

    // ── productos públicos ────────────────────────────────────────────────────

    @Test
    @DisplayName("productos públicos: inactivo, vendido, oculto, de otro negocio o sin negocio no se muestran; agotado sí")
    void productosNoVendiblesNoSeMuestran() {
        Empresa otra = new Empresa();
        otra.setId(B);
        Producto activo = producto(1L, empresaA);
        Producto inactivo = producto(2L, empresaA);
        inactivo.setEstado(2);
        Producto vendido = producto(3L, empresaA);
        vendido.setVendido(true);
        Producto oculto = producto(4L, empresaA);
        oculto.setVisibleCatalogo(false);
        Producto agotado = producto(5L, empresaA);
        agotado.setFechaAgotado(LocalDateTime.now());
        Producto deOtro = producto(6L, otra);
        Producto sinNegocio = producto(7L, null);
        when(productos.findAllById(anyCollection()))
            .thenReturn(List.of(activo, inactivo, vendido, oculto, agotado, deOtro, sinNegocio));
        var productos = productosDePagina(publicado(10L, List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L)));
        assertThat(productos).extracting(ContenidoPublicoVista.Producto::id).containsExactly(1L, 5L);
    }

    @Test
    @DisplayName("productos públicos: conservan el orden elegido por el vendedor")
    void ordenDeLosProductos() {
        when(productos.findAllById(anyCollection()))
            .thenReturn(List.of(producto(7L, empresaA), producto(8L, empresaA), producto(9L, empresaA)));
        var productos = productosDePagina(publicado(10L, List.of(9L, 7L, 8L)));
        assertThat(productos).extracting(ContenidoPublicoVista.Producto::id).containsExactly(9L, 7L, 8L);
    }

    @Test
    @DisplayName("página de 30 con 3 productos c/u: una sola consulta de productos y cada publicación en su orden")
    void paginaDe30UnaConsulta() {
        List<Contenido> contenidos = new ArrayList<>();
        List<Producto> todos = new ArrayList<>();
        for (long i = 0; i < 30; i++) {
            List<Long> ids = List.of(i * 3 + 1, i * 3 + 2, i * 3 + 3);
            ids.forEach(pid -> todos.add(producto(pid, empresaA)));
            contenidos.add(publicado(100 + i, ids));
        }
        when(repo.findPublicos(any(), any(), any())).thenReturn(new PageImpl<>(contenidos));
        when(productos.findAllById(anyCollection())).thenReturn(todos);
        var page = service.publicos(null, null, 0, 30);
        assertThat(page.getContent()).hasSize(30);
        assertThat(page.getContent().get(29).productos())
            .extracting(ContenidoPublicoVista.Producto::id).containsExactly(88L, 89L, 90L);
        verify(productos, times(1)).findAllById(anyCollection());
    }

    @Test
    @DisplayName("sin productos relacionados en la página: no se consulta el repositorio de productos")
    void sinProductosSinConsulta() {
        when(repo.findPublicos(any(), any(), any())).thenReturn(new PageImpl<>(List.of(publicado(10L, List.of()))));
        var page = service.publicos(null, null, 0, 30);
        assertThat(page.getContent().get(0).productos()).isEmpty();
        verify(productos, never()).findAllById(anyCollection());
    }
}
