package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.service.onvo.cuenta.EnlacePagoOnvoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

/**
 * Simulación del ciclo completo con reloj controlado y repositorios en memoria (sin ONVO real):
 * entregado, factura pedida, día 15 vencido, enlace, día 5 sin pago, suspendido, pago, reactivado.
 */
@DisplayName("Ciclo automático de la obligación de factura por pedido")
class ObligacionFacturaCicloTest {

    static final ZoneId CR = ZoneId.of("America/Costa_Rica");

    /** Reloj que se mueve a mano. */
    static class RelojManual extends Clock {
        private Instant ahora;
        RelojManual(LocalDateTime ini) { this.ahora = ini.atZone(CR).toInstant(); }
        void avanzarDias(int d) { ahora = ahora.plusSeconds(d * 86400L); }
        void fijar(LocalDateTime t) { ahora = t.atZone(CR).toInstant(); }
        @Override public ZoneId getZone() { return CR; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return ahora; }
    }

    /** Repositorio en memoria: resuelve por nombre de método solo lo que usa el código. */
    @SuppressWarnings("unchecked")
    static ObligacionFacturaPedidoRepository repoEnMemoria(Map<Long, ObligacionFacturaPedido> db) {
        long[] seq = {0};
        return (ObligacionFacturaPedidoRepository) Proxy.newProxyInstance(ObligacionFacturaPedidoRepository.class.getClassLoader(),
            new Class[]{ObligacionFacturaPedidoRepository.class}, (p, m, a) -> {
                switch (m.getName()) {
                    case "save", "saveAndFlush" -> {
                        ObligacionFacturaPedido o = (ObligacionFacturaPedido) a[0];
                        if (o.getId() == null) ReflectionTestUtils.setField(o, "id", ++seq[0]);
                        db.put(o.getId(), o);
                        return o;
                    }
                    case "insertarSiNoExiste" -> {
                        ObligacionFacturaPedido o = (ObligacionFacturaPedido) a[0];
                        if (db.values().stream().anyMatch(x -> x.getPedidoId().equals(o.getPedidoId()))) return 0;
                        ReflectionTestUtils.setField(o, "id", ++seq[0]);
                        db.put(o.getId(), o);
                        return 1;
                    }
                    case "findById" -> { return Optional.ofNullable(db.get((Long) a[0])); }
                    case "findByPedidoId" -> { return db.values().stream().filter(o -> o.getPedidoId().equals(a[0])).findFirst(); }
                    case "findByIdAndEmpresaId" -> { return db.values().stream().filter(o -> o.getId().equals(a[0]) && o.getEmpresaId().equals(a[1])).findFirst(); }
                    case "findByEstadoOrderBySolicitadaEnAsc" -> {
                        return db.values().stream().filter(o -> o.getEstado().equals(a[0]))
                            .sorted(Comparator.comparing(ObligacionFacturaPedido::getSolicitadaEn)).collect(Collectors.toList());
                    }
                    case "findByEmpresaIdAndEstadoIn" -> {
                        return db.values().stream().filter(o -> o.getEmpresaId().equals(a[0]) && ((Collection<String>) a[1]).contains(o.getEstado())).collect(Collectors.toList());
                    }
                    case "findByEnlacePagoId" -> { return db.values().stream().filter(o -> Objects.equals(o.getEnlacePagoId(), a[0])).collect(Collectors.toList()); }
                    case "empresasConEstado" -> {
                        return db.values().stream().filter(o -> ((Collection<String>) a[0]).contains(o.getEstado())).map(ObligacionFacturaPedido::getEmpresaId).distinct().collect(Collectors.toList());
                    }
                    case "findByEnlacesPreviosContaining" -> { return db.values().stream().filter(o -> o.getEnlacesPrevios() != null && o.getEnlacesPrevios().contains((String) a[0])).collect(Collectors.toList()); }
                    case "findByEmpresaIdOrderBySolicitadaEnDesc" -> { return db.values().stream().filter(o -> o.getEmpresaId().equals(a[0])).collect(Collectors.toList()); }
                    case "existsByClaveXmlAndIdNot" -> { return false; }
                    case "countByEstado" -> { return db.values().stream().filter(o -> o.getEstado().equals(a[0])).count(); }
                    default -> throw new UnsupportedOperationException(m.getName());
                }
            });
    }

