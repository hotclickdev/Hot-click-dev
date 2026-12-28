package com.hotclick.service.consola;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoItemRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsolaBusquedaServiceTest {

    @Mock
    private PedidoRepository pedidoRepo;
    @Mock
    private EmpresaRepository empresaRepo;
    @Mock
    private UsuarioRepository usuarioRepo;
    @Mock
    private PedidoItemRepository itemRepo;
    @Mock
    private NotaOperadorService notaService;
    @Mock
    private ConsolaCrmContactos contactos;

    @InjectMocks
    private ConsolaBusquedaService service;

    @Test
    void relojCuentaLosAtrasadosRealesYTraeLosVeinteMasViejos() {
        List<Pedido> enDesorden = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            enDesorden.add(pedido(100 + i, "PED-" + i,
                LocalDateTime.of(2026, 12, 1, 8, 0).plusHours(i), false));
        }
        enDesorden.add(pedido(999, "PED-PRUEBA",
            LocalDateTime.of(2026, 11, 1, 8, 0), true));
        Collections.shuffle(enDesorden, new Random(7));
        when(pedidoRepo.findPagadosSinMovimiento(any(LocalDateTime.class))).thenReturn(enDesorden);

        Map<String, Object> mapa = service.reloj();

        assertThat(mapa.get("pedidosSinTocar")).isEqualTo(25);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> filas = (List<Map<String, Object>>) mapa.get("filas");
        assertThat(filas).hasSize(20);
        assertThat(filas.get(0).get("numero")).isEqualTo("PED-0");
        assertThat(filas.get(19).get("numero")).isEqualTo("PED-19");
        assertThat(filas).allSatisfy(fila -> assertThat(fila.get("numero")).isNotEqualTo("PED-PRUEBA"));
    }

    @Test
    void pedidosConLaMismaFechaSeOrdenanPorId() {
        List<Pedido> enDesorden = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            enDesorden.add(pedido(500 + i, "PED-A" + i,
                LocalDateTime.of(2026, 12, 10, 9, 0), false));
        }
        Collections.shuffle(enDesorden, new Random(3));
        when(pedidoRepo.findPagadosSinMovimiento(any(LocalDateTime.class))).thenReturn(enDesorden);

        Map<String, Object> mapa = service.reloj();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> filas = (List<Map<String, Object>>) mapa.get("filas");
        assertThat(filas).extracting(f -> f.get("id"))
            .containsExactly(500L, 501L, 502L);
    }

    @Test
    void crmNoCuentaPedidosDePrueba() {
        List<Pedido> atrasados = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            atrasados.add(pedido(100 + i, "PED-" + i,
                LocalDateTime.of(2026, 12, 1, 8, 0).plusHours(i), false));
        }
        atrasados.add(pedido(999, "PED-PRUEBA",
            LocalDateTime.of(2026, 11, 1, 8, 0), true));
        when(pedidoRepo.findPagadosSinMovimiento(any(LocalDateTime.class))).thenReturn(atrasados);

        Map<String, Object> mapa = service.crm();

        assertThat(mapa.get("porContactar")).isEqualTo(25);
    }

    @Test
    void relojSinAtrasadosReportaCero() {
        when(pedidoRepo.findPagadosSinMovimiento(any(LocalDateTime.class))).thenReturn(List.of());

        Map<String, Object> mapa = service.reloj();

        assertThat(mapa.get("pedidosSinTocar")).isEqualTo(0);
        assertThat((List<?>) mapa.get("filas")).isEmpty();
    }

    @Test
    void buscarEncuentraElPedidoAunqueSeEscribaEnMinusculas() {
        Pedido pedido = pedido(1L, "PED-0012", LocalDateTime.of(2026, 12, 1, 8, 0), false);
        when(pedidoRepo.findByNumeroPedido("ped-0012")).thenReturn(Optional.empty());
        when(pedidoRepo.findByNumeroPedido("PED-0012")).thenReturn(Optional.of(pedido));

        Map<String, Object> destino = service.buscar("ped-0012");

        assertThat(destino.get("tipo")).isEqualTo("pedido");
        assertThat(destino.get("id")).isEqualTo(1L);
    }

    @Test
    void buscarCedulaConGuionesTambienPruebaSoloLosDigitos() {
        Usuario cliente = new Usuario();
        cliente.setId(2L);
        cliente.setNombre("Ana");
        when(pedidoRepo.findByNumeroPedido(anyString())).thenReturn(Optional.empty());
        when(usuarioRepo.findByIdentificacion("1-2345-6789")).thenReturn(Optional.empty());
        when(usuarioRepo.findByIdentificacion("123456789")).thenReturn(Optional.of(cliente));

        Map<String, Object> destino = service.buscar("1-2345-6789");

        assertThat(destino.get("tipo")).isEqualTo("comprador");
        assertThat(destino.get("id")).isEqualTo(2L);
    }

    @Test
    void buscarCedulaLargaOChicaNoReintentaConDigitos() {
        when(pedidoRepo.findByNumeroPedido(anyString())).thenReturn(Optional.empty());
        when(usuarioRepo.findByIdentificacion(anyString())).thenReturn(Optional.empty());

        assertThat(service.buscar("1-2").get("tipo")).isEqualTo("vacio");
        assertThat(service.buscar("1-2345-6789-0123").get("tipo")).isEqualTo("vacio");

        verify(usuarioRepo, times(2)).findByIdentificacion(anyString());
    }

    @Test
    void buscarTiendaDevuelveLaPrimeraCoincidencia() {
        Empresa tienda = new Empresa();
        tienda.setId(3L);
        tienda.setNombreComercial("Doña María");
        when(pedidoRepo.findByNumeroPedido(anyString())).thenReturn(Optional.empty());
        when(usuarioRepo.findByIdentificacion(anyString())).thenReturn(Optional.empty());
        when(empresaRepo.buscarPorNombre("doña maría", PageRequest.of(0, 1)))
            .thenReturn(List.of(tienda));

        Map<String, Object> destino = service.buscar("doña maría");

        assertThat(destino.get("tipo")).isEqualTo("tienda");
        assertThat(destino.get("id")).isEqualTo(3L);
    }

    @Test
    void buscarPersonaUsaElTopeDeUnaFila() {
        Usuario persona = new Usuario();
        persona.setId(4L);
        persona.setNombre("Luis");
        when(pedidoRepo.findByNumeroPedido(anyString())).thenReturn(Optional.empty());
        when(usuarioRepo.findByIdentificacion(anyString())).thenReturn(Optional.empty());
        when(usuarioRepo.buscarClientes("luis", PageRequest.of(0, 1))).thenReturn(List.of(persona));

        Map<String, Object> destino = service.buscar("luis");

        assertThat(destino.get("tipo")).isEqualTo("comprador");
        assertThat(destino.get("id")).isEqualTo(4L);
        verify(usuarioRepo).buscarClientes("luis", Pageable.ofSize(1));
    }

    @Test
    void buscarTextoVacioNoConsultaNada() {
        Map<String, Object> destino = service.buscar("   ");

        assertThat(destino.get("tipo")).isEqualTo("vacio");
    }

    private Pedido pedido(long id, String numero, LocalDateTime fecha, boolean prueba) {
        Pedido pedido = new Pedido();
        pedido.setId(id);
        pedido.setNumeroPedido(numero);
        pedido.setFechaPedido(fecha);
        pedido.setEstadoPedido("PAGADO");
        pedido.setEsPrueba(prueba);
        return pedido;
    }
}
