package com.hotclick.service;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.Testimonio;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.contacto.ContactoPublicoService;
import com.hotclick.service.contacto.ContactoTextoPublico;
import com.hotclick.service.testimonio.TestimonioDtoMapper;
import com.hotclick.service.testimonio.TestimonioResenaSupport;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * H2 exclusiva: listarPorUsuario corre FUERA de una transacción externa (NOT_SUPPORTED) y debe leer el producto
 * dentro de la suya (Figma 30:1327); las listas traen usuario y producto con la fila; aprobar/rechazar dos veces
 * en el mismo estado no repite el aviso a la persona (solo el cambio de estado avisa).
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=" + TestimonioServiceListasTest.URL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({TestimonioService.class, TestimonioDtoMapper.class, ContactoTextoPublico.class,
        ContactoPublicoService.class, TestimonioResenaSupport.class, InputSanitizer.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("TestimonioService: listas con usuario/producto cargados y moderación sin avisos repetidos (H2)")
class TestimonioServiceListasTest {

    static final String URL = "jdbc:h2:mem:testimonio_listas;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

    @Autowired TestimonioService service;
    @Autowired TestimonioRepository testimonios;
    @Autowired UsuarioRepository usuarios;
    @Autowired ProductoRepository productos;
    @Autowired EmpresaRepository empresas;
    @Autowired BodegaRepository bodegas;
    @Autowired CategoriaRepository categorias;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ModeracionAvisoService moderacionAvisoService;

    private Usuario autor;
    private Producto producto;