    Map<Long, ObligacionFacturaPedido> db;
    Map<Long, EnlacePagoOnvo> enlacesDb;
    RelojManual reloj;
    Pedido pedido;
    Empresa empresa;
    EnlacePagoOnvoService enlacesSvc;
    ObligacionFacturaAvisos avisos;
    ObligacionFacturaService servicio;
    ObligacionFacturaCiclo ciclo;
    boolean onvoCaido;
    EmpresaRepository empresas;

    @BeforeEach
    void preparar() {
        db = new HashMap<>();
        enlacesDb = new HashMap<>();
        onvoCaido = false;
        reloj = new RelojManual(LocalDateTime.of(2027, 3, 11, 10, 0));

        Usuario comprador = new Usuario();
        comprador.setId(5L);
        empresa = new Empresa();
        empresa.setId(7L);
        empresa.setSituacionFiscal("INSCRITO");
        empresa.setFiscalVerificado(true);
        pedido = new Pedido();
        pedido.setId(100L);
        ReflectionTestUtils.setField(pedido, "numeroPedido", "HC-100");
        pedido.setEstadoPedido("ENTREGADO");
        pedido.setFechaEntregaReal(LocalDate.of(2027, 3, 10));
        pedido.setTotalPedido(10_000);
        pedido.setEmpresa(empresa);
        pedido.setUsuarioFinal(comprador);

        PedidoRepository pedidos = mock(PedidoRepository.class);
        when(pedidos.findById(100L)).thenReturn(Optional.of(pedido));
        empresas = mock(EmpresaRepository.class);
        when(empresas.findById(7L)).thenReturn(Optional.of(empresa));
        EnlacePagoOnvoRepository enlaceRepo = mock(EnlacePagoOnvoRepository.class);
        when(enlaceRepo.findById(anyLong())).thenAnswer(i -> Optional.ofNullable(enlacesDb.get(i.getArgument(0))));
        when(enlaceRepo.findByEmpresaIdAndEstado(anyLong(), anyString())).thenAnswer(i ->
            enlacesDb.values().stream().filter(e -> e.getEmpresaId().equals(i.getArgument(0)) && e.getEstado().equals(i.getArgument(1))).toList());

        ConfiguracionFiscalService config = mock(ConfiguracionFiscalService.class);
        when(config.facturaRecargoActivo()).thenReturn(true);
        when(config.reglas()).thenReturn(new ConfiguracionFiscalService.Reglas("SIMPLIFICADO", new BigDecimal("13.00"), 7, 20000, 0));

        enlacesSvc = mock(EnlacePagoOnvoService.class);
        when(enlacesSvc.crear(anyLong(), anyInt(), anyString())).thenAnswer(i -> {
            if (onvoCaido) throw new IllegalStateException("ONVO caído");
            EnlacePagoOnvo e = new EnlacePagoOnvo();
            ReflectionTestUtils.setField(e, "id", 77L);
            e.setEmpresaId(i.getArgument(0));
            e.setMontoCrc(i.getArgument(1));
            e.setMotivo(i.getArgument(2));
            e.setOnvoSessionId("cs_test");
            e.setUrl("https://pago.example/test");
            enlacesDb.put(77L, e);
            return e;
        });

        avisos = spy(new ObligacionFacturaAvisos());
        doNothing().when(avisos).alertaAdmin(anyString());
        doReturn(true).when(avisos).enlaceGenerado(any(), anyString(), anyLong()); // aviso efectivo (correo enviado)
        SuspensionFacturaService suspension = new SuspensionFacturaService(empresas);
        AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
        var repo = repoEnMemoria(db);
        servicio = new ObligacionFacturaService(repo, pedidos, empresas, config, enlaceRepo, suspension, avisos, auditoria, reloj);
        servicio.setDependenciasParaTest(null, null, null, enlacesSvc);
        ciclo = new ObligacionFacturaCiclo(repo, pedidos, enlaceRepo, config, servicio, suspension, avisos, auditoria, reloj);
        ciclo.setEnlacesParaTest(enlacesSvc);
    }

    private ObligacionFacturaPedido solicitar() {
        return servicio.solicitar(100L, 5L, "1-0234-0567", "Ana Pérez", "ana@example.com");
    }

