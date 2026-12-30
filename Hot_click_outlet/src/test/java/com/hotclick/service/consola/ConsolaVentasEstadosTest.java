package com.hotclick.service.consola;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.crm.CrmAdminService;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.SancionPlataformaRepository;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La consola de plataforma cuenta con el mismo criterio de «pedido pagado» que CrmAdminService:
 * un pedido pagado sigue sumando al pasar a preparación o a listo para retiro, y los pedidos de
 * prueba no cuentan. Se prueban los servicios en ejecución y las consultas reales sobre H2.
 */
@DisplayName("Consola | estados pagados, personalizados y pedidos de prueba")
class ConsolaVentasEstadosTest {

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> lista(Map<String, Object> salida, String clave) {
        return (List<Map<String, Object>>) salida.get(clave);
    }

    private static void encadena(Query... consultas) {
        for (Query consulta : consultas) {
            org.mockito.Mockito.when(consulta.setParameter(org.mockito.ArgumentMatchers.anyString(), any()))
                .thenAnswer(invocacion -> invocacion.getMock());
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("Movimiento: agrega en memoria lo que devuelve la consulta de pagados")
    class Movimiento {

        @Mock private EntityManager em;
        @Mock private Query consultaHoras;
        @Mock private Query consultaProductos;
        @Mock private Query consultaCategorias;
        @InjectMocks private ConsolaMovimientoService servicio;

        @BeforeEach
        void inyectarEm() {
            org.springframework.test.util.ReflectionTestUtils.setField(servicio, "em", em);
            encadena(consultaHoras, consultaProductos, consultaCategorias);
        }

        @Test
        void todasLasConsultasEnlazanLosEstadosPagadosDeCrm() {
            when(em.createNativeQuery(contains("EXTRACT(DOW"))).thenReturn(consultaHoras);
            when(em.createNativeQuery(contains("nombre_producto"))).thenReturn(consultaProductos);
            when(em.createNativeQuery(contains("nombre_categoria"))).thenReturn(consultaCategorias);
            when(consultaHoras.getResultList()).thenReturn(List.of());
            when(consultaProductos.getResultList()).thenReturn(List.of());
            when(consultaCategorias.getResultList()).thenReturn(List.of());

            servicio.movimiento(30);

            verify(consultaHoras).setParameter(eq("desde"), any(LocalDateTime.class));
            verify(consultaProductos).setParameter(eq("desde"), any(LocalDateTime.class));
            verify(consultaCategorias).setParameter(eq("desde"), any(LocalDateTime.class));
            verify(consultaHoras).setParameter("estados", CrmAdminService.ESTADOS_PAGADOS);
            verify(consultaProductos).setParameter("estados", CrmAdminService.ESTADOS_PAGADOS);
            verify(consultaCategorias).setParameter("estados", CrmAdminService.ESTADOS_PAGADOS);
        }

        @Test
        void sumaPedidosEIngresosPorDiaYHoraYDescartaFilasSinUnidades() {
            when(em.createNativeQuery(contains("EXTRACT(DOW"))).thenReturn(consultaHoras);
            when(em.createNativeQuery(contains("nombre_producto"))).thenReturn(consultaProductos);
            when(em.createNativeQuery(contains("nombre_categoria"))).thenReturn(consultaCategorias);
            when(consultaHoras.getResultList()).thenReturn(List.of(
                new Object[]{1, 9, 2L, 15000L},
                new Object[]{1, 9, 1L, 5000L},
                new Object[]{0, 22, 1L, 8000L}));
            when(consultaProductos.getResultList()).thenReturn(List.of(
                new Object[]{"Café", 3, 15000L},
                new Object[]{"Pan", 0, 0L},
                new Object[]{"Queso", 2, 10000L}));
            when(consultaCategorias.getResultList()).thenReturn(List.of());

            Map<String, Object> salida = servicio.movimiento(7);

            assertThat(salida.get("hayDatos")).isEqualTo(Boolean.TRUE);
            List<Map<String, Object>> dias = lista(salida, "dias");
            assertThat(dias).hasSize(7);
            assertThat(dias.get(0)).containsEntry("etiqueta", "Lun").containsEntry("pedidos", 3L).containsEntry("ingresos", 20000L);
            assertThat(dias.get(6)).containsEntry("etiqueta", "Dom").containsEntry("pedidos", 1L).containsEntry("ingresos", 8000L);
            List<Map<String, Object>> horas = lista(salida, "horas");
            assertThat(horas).hasSize(2);
            assertThat(horas.get(0)).containsEntry("etiqueta", "9h").containsEntry("pedidos", 3L);
            assertThat(horas.get(1)).containsEntry("etiqueta", "22h").containsEntry("pedidos", 1L);
            assertThat(lista(salida, "productos")).extracting(p -> p.get("nombre"))
                .containsExactly("Café", "Queso");
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("Ficha: motivos según lo que devuelven las consultas")
    class Ficha {

        @Mock private EmpresaRepository empresaRepo;
        @Mock private SancionPlataformaRepository sancionRepo;
        @Mock private SancionPlataformaService sancionService;
        @Mock private MetodoCobroRepository metodoRepo;
        @Mock private PedidoRepository pedidoRepo;
        @Mock private NotaOperadorService notaService;
        @Mock private ConsolaMembresiaLectura membresiaLectura;
        @Mock private EntityManager em;
        @Mock private Query consultaStock;
        @Mock private Query consultaPagados;
        @Mock private Query consultaVendidos;
        @InjectMocks private ConsolaFichaService servicio;

        @BeforeEach
        void base() {
            org.springframework.test.util.ReflectionTestUtils.setField(servicio, "em", em);
            encadena(consultaStock, consultaPagados, consultaVendidos);
            Empresa empresa = new Empresa();
            empresa.setId(7L);
            when(empresaRepo.findById(7L)).thenReturn(Optional.of(empresa));
            when(sancionRepo.findFirstByEmpresaIdAndActivaTrueOrderByCreadaDesc(7L)).thenReturn(Optional.empty());
            when(sancionService.listar(7L)).thenReturn(List.of());
            when(metodoRepo.findActivosByEmpresaId(7L)).thenReturn(List.of());
            when(notaService.deEmpresa(7L)).thenReturn(List.of());
            when(membresiaLectura.leer(7L)).thenReturn(Map.of());
            when(em.createNativeQuery(contains("hot_click_producto_tb"))).thenReturn(consultaStock);
            when(em.createNativeQuery(contains("estado_pedido = 'PAGADO'"))).thenReturn(consultaPagados);
            when(em.createNativeQuery(contains("SUM(i.cantidad)"))).thenReturn(consultaVendidos);
            when(consultaStock.getSingleResult()).thenReturn(1L);
            when(consultaPagados.getSingleResult()).thenReturn(0L);
            when(consultaVendidos.getResultList()).thenReturn(List.of());
        }

        @Test
        void sinTocarConsultaSoloLaEmpresaYMarcaElMotivo() {
            when(pedidoRepo.findPagadosSinMovimientoPorEmpresa(eq(7L), any(LocalDateTime.class)))
                .thenReturn(List.of(new Pedido()));

            Map<String, Object> ficha = servicio.armar(7L);

            assertThat(((List<String>) ficha.get("motivos"))).contains("Hay un pedido pagado sin movimiento desde hace un día hábil.");
            verify(pedidoRepo).findPagadosSinMovimientoPorEmpresa(eq(7L), any(LocalDateTime.class));
            verify(pedidoRepo, never()).findPagadosSinMovimiento(any(LocalDateTime.class));
        }

        @Test
        void sinPedidoSinMovimientoNoMarcaElMotivo() {
            when(pedidoRepo.findPagadosSinMovimientoPorEmpresa(eq(7L), any(LocalDateTime.class)))
                .thenReturn(List.of());

            Map<String, Object> ficha = servicio.armar(7L);

            assertThat(((List<String>) ficha.get("motivos")))
                .doesNotContain("Hay un pedido pagado sin movimiento desde hace un día hábil.");
        }

        @Test
        void stockCeroConPedidoPagadoMarcaElMotivo() {
            when(consultaStock.getSingleResult()).thenReturn(1L);
            when(consultaPagados.getSingleResult()).thenReturn(2L);

            Map<String, Object> ficha = servicio.armar(7L);

            assertThat(((List<String>) ficha.get("motivos"))).contains("Hay stock en cero y un pedido pagado.");
        }

        @Test
        void stockCeroSinPedidoPagadoNoMarcaElMotivo() {
            when(consultaStock.getSingleResult()).thenReturn(1L);
            when(consultaPagados.getSingleResult()).thenReturn(0L);

            Map<String, Object> ficha = servicio.armar(7L);

            assertThat(((List<String>) ficha.get("motivos"))).doesNotContain("Hay stock en cero y un pedido pagado.");
        }

        @Test
        void vendidosAgregaUnidadesPorProducto() {
            when(consultaVendidos.getResultList()).thenReturn(List.of(
                new Object[]{123L, 5L},
                new Object[]{456L, 2L}));

            Map<String, Object> ficha = servicio.armar(7L);

            assertThat(ficha.get("vendidos")).isEqualTo(Map.of(123L, 5L, 456L, 2L));
        }
    }

    @Nested
    @DataJpaTest
    @ActiveProfiles("test")
    @AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
    @TestPropertySource(properties = "spring.datasource.url=" + ConsultasReales.URL)
    @DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
    @Import(ConsolaMovimientoService.class)
    @DisplayName("Consultas reales sobre H2: pedidos sin movimiento y ventana de pagados")
    class ConsultasReales {

        static final String URL = "jdbc:h2:mem:consola_ventas_estados;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=VALUE";

        @Autowired private PedidoRepository pedidos;
        @Autowired private EmpresaRepository empresas;
        @Autowired private BodegaRepository bodegas;
        @Autowired private UsuarioRepository usuarios;
        @Autowired private RolRepository roles;
        @Autowired private ConsolaMovimientoService movimiento;

        private Empresa crearEmpresa(String nombre) {
            Empresa e = new Empresa();
            e.setNombreEmpresa(nombre);
            e.setSlug(nombre + System.nanoTime());
            e.setCorreoEmpresa(nombre + System.nanoTime() + "@example.com");
            e.setEstadoEmpresa("ACTIVO");
            e.setFechaRegistro(LocalDateTime.now());
            return empresas.saveAndFlush(e);
        }

        private Bodega crearBodega(Empresa empresa) {
            Bodega b = new Bodega();
            b.setNombreBodega("Bodega " + empresa.getId());
            b.setDireccionExacta("Calle 1");
            b.setTelefono("00000010");
            b.setProvincia("San José");
            b.setAdminCliente(crearUsuario("bodega" + System.nanoTime()));
            b.setEmpresa(empresa);
            b.setEstado(Constants.ESTADO_ACTIVO);
            return bodegas.saveAndFlush(b);
        }

        private Usuario crearUsuario(String prefijo) {
            Rol rol = roles.findByNombreRol(Constants.ROL_ADMIN).orElseGet(() -> {
                Rol r = new Rol();
                r.setNombreRol(Constants.ROL_ADMIN);
                r.setNivelAcceso(10);
                r.setEstado(Constants.ESTADO_ACTIVO);
                return roles.saveAndFlush(r);
            });
            String correo = prefijo + System.nanoTime() + "@test.cr";
            Usuario u = new Usuario();
            u.setCorreo(correo);
            u.setNombre("Comprador");
            u.setApellidoPaterno("Test");
            u.setIdentificacion(correo.replaceAll("[^a-zA-Z0-9]", "").substring(0, 20));
            u.setTelefono("00000000");
            u.setContrasenaHash("hash-de-prueba");
            u.setEstado(Constants.ESTADO_ACTIVO);
            u.setIntentosFallidos(0);
            u.setRoles(new java.util.ArrayList<>(List.of(rol)));
            return usuarios.saveAndFlush(u);
        }

        private Pedido crearPedido(Empresa empresa, Bodega bodega, String estado, LocalDateTime fechaPedido,
                                   boolean esPrueba, LocalDateTime fechaEnvio) {
            Pedido p = new Pedido();
            p.setEmpresa(empresa);
            p.setBodega(bodega);
            p.setUsuarioFinal(crearUsuario("comprador"));
            p.setNumeroPedido("C" + System.nanoTime());
            p.setEstadoPedido(estado);
            p.setFechaPedido(fechaPedido);
            p.setSubtotal(1000);
            p.setTotalPedido(1000);
            p.setCostoTotalProductos(0);
            p.setUtilidadBruta(0);
            p.setMetodoPago("ONVO");
            p.setMetodoEnvio("RETIRO");
            p.setEsPrueba(esPrueba);
            p.setFechaEnvio(fechaEnvio);
            return pedidos.saveAndFlush(p);
        }

        @Test
        void sinMovimientoExcluyePruebasYSeFiltraPorEmpresa() {
            Empresa a = crearEmpresa("ficha-a");
            Empresa b = crearEmpresa("ficha-b");
            Bodega bodegaA = crearBodega(a);
            Bodega bodegaB = crearBodega(b);
            LocalDateTime hace3 = LocalDateTime.now().minusDays(3);
            LocalDateTime limite = LocalDateTime.now().minusDays(2);
            Pedido visibleA = crearPedido(a, bodegaA, "PAGADO", hace3, false, null);
            crearPedido(a, bodegaA, "PAGADO", hace3, true, null);
            Pedido visibleB = crearPedido(b, bodegaB, "PAGADO", hace3, false, null);
            crearPedido(a, bodegaA, "PAGADO", hace3, false, LocalDateTime.now().minusHours(1));
            crearPedido(a, bodegaA, "PAGADO", LocalDateTime.now().minusHours(1), false, null);
            crearPedido(a, bodegaA, "EN_PREPARACION", hace3, false, null);

            assertThat(pedidos.findPagadosSinMovimientoPorEmpresa(a.getId(), limite))
                .extracting(Pedido::getId).containsExactly(visibleA.getId());
            assertThat(pedidos.findPagadosSinMovimiento(limite))
                .extracting(Pedido::getId).containsExactlyInAnyOrder(visibleA.getId(), visibleB.getId());
        }

        @Test
        void movimientoCuentaPagadosYPreparacionPeroNoPruebasNiPendientes() {
            Empresa a = crearEmpresa("mov-a");
            Bodega bodega = crearBodega(a);
            LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
            crearPedido(a, bodega, "PAGADO", ahora.minusHours(3), false, null);
            crearPedido(a, bodega, "EN_PREPARACION", ahora.minusHours(5), false, null);
            crearPedido(a, bodega, "LISTO_RETIRO", ahora.minusHours(7), false, null);
            crearPedido(a, bodega, "PENDIENTE", ahora.minusHours(3), false, null);
            crearPedido(a, bodega, "CANCELADO", ahora.minusHours(3), false, null);
            crearPedido(a, bodega, "PAGADO", ahora.minusHours(3), true, null);

            Map<String, Object> salida = movimiento.movimiento(7);

            assertThat(salida.get("hayDatos")).isEqualTo(Boolean.TRUE);
            int contados = 0;
            for (Map<String, Object> fila : lista(salida, "dias")) {
                contados += ((Number) fila.get("pedidos")).intValue();
            }
            assertThat(contados).isEqualTo(3);
            int contadosPorHora = 0;
            for (Map<String, Object> fila : lista(salida, "horas")) {
                contadosPorHora += ((Number) fila.get("pedidos")).intValue();
            }
            assertThat(contadosPorHora).isEqualTo(3);
            assertThat(lista(salida, "productos")).isEmpty();
            assertThat(lista(salida, "categorias")).isEmpty();
        }
    }
}