    @BeforeEach
    void sembrar() {
        testimonios.deleteAll();
        productos.deleteAll();
        bodegas.deleteAll();
        categorias.deleteAll();
        empresas.deleteAll();
        usuarios.deleteAll();

        autor = new Usuario();
        autor.setIdentificacion("1-9999-" + (System.nanoTime() % 100_000_000));
        autor.setNombre("Ana");
        autor.setApellidoPaterno("Mora");
        autor.setCorreo("ana@test.cr");
        autor.setTelefono("88888888");
        autor.setContrasenaHash("hash");
        autor = usuarios.saveAndFlush(autor);

        Empresa empresa = new Empresa();
        empresa.setNombreEmpresa("Outlet Test");
        empresa.setSlug("outlet-" + System.nanoTime());
        empresa.setCorreoEmpresa("outlet" + System.nanoTime() + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setPlanSaas("PYME");
        empresa.setFechaRegistro(LocalDateTime.now());
        empresa = empresas.saveAndFlush(empresa);

        Bodega bodega = new Bodega();
        bodega.setNombreBodega("Bodega test");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000000");
        bodega.setAdminCliente(autor);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegas.saveAndFlush(bodega);

        Categoria categoria = new Categoria();
        categoria.setNombreCategoria("Cat-" + System.nanoTime());
        categoria.setAdminCliente(autor);
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria = categorias.saveAndFlush(categoria);

        producto = new Producto();
        producto.setNombreProducto("Silla de madera");
        producto.setDescripcionCorta("x");
        producto.setSku("SKU-" + System.nanoTime());
        producto.setPrecioVenta(5000);
        producto.setPrecioCompra(2000);
        producto.setStockActual(3);
        producto.setStockMinimo(1);
        producto.setEstado(Constants.ESTADO_ACTIVO);
        producto.setImagenPrincipalUrl("https://cdn.hotclick.lat/silla.jpg");
        producto.setCategoria(categoria);
        producto.setEmpresa(empresa);
        producto.setBodega(bodega);
        producto.setAdminCliente(autor);
        producto = productos.saveAndFlush(producto);
    }

    private Testimonio general(String estado, String comentario) {
        Testimonio t = new Testimonio();
        t.setUsuario(autor);
        t.setTipo("TESTIMONIO");
        t.setComentario(comentario);
        t.setEstado(estado);
        t.setFechaAprobacion("APROBADO".equals(estado) ? LocalDateTime.now(Constants.ZONA_CR) : null);
        return t;
    }

    private Testimonio resena(String estado, String comentario, Producto p, Integer calificacion) {
        Testimonio t = new Testimonio();
        t.setUsuario(autor);
        t.setProducto(p);
        t.setTipo("RESENA");
        t.setComentario(comentario);
        t.setEstado(estado);
        t.setCalificacion(calificacion);
        t.setFechaAprobacion("APROBADO".equals(estado) ? LocalDateTime.now(Constants.ZONA_CR) : null);
        return t;
    }

    @Test
    @DisplayName("Aprobar dos veces: el estado ya es APROBADO, no guarda, no toca la fecha y manda un solo aviso")
    void dobleAprobacionMandaUnSoloAviso() {
        Long id = testimonios.saveAndFlush(general("PENDIENTE", "Primer comentario")).getId();

        Map<String, Object> primera = service.aprobar(id);
        assertThat(primera).containsEntry("estado", "APROBADO");
        assertThat(primera.get("fechaAprobacion")).isNotNull();
        verify(moderacionAvisoService, times(1))
            .avisarResena(eq(autor.getCorreo()), eq("Ana"), eq(true), isNull());

        // Congelamos la fecha en BD: si la segunda llamada guardara, la fecha cambiaría.
        jdbc.update("UPDATE hot_click_testimonio_tb SET fecha_aprobacion = ? WHERE id_testimonio = ?",
            Timestamp.valueOf("2026-01-15 10:00:00"), id);

        Map<String, Object> segunda = service.aprobar(id);
        assertThat(segunda).containsEntry("estado", "APROBADO")
            .containsEntry("fechaAprobacion", LocalDateTime.of(2026, 1, 15, 10, 0));
        verify(moderacionAvisoService, times(1)).avisarResena(anyString(), any(), eq(true), any());
    }

    @Test
    @DisplayName("Rechazar dos veces: el estado ya es RECHAZADO, no guarda y manda un solo aviso")
    void dobleRechazoMandaUnSoloAviso() {
        Long id = testimonios.saveAndFlush(general("PENDIENTE", "Segundo comentario")).getId();

        Map<String, Object> primera = service.rechazar(id);
        assertThat(primera).containsEntry("estado", "RECHAZADO")
            .containsEntry("fechaAprobacion", null);
        verify(moderacionAvisoService, times(1))
            .avisarResena(eq(autor.getCorreo()), eq("Ana"), eq(false), isNull());

        Map<String, Object> segunda = service.rechazar(id);
        assertThat(segunda).containsEntry("estado", "RECHAZADO")
            .containsEntry("fechaAprobacion", null);
        verify(moderacionAvisoService, times(1)).avisarResena(anyString(), any(), eq(false), any());
    }

    @Test
    @DisplayName("Cambiar de estado sí avisa cada vez: aprobar, rechazar y volver a aprobar son tres avisos")
    void cambioDeEstadoAvisaCadaVez() {
        Long id = testimonios.saveAndFlush(general("PENDIENTE", "Tercer comentario")).getId();

        service.aprobar(id);
        service.rechazar(id);
        Map<String, Object> vuelta = service.aprobar(id);

        assertThat(vuelta).containsEntry("estado", "APROBADO");
        assertThat(vuelta.get("fechaAprobacion")).isNotNull();
        verify(moderacionAvisoService, times(2)).avisarResena(anyString(), any(), eq(true), any());
        verify(moderacionAvisoService, times(1)).avisarResena(anyString(), any(), eq(false), any());
        verify(moderacionAvisoService, times(3)).avisarResena(anyString(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("Mis opiniones fuera de una transacción externa: la reseña trae nombre y foto del producto; el testimonio general queda sin producto")
    void listarPorUsuarioFueraDeTransaccion() {
        Testimonio resena = resena("APROBADO", "Muy buena calidad", producto, 5);
        ReflectionSet.fechaCreacion(resena, LocalDateTime.of(2026, 1, 2, 9, 0));
        Testimonio general = general("PENDIENTE", "Excelente servicio");
        ReflectionSet.fechaCreacion(general, LocalDateTime.of(2026, 1, 1, 9, 0));
        testimonios.saveAllAndFlush(List.of(resena, general));

        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        List<Map<String, Object>> lista = service.listarPorUsuario(autor.getCorreo());

        assertThat(lista).hasSize(2);
        assertThat(lista.get(0)).containsEntry("tipo", "RESENA")
            .containsEntry("productoId", producto.getId())
            .containsEntry("productoNombre", "Silla de madera")
            .containsEntry("productoImagenUrl", "https://cdn.hotclick.lat/silla.jpg")
            .containsEntry("comentario", "Muy buena calidad")
            .containsEntry("calificacion", 5)
            .containsEntry("estado", "APROBADO");
        assertThat(lista.get(1)).containsEntry("tipo", "TESTIMONIO")
            .containsEntry("productoId", null)
            .containsEntry("productoNombre", null)
            .containsEntry("productoImagenUrl", null);
    }

    @Test
    @DisplayName("Listas con y sin producto: la reseña trae producto y usuario; el testimonio sin producto sigue saliendo")
    void listasConYSinProducto() {
        Testimonio resenaAprobada = resena("APROBADO", "Llegó rápido", producto, 4);
        Testimonio resenaPendiente = resena("PENDIENTE", "Sin aprobar", producto, 2);
        Testimonio general = general("APROBADO", "Excelente servicio");
        Testimonio sinAutor = new Testimonio();
        sinAutor.setTipo("TESTIMONIO");
        sinAutor.setComentario("Buen producto");
        sinAutor.setEstado("APROBADO");
        testimonios.saveAllAndFlush(List.of(resenaAprobada, resenaPendiente, general, sinAutor));

        List<Map<String, Object>> resenas = service.listarResenasProducto(producto.getId());
        assertThat(resenas).hasSize(1);
        assertThat(resenas.get(0)).containsEntry("comentario", "Llegó rápido")
            .containsEntry("productoNombre", "Silla de madera")
            .containsEntry("nombreUsuario", "Ana Mora")
            .containsEntry("calificacion", 4);

        List<Map<String, Object>> publicas = service.listarAprobadosPublico();
        assertThat(publicas).extracting(m -> m.get("comentario"))
            .containsExactlyInAnyOrder("Excelente servicio", "Buen producto");
        assertThat(publicas).extracting(m -> m.get("nombreUsuario"))
            .containsExactlyInAnyOrder("Ana Mora", "Cliente");

        List<Map<String, Object>> admin = service.listarTodosAdmin();
        assertThat(admin).hasSize(4);
        assertThat(admin).extracting(m -> m.get("correoUsuario"))
            .containsExactlyInAnyOrder(autor.getCorreo(), autor.getCorreo(), autor.getCorreo(), null);
    }

    /** La fecha de creación es updatable=false: se fija en la entidad antes del insert. */
    private static final class ReflectionSet {
        static void fechaCreacion(Testimonio t, LocalDateTime fecha) {
            org.springframework.test.util.ReflectionTestUtils.setField(t, "fechaCreacion", fecha);
        }
    }
}