    @Test
    @DisplayName("Ciclo completo sin intervención: factura pedida, vence a los 15, enlace, suspende a los 5, pago reactiva")
    void cicloCompleto() {
        ObligacionFacturaPedido o = solicitar();
        assertThat(o.getEstado()).isEqualTo("SOLICITADA");
        assertThat(o.getFechaLimite()).isEqualTo(LocalDateTime.of(2027, 3, 26, 10, 0));

        reloj.avanzarDias(5);
        assertThat(ciclo.ejecutar().recordatorios()).isEqualTo(1);
        assertThat(ciclo.ejecutar().recordatorios()).isZero(); // idempotente
        reloj.avanzarDias(5);
        assertThat(ciclo.ejecutar().recordatorios()).isEqualTo(1);
        reloj.avanzarDias(4);
        assertThat(ciclo.ejecutar().recordatorios()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("SOLICITADA");

        reloj.avanzarDias(1); // día 15: vence, recargo 13 % de 10 000 y enlace por ese monto
        var r = ciclo.ejecutar();
        assertThat(r.vencidas()).isEqualTo(1);
        assertThat(r.enlaces()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("VENCIDA_RECARGO_POR_PAGAR");
        assertThat(o.getRecargoCrc()).isEqualTo(1_300L);
        assertThat(o.getEnlacePagoId()).isEqualTo(77L);
        verify(enlacesSvc).crear(eq(7L), eq(1_300), anyString());
        assertThat(empresa.isSuspendidoFactura()).isFalse();

        reloj.avanzarDias(4);
        assertThat(ciclo.ejecutar().suspendidas()).isZero();
        reloj.avanzarDias(1); // 5 días desde el aviso del enlace
        assertThat(ciclo.ejecutar().suspendidas()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("SUSPENDIDA");
        assertThat(empresa.isSuspendidoFactura()).isTrue();
        assertThat(empresa.isTiendaPausada()).isTrue();

        reloj.avanzarDias(10); // 10 días suspendido: marca a contactar, nada al negocio
        assertThat(ciclo.ejecutar().aContactar()).isEqualTo(1);
        assertThat(o.getAContactarEn()).isNotNull();
        assertThat(ciclo.ejecutar().aContactar()).isZero();

        enlacesDb.get(77L).setEstado(EnlacePagoOnvo.PAGADO); // el webhook o el poller lo marcó pagado
        assertThat(ciclo.ejecutar().pagadas()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("RECARGO_PAGADO");
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        assertThat(empresa.isTiendaPausada()).isFalse();
    }

    @Test
    @DisplayName("Si falla el enlace nadie se suspende, se reintenta y se alerta una vez al día")
    void enlaceFallidoNoSuspende() {
        ObligacionFacturaPedido o = solicitar();
        onvoCaido = true;
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        assertThat(o.getEstado()).isEqualTo("VENCIDA_RECARGO_POR_PAGAR");
        assertThat(o.getEnlacePagoId()).isNull();
        ciclo.ejecutar(); // mismo día: no repite la alerta
        verify(avisos, times(1)).alertaAdmin(anyString());
        reloj.avanzarDias(30);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        assertThat(o.getEnlaceIntentos()).isGreaterThan(1);
        onvoCaido = false; // ONVO vuelve: se genera el enlace y la cuenta de 5 días empieza ahí
        assertThat(ciclo.ejecutar().enlaces()).isEqualTo(1);
        assertThat(o.getEnlaceAvisadoEn()).isNotNull();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
    }

    @Test
    @DisplayName("Pago por el evento del enlace reactiva al negocio sin esperar al job")
    void pagoPorEventoReactiva() {
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        reloj.avanzarDias(5);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isTrue();
        servicio.alPagarseEnlace(new EnlacePagoPagadoEvent(77L, 7L));
        assertThat(o.getEstado()).isEqualTo("RECARGO_PAGADO");
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        servicio.alPagarseEnlace(new EnlacePagoPagadoEvent(77L, 7L)); // idempotente
        assertThat(o.getEstado()).isEqualTo("RECARGO_PAGADO");
    }

    @Test
    @DisplayName("Reembolso o cancelación anulan la obligación y reactivan al negocio suspendido")
    void anulacion() {
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        reloj.avanzarDias(5);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isTrue();
        assertThat(servicio.anularPorPedido(100L, "REEMBOLSO")).isTrue();
        assertThat(o.getEstado()).isEqualTo("ANULADA");
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        verify(enlacesSvc).cancelar(77L);
        assertThat(servicio.anularPorPedido(100L, "REEMBOLSO")).isFalse(); // idempotente
    }

    @Test
    @DisplayName("La tienda que ya estaba pausada vuelve a quedar pausada al reactivar")
    void pausaPreviaSeConserva() {
        empresa.setTiendaPausada(true);
        SuspensionFacturaService s = new SuspensionFacturaService(mockEmpresas());
        assertThat(s.suspender(7L, reloj.instant().atZone(CR).toLocalDateTime())).isTrue();
        assertThat(s.suspender(7L, LocalDateTime.now())).isFalse();
        assertThat(s.reactivar(7L)).isTrue();
        assertThat(empresa.isTiendaPausada()).isTrue();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        assertThat(s.reactivar(7L)).isFalse();
    }

    private EmpresaRepository mockEmpresas() {
        EmpresaRepository r = mock(EmpresaRepository.class);
        when(r.findById(7L)).thenReturn(Optional.of(empresa));
        return r;
    }

    @Test
    @DisplayName("Con el interruptor apagado el ciclo no hace nada y no se puede pedir factura")
    void interruptorApagado() {
        ConfiguracionFiscalService apagada = mock(ConfiguracionFiscalService.class);
        when(apagada.facturaRecargoActivo()).thenReturn(false);
        var repo = repoEnMemoria(db);
        var c = new ObligacionFacturaCiclo(repo, mock(PedidoRepository.class), mock(EnlacePagoOnvoRepository.class), apagada,
            servicio, new SuspensionFacturaService(mockEmpresas()), avisos, mock(AuditoriaAdminRegistroService.class), reloj);
        assertThat(c.ejecutar().encendido()).isFalse();
        var s = new ObligacionFacturaService(repo, mock(PedidoRepository.class), mockEmpresas(), apagada,
            mock(EnlacePagoOnvoRepository.class), new SuspensionFacturaService(mockEmpresas()), avisos,
            mock(AuditoriaAdminRegistroService.class), reloj);
        assertThatThrownBy(() -> s.solicitar(100L, 5L, "123456789", "Ana", "a@b.com"))
            .isInstanceOf(ObligacionFacturaService.ConflictoObligacionException.class);
        assertThat(db).isEmpty();
    }


    @Test
    @DisplayName("Solicitud: fuera de la ventana de 2 días, de otro comprador o sin entregar se rechaza")
    void solicitudValidaciones() {
        reloj.fijar(LocalDateTime.of(2027, 3, 12, 23, 0)); // último día de la ventana
        assertThat(solicitar().getEstado()).isEqualTo("SOLICITADA");
        db.clear();
        reloj.fijar(LocalDateTime.of(2027, 3, 13, 0, 1));
        assertThatThrownBy(this::solicitar).isInstanceOf(ObligacionFacturaService.ConflictoObligacionException.class);
        reloj.fijar(LocalDateTime.of(2027, 3, 11, 10, 0));
        assertThatThrownBy(() -> servicio.solicitar(100L, 6L, "123456789", "Ana", "a@b.com"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        pedido.setEstadoPedido("PAGADO");
        assertThatThrownBy(this::solicitar).isInstanceOf(ObligacionFacturaService.ConflictoObligacionException.class);
        pedido.setEstadoPedido("ENTREGADO");
        assertThatThrownBy(() -> servicio.solicitar(100L, 5L, "12", "Ana", "a@b.com")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Un negocio que no puede facturar queda en PENDIENTE_EMISION_HOTCLICK y no recibe plazo de XML")
    void negocioNoInscrito() {
        empresa.setSituacionFiscal("NO_INSCRITO");
        empresa.setFiscalVerificado(false);
        ObligacionFacturaPedido o = solicitar();
        assertThat(o.getEstado()).isEqualTo("PENDIENTE_EMISION_HOTCLICK");
        assertThat(o.getModalidad()).isEqualTo("HOTCLICK");
        reloj.avanzarDias(20);
        assertThat(ciclo.ejecutar().vencidas()).isZero();
        assertThat(o.getEstado()).isEqualTo("PENDIENTE_EMISION_HOTCLICK");
    }

    @Test
    @DisplayName("Recargo bajo el mínimo de ONVO: espera sin suspender")
    void bajoMinimo() {
        pedido.setTotalPedido(5_000); // 650 < 1 000
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(40);
        ciclo.ejecutar();
        assertThat(o.getRecargoCrc()).isEqualTo(650L);
        assertThat(o.getEnlacePagoId()).isNull();
        assertThat(o.getEnlaceUltimoError()).isEqualTo("BAJO_MINIMO");
        assertThat(empresa.isSuspendidoFactura()).isFalse();
    }

    @Test
    @DisplayName("M4: sin aviso efectivo al negocio no corren los 5 días; al salir el aviso, la cuenta empieza ahí")
    void sinAvisoEfectivoNoSuspende() {
        doReturn(false).when(avisos).enlaceGenerado(any(), anyString(), anyLong());
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        assertThat(o.getEnlacePagoId()).isEqualTo(77L);
        assertThat(o.getEnlaceAvisadoEn()).isNull();
        reloj.avanzarDias(30);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        doReturn(true).when(avisos).enlaceGenerado(any(), anyString(), anyLong()); // el correo vuelve
        ciclo.ejecutar();
        assertThat(o.getEnlaceAvisadoEn()).isNotNull();
        reloj.avanzarDias(4);
        assertThat(ciclo.ejecutar().suspendidas()).isZero();
        reloj.avanzarDias(1);
        assertThat(ciclo.ejecutar().suspendidas()).isEqualTo(1);
    }

    @Test
    @DisplayName("B1: si ONVO no responde al releer el enlace, ese ciclo no suspende")
    void sinRespuestaDeOnvoNoSuspende() {
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        reloj.avanzarDias(5);
        doThrow(new IllegalStateException("ONVO caído")).when(enlacesSvc).conciliarUno(77L);
        assertThat(ciclo.ejecutar().suspendidas()).isZero();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        doNothing().when(enlacesSvc).conciliarUno(77L);
        assertThat(ciclo.ejecutar().suspendidas()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("SUSPENDIDA");
    }

    @Test
    @DisplayName("M1/M3: con el interruptor apagado se sigue conciliando y reactivando, sin generar nada nuevo")
    void apagadoIgualReactiva() {
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        reloj.avanzarDias(5);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isTrue();
        ConfiguracionFiscalService apagada = mock(ConfiguracionFiscalService.class);
        when(apagada.facturaRecargoActivo()).thenReturn(false);
        when(empresas.findIdsSuspendidosFactura()).thenReturn(List.of(7L));
        var repo = repoEnMemoria(db);
        EnlacePagoOnvoRepository enlaceRepo = mock(EnlacePagoOnvoRepository.class);
        when(enlaceRepo.findById(anyLong())).thenAnswer(i -> Optional.ofNullable(enlacesDb.get(i.getArgument(0))));
        var c = new ObligacionFacturaCiclo(repo, mock(PedidoRepository.class), enlaceRepo, apagada, servicio,
            new SuspensionFacturaService(empresas), avisos, mock(AuditoriaAdminRegistroService.class), reloj);
        enlacesDb.get(77L).setEstado(EnlacePagoOnvo.PAGADO);
        var r = c.ejecutar();
        assertThat(r.encendido()).isFalse();
        assertThat(r.pagadas()).isEqualTo(1);
        assertThat(o.getEstado()).isEqualTo("RECARGO_PAGADO");
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        // Carrera: queda la marca de suspensión sin ninguna obligación suspendida -> la conciliación la quita.
        empresa.setSuspendidoFactura(true);
        empresa.setTiendaPausada(true);
        assertThat(servicio.reconciliarSuspensiones()).isEqualTo(1);
        assertThat(empresa.isSuspendidoFactura()).isFalse();
    }

    @Test
    @DisplayName("M2: pago de un enlace ya desvinculado se aplica a lo pendiente si alcanza, o alerta al admin")
    void pagoDeEnlaceDesvinculado() {
        ObligacionFacturaPedido o = solicitar();
        reloj.avanzarDias(15);
        ciclo.ejecutar();
        assertThat(o.getEnlacesPrevios()).contains(",77,");
        o.asignarEnlace(null); // se canceló/expiró y se desvinculó
        enlacesDb.get(77L).setEstado(EnlacePagoOnvo.PAGADO);
        assertThat(servicio.onEnlacePagado(77L)).isEqualTo(1); // 1 300 cubre lo debido
        assertThat(o.getEstado()).isEqualTo("RECARGO_PAGADO");
        // Un segundo pago sobre el mismo enlace, sin nada pendiente: alerta para devolver.
        ObligacionFacturaPedido otra = new ObligacionFacturaPedido();
        otra.setPedidoId(101L); otra.setEmpresaId(7L); otra.setSolicitadaEn(reloj.instant().atZone(CR).toLocalDateTime());
        otra.setEstado("ANULADA"); otra.asignarEnlace(88L);
        db.put(55L, otra);
        enlacesDb.put(88L, enlacesDb.get(77L));
        otra.asignarEnlace(null);
        reset(avisos);
        doNothing().when(avisos).alertaAdmin(anyString());
        assertThat(servicio.onEnlacePagado(88L)).isZero();
        verify(avisos).alertaAdmin(contains("devolvé"));
    }

    @Test
    @DisplayName("A2: el admin anula una obligación con motivo obligatorio y es idempotente; no anula una ya pagada")
    void anulacionAdmin() {
        ObligacionFacturaPedido o = solicitar();
        assertThatThrownBy(() -> servicio.anularAdmin(o.getId(), " ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(servicio.anularAdmin(o.getId(), "Reembolso acordado por SINPE").getEstado()).isEqualTo("ANULADA");
        assertThat(servicio.anularAdmin(o.getId(), "Reembolso acordado por SINPE").getEstado()).isEqualTo("ANULADA");
        o.setEstado("RECARGO_PAGADO");
        assertThatThrownBy(() -> servicio.anularAdmin(o.getId(), "Reembolso acordado por SINPE"))
            .isInstanceOf(ObligacionFacturaService.ConflictoObligacionException.class);
    }

    @Test
    @DisplayName("A2: el admin levanta la suspensión con motivo; repetirlo no falla")
    void levantarSuspensionAdmin() {
        solicitar();
        reloj.avanzarDias(20);
        ciclo.ejecutar();
        reloj.avanzarDias(5);
        ciclo.ejecutar();
        assertThat(empresa.isSuspendidoFactura()).isTrue();
        assertThatThrownBy(() -> servicio.levantarSuspension(7L, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThat(servicio.levantarSuspension(7L, "Acuerdo con el dueño")).isTrue();
        assertThat(empresa.isSuspendidoFactura()).isFalse();
        assertThat(servicio.levantarSuspension(7L, "Acuerdo con el dueño")).isFalse();
    }

    @Test
    @DisplayName("A1: los datos del comprador solo salen al propietario, y solo mientras falta subir la factura")
    void datosDelCompradorSoloAlPropietario() {
        solicitar();
        var vista = new ObligacionFacturaVista(repoEnMemoria(db), mock(PedidoRepository.class), empresas, mock(EnlacePagoOnvoRepository.class), mock(ConfiguracionFiscalService.class));
        @SuppressWarnings("unchecked")
        var fila = ((List<java.util.Map<String, Object>>) vista.delNegocio(7L, true).get("obligaciones")).get(0);
        assertThat(fila).containsKey("receptor");
        @SuppressWarnings("unchecked")
        var filaEquipo = ((List<java.util.Map<String, Object>>) vista.delNegocio(7L, false).get("obligaciones")).get(0);
        assertThat(filaEquipo).doesNotContainKey("receptor");
        @SuppressWarnings("unchecked")
        var sinDinero = ((List<java.util.Map<String, Object>>) vista.delNegocio(7L, false, false).get("obligaciones")).get(0);
        assertThat(sinDinero).doesNotContainKey("recargoCrc").doesNotContainKey("enlaceUrl"); // N-029 / H-2
        assertThat(fila).containsKey("recargoCrc");
    }

    @Test
    @DisplayName("M6: un pedido de otro comprador y la obligación de otro negocio responden 404 (mismo mensaje)")
    void ajenosResponden404() {
        assertThatThrownBy(() -> servicio.solicitar(100L, 99L, "123456789", "Ana", "a@b.com"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.elegibilidad(100L, 99L)).isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        ObligacionFacturaPedido o = solicitar();
        assertThatThrownBy(() -> servicio.subirXml(8L, o.getId(), "<x/>".getBytes()))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
    }
}
