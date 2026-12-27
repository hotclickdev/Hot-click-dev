package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** CONC-12: el tope del plan se respeta aunque las altas lleguen a la vez. */
@DisplayName("[CONC-12] Altas simultáneas y tope del plan")
class LimitePlanConcurrenteTest extends BaseIntegrationTest {

    private static final int HILOS = 4;
    private static final int TOPE = 2;

    @MockitoSpyBean private ProductoRepository productoRepository;
    @MockitoSpyBean private BodegaRepository bodegaRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private Plan plan;
    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;
    private String token;

    @BeforeEach
    void datos() {
        Plan p = new Plan();
        p.setNombre("TOPECONC_" + System.nanoTime());
        p.setMaxProductos(TOPE);
        p.setMaxBodegas(TOPE);
        plan = planRepository.saveAndFlush(p);

        Empresa e = new Empresa();
        e.setNombreEmpresa("tope-paralelo");
        e.setSlug("tope-paralelo");
        e.setCorreoEmpresa("tope-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        empresa = empresaRepository.saveAndFlush(e);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Tope");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Tope");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);

        Usuario u = crearUsuario("tope-paralelo-dueno@test.cr", "Persona",
            obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        u.setEmpresa(empresa);
        u = usuarioRepository.saveAndFlush(u);
        token = "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR,
            empresa.getId(), empresa.getSlug());
    }

    @AfterEach
    void limpiar() {
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
        planRepository.deleteById(plan.getId());
    }

    private int crearProducto(int n) throws Exception {
        String cuerpo = String.format(
            "{\"nombreProducto\":\"Producto Tope %d\",\"sku\":\"TOPE-%d\",\"precioVenta\":12000,\"precioCompra\":8000,"
                + "\"stockActual\":3,\"stockMinimo\":1,\"categoriaId\":%d,\"bodegaId\":%d}",
            n, n, categoria.getId(), bodega.getId());
        return enviar("/api/productos", cuerpo);
    }

    private int crearBodega(int n) throws Exception {
        return enviar("/api/bodegas",
            "{\"nombreBodega\":\"Extra " + n + "\",\"direccionExacta\":\"Calle 2\",\"telefono\":\"00000002\"}");
    }

    private int enviar(String ruta, String cuerpo) throws Exception {
        return mockMvc.perform(post(ruta).header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn().getResponse().getStatus();
    }

    /**
     * Todos cuentan lo que hay antes de que alguno guarde, dos veces: en la verificación previa y en el conteo
     * que acompaña al alta. Si ese segundo conteo no queda serializado, los cuatro ven el mismo lugar libre.
     */
    private org.mockito.stubbing.Answer<Object> juntarDespuesDeContar() {
        HilosEnParalelo.Cita previa = new HilosEnParalelo.Cita(HILOS);
        HilosEnParalelo.Cita alta = new HilosEnParalelo.Cita(HILOS);
        AtomicInteger conteos = new AtomicInteger();
        return inv -> {
            Object r = HilosEnParalelo.real(inv);
            (conteos.incrementAndGet() <= HILOS ? previa : alta).esperar();
            return r;
        };
    }

    private long productos() {
        return productoRepository.countProductosActivosByEmpresaId(empresa.getId());
    }

    private long bodegas() {
        return bodegaRepository.countByEmpresaIdAndEstado(empresa.getId(), Constants.ESTADO_ACTIVO);
    }

    @Test
    @DisplayName("protege: en serie, el producto que pasa del tope se rechaza")
    void productosEnSerie_respetanElTope() throws Exception {
        assertThat(crearProducto(1)).isEqualTo(200);
        assertThat(crearProducto(2)).isEqualTo(200);
        assertThat(crearProducto(3)).isEqualTo(403);
        assertThat(productos()).isEqualTo(TOPE);
    }

    @Test
    @DisplayName("protege: en serie, la bodega que pasa del tope se rechaza")
    void bodegasEnSerie_respetanElTope() throws Exception {
        assertThat(crearBodega(1)).isEqualTo(200);
        assertThat(crearBodega(2)).isEqualTo(403);
        assertThat(bodegas()).isEqualTo(TOPE);
    }

    @Test
    @DisplayName("queda un lugar para productos y llegan varias altas a la vez: entra una sola")
    void productosALaVez_respetanElTope() throws Exception {
        assertThat(crearProducto(0)).isEqualTo(200);
        doAnswer(juntarDespuesDeContar()).when(productoRepository).countProductosActivosByEmpresaId(anyLong());
        List<Callable<?>> altas = new ArrayList<>();
        for (int i = 1; i <= HILOS; i++) {
            int n = i;
            altas.add(() -> crearProducto(n));
        }

        List<Object> estados = HilosEnParalelo.correr(altas);

        assertThat(estados).as("respuestas").containsOnlyOnce(200);
        assertThat(productos()).as("respuestas %s", estados).isEqualTo(TOPE);
    }

    @Test
    @DisplayName("queda un lugar y llegan varios lotes de bodegas a la vez: entra uno solo")
    void lotesDeBodegasALaVez_respetanElTope() throws Exception {
        doAnswer(juntarDespuesDeContar()).when(bodegaRepository).countByEmpresaIdAndEstado(anyLong(), anyInt());
        List<Callable<?>> altas = new ArrayList<>();
        for (int i = 1; i <= HILOS; i++) {
            int n = i;
            altas.add(() -> enviar("/api/bodegas/bulk",
                "[{\"nombreBodega\":\"Lote " + n + "\",\"direccionExacta\":\"Calle 3\",\"telefono\":\"00000003\"}]"));
        }

        List<Object> estados = HilosEnParalelo.correr(altas);

        assertThat(estados).as("respuestas").containsOnlyOnce(200);
        assertThat(bodegas()).as("respuestas %s", estados).isEqualTo(TOPE);
    }

    @Test
    @DisplayName("queda un lugar para bodegas y llegan varias altas a la vez: entra una sola")
    void bodegasALaVez_respetanElTope() throws Exception {
        doAnswer(juntarDespuesDeContar()).when(bodegaRepository).countByEmpresaIdAndEstado(anyLong(), anyInt());
        List<Callable<?>> altas = new ArrayList<>();
        for (int i = 1; i <= HILOS; i++) {
            int n = i;
            altas.add(() -> crearBodega(n));
        }

        List<Object> estados = HilosEnParalelo.correr(altas);

        assertThat(estados).as("respuestas").containsOnlyOnce(200);
        assertThat(bodegas()).as("respuestas %s", estados).isEqualTo(TOPE);
    }
}
