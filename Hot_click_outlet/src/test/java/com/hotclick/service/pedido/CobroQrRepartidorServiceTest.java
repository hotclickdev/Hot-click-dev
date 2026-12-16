package com.hotclick.service.pedido;

import com.hotclick.model.CobroQrParada;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.RutaEntrega;
import com.hotclick.model.RutaEntregaPedido;
import com.hotclick.model.Usuario;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.CobroQrParadaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.RutaEntregaPedidoRepository;
import com.hotclick.repository.RutaEntregaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.OnvoService;
import com.hotclick.service.PaymentService;
import com.hotclick.service.PedidoService;
import com.hotclick.service.envio.ContraEntregaPolitica;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.service.pedido.CobroQrParadaEscritor.CobroQrConflictoException;
import com.hotclick.service.pedido.CobroQrParadaEscritor.CobroQrFrecuenciaException;
import com.hotclick.service.pedido.CobroQrRepartidorService.ResultadoWebhook;
import com.hotclick.service.pedido.RutaEntregaService.CobroQrPublico;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * M-QR: «Cobrar por QR» en la ruta del repartidor. Token ajeno o ruta revocada dan el mismo vacío (404); con el
 * efectivo confirmado no hay QR; el pago solo se confirma con ONVO por GET y nunca acredita dos veces.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("M-QR: cobro por QR de ONVO en la ruta del repartidor")
class CobroQrRepartidorServiceTest {

    private static final String TOKEN = "token-de-la-ruta";
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 15, 10, 0);
    private static final long MONTO = 15_000;

    @Mock private RutaEntregaRepository rutaRepository;
    @Mock private RutaEntregaPedidoRepository paradaRepository;
    @Mock private PedidoRepository pedidoRepository;
    @Mock private PedidoService pedidoService;
    @Mock private PedidoDespachoVerificador despachoVerificador;
    @Mock private ContraEntregaPolitica contraEntregaPolitica;
    @Mock private CompanyScope companyScope;
    @Mock private AuditoriaAdminRegistroService auditoria;
    @Mock private CobroQrParadaRepository cobros;
    @Mock private PagoRepository pagos;
    @Mock private PedidoGrupoService grupos;
    @Mock private PaymentService paymentService;
    @Mock private OnvoService onvo;
    @Mock private OnvoPaymentProvider provider;

    private RutaEntregaService rutas;
    private CobroQrRepartidorService service;
    private RutaEntrega ruta;
    private RutaEntregaPedido parada;
    private Pedido pedido;

    @BeforeEach
    void armar() {
        rutas = new RutaEntregaService(rutaRepository, paradaRepository, pedidoRepository, pedidoService,
            despachoVerificador, contraEntregaPolitica, companyScope, auditoria, "https://hotclick.lat");
        rutas.setCobrosQrParaTest(cobros);
        CobroQrParadaEscritor escritor = new CobroQrParadaEscritor(rutas, cobros, pedidoRepository, pagos, grupos,
            paymentService, auditoria);
        service = new CobroQrRepartidorService(escritor, cobros, onvo, provider, "https://hotclick.lat");
        service.setRelojParaTest(() -> AHORA);

        ruta = new RutaEntrega();
        ruta.setId(3L);
        ruta.setExpiraEn(AHORA.plusDays(1).plusYears(10));
        pedido = new Pedido();
        pedido.setId(40L);
        pedido.setNumeroPedido("ORD-QR-1");
        pedido.setOrigen("ONLINE");
        pedido.setMetodoPago("CONTRA_ENTREGA");
        pedido.setMetodoEnvio("ENVIO_NORMAL_GAM");
        pedido.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        pedido.setTotalPedido(13_000);
        pedido.setCostoEnvio(2_000);
        pedido.setUsuarioFinal(new Usuario());
        parada = new RutaEntregaPedido();
        parada.setRuta(ruta);
        parada.setPedido(pedido);
        parada.setOrden(1);

        when(rutaRepository.findByTokenHash(RutaEntregaService.hash(TOKEN))).thenReturn(Optional.of(ruta));
        when(paradaRepository.deRuta(3L, 40L)).thenReturn(Optional.of(parada));
        when(pedidoRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(pedido));
        when(despachoVerificador.pagoVerificado(pedido)).thenReturn(false);
        when(contraEntregaPolitica.montoAlEntregar(anyString(), anyLong(), anyLong())).thenReturn(MONTO);
        when(grupos.delGrupo(pedido)).thenReturn(List.of(pedido));
        when(grupos.pagoDelGrupo(pedido)).thenReturn(Optional.empty());
        when(cobros.findFirstByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(Optional.empty());
        when(cobros.findFirstByPedidoIdOrderByCreadoEnDesc(40L)).thenReturn(Optional.empty());
        when(cobros.saveAndFlush(any())).thenAnswer(inv -> {
            CobroQrParada c = inv.getArgument(0);
            c.setId(77L);
            return c;
        });
        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.modoEsperado()).thenReturn("test");
        when(onvo.crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), isNull(), anyMap()))
            .thenReturn(new OnvoService.OnvoCheckoutSession("cs_qr_1", "https://checkout.onvo.example/cs_qr_1"));
    }

    // ── Crear ────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("crea el enlace de ONVO por el monto exacto del efectivo pendiente y no expone ids")
    void creaPorMontoExacto() {
        CobroQrPublico qr = service.crear(TOKEN, 40L).orElseThrow();

        verify(onvo).crearCheckoutSession(eq((int) MONTO), anyString(), anyString(), anyString(), isNull(), anyMap());
        assertThat(qr.estado()).isEqualTo(CobroQrPublico.ABIERTO);
        assertThat(qr.url()).isEqualTo("https://checkout.onvo.example/cs_qr_1");
        assertThat(qr.monto()).isEqualTo((int) MONTO);
        assertThat(qr.expiraEn()).isEqualTo(AHORA.plusMinutes(CobroQrParadaEscritor.VIGENCIA_MINUTOS));
        ArgumentCaptor<CobroQrParada> guardado = ArgumentCaptor.forClass(CobroQrParada.class);
        verify(cobros).saveAndFlush(guardado.capture());
        assertThat(guardado.getValue().getOnvoSessionId()).isEqualTo("cs_qr_1");
        assertThat(guardado.getValue().getRutaId()).isEqualTo(3L);
        assertThat(guardado.getValue().getEstado()).isEqualTo(CobroQrParada.CREADO);
    }

    @Test
    @DisplayName("token de otra ruta (pedido ajeno): vacío (404) y no se llama a ONVO")
    void tokenAjeno() {
        when(paradaRepository.deRuta(3L, 40L)).thenReturn(Optional.empty());

        assertThat(service.crear(TOKEN, 40L)).isEmpty();
        assertThat(service.crear("otro-token", 40L)).isEmpty();
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("ruta revocada o vencida: vacío (404), sin QR")
    void rutaRevocada() {
        ruta.setRevocada(true);
        assertThat(service.crear(TOKEN, 40L)).isEmpty();
        ruta.setRevocada(false);
        ruta.setExpiraEn(AHORA.minusYears(100));
        assertThat(service.crear(TOKEN, 40L)).isEmpty();
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("con el efectivo ya confirmado (pago verificado) no se puede crear QR")
    void efectivoYaConfirmado() {
        when(despachoVerificador.pagoVerificado(pedido)).thenReturn(true);

        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).isInstanceOf(CobroQrConflictoException.class)
            .hasMessage(CobroQrParadaEscritor.MSG_YA_PAGADO);
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("parada ya cerrada, pedido con Pago previo o en un grupo con otros pedidos: 409 sin QR")
    void noCobrable() {
        parada.setResultado(RutaEntregaPedido.NO_ENTREGADO);
        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).hasMessage(CobroQrParadaEscritor.MSG_PARADA_CERRADA);
        parada.setResultado(RutaEntregaPedido.PENDIENTE);

        when(grupos.pagoDelGrupo(pedido)).thenReturn(Optional.of(new Pago()));
        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).hasMessage(CobroQrParadaEscritor.MSG_NO_ADMITE);
        when(grupos.pagoDelGrupo(pedido)).thenReturn(Optional.empty());

        when(grupos.delGrupo(pedido)).thenReturn(List.of(pedido, new Pedido()));
        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).hasMessage(CobroQrParadaEscritor.MSG_NO_ADMITE);
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("QR abierto y vigente: se reutiliza sin crear otra sesión en ONVO")
    void reutilizaVigente() {
        CobroQrParada abierto = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(2));
        when(cobros.findFirstByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(Optional.of(abierto));

        CobroQrPublico qr = service.crear(TOKEN, 40L).orElseThrow();

        assertThat(qr.url()).isEqualTo(abierto.getUrl());
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("un QR por parada por minuto: el segundo dentro del minuto da 429")
    void frecuencia() {
        CobroQrParada cancelado = cobro(CobroQrParada.CANCELADO, AHORA.minusSeconds(20));
        when(cobros.findFirstByPedidoIdOrderByCreadoEnDesc(40L)).thenReturn(Optional.of(cancelado));

        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).isInstanceOf(CobroQrFrecuenciaException.class);
        verify(onvo, never()).crearCheckoutSession(anyInt(), anyString(), anyString(), anyString(), any(), anyMap());
    }

    @Test
    @DisplayName("si en el medio se confirmó el efectivo, el registro falla y la sesión de ONVO se expira")
    void registroFallaExpiraSesion() {
        // Primera lectura (prevalidar) sin pago; con el pedido bloqueado ya hay pago verificado.
        when(despachoVerificador.pagoVerificado(pedido)).thenReturn(false, true);

        assertThatThrownBy(() -> service.crear(TOKEN, 40L)).isInstanceOf(CobroQrConflictoException.class);
        verify(provider).expirarSesionParaCancelar("cs_qr_1");
        verify(cobros, never()).saveAndFlush(any());
    }

    // ── Webhook / conciliación ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("pago confirmado por GET: el pedido deja de ser efectivo, Pago ONVO capturado y sigue la liquidación ONVO")
    void webhookPagado() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(1));
        prepararCobroEnBase(c);
        onvoPagado(MONTO * 100);

        assertThat(service.confirmarPorWebhook("cs_qr_1")).isEqualTo(ResultadoWebhook.PAGADO);

        assertThat(c.getEstado()).isEqualTo(CobroQrParada.PAGADO);
        assertThat(pedido.getMetodoPago()).isEqualTo(Constants.PROVEEDOR_ONVO);
        ArgumentCaptor<Pago> pago = ArgumentCaptor.forClass(Pago.class);
        verify(pagos).save(pago.capture());
        assertThat(pago.getValue().getProveedor()).isEqualTo(Constants.PROVEEDOR_ONVO);
        assertThat(pago.getValue().getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(pago.getValue().getMonto()).isEqualTo((int) MONTO);
        assertThat(pago.getValue().getMerchantToken()).isEqualTo("cs_qr_1");
        verify(paymentService).acreditarContraEntregaConfirmada(pedido, pago.getValue());
        // Ya no es efectivo: el repartidor no cobra nada y ve «Pagado».
        assertThat(rutas.cobrarEfectivo(pedido)).isZero();
    }

    @Test
    @DisplayName("webhook repetido: DUPLICADO sin volver a acreditar")
    void webhookDuplicado() {
        CobroQrParada c = cobro(CobroQrParada.PAGADO, AHORA.minusMinutes(1));
        when(cobros.findByOnvoSessionId("cs_qr_1")).thenReturn(Optional.of(c));

        assertThat(service.confirmarPorWebhook("cs_qr_1")).isEqualTo(ResultadoWebhook.DUPLICADO);
        verify(paymentService, never()).acreditarContraEntregaConfirmada(any(), any());
        verify(pagos, never()).save(any());
    }

    @Test
    @DisplayName("doble cobro: si el pedido ya tenía Pago, el QR pagado queda PAGADO_CONFLICTO y no acredita")
    void dobleCobroConflicto() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(1));
        prepararCobroEnBase(c);
        onvoPagado(MONTO * 100);
        when(grupos.pagoDelGrupo(pedido)).thenReturn(Optional.of(new Pago()));

        assertThat(service.confirmarPorWebhook("cs_qr_1")).isEqualTo(ResultadoWebhook.CONFLICTO);

        assertThat(c.getEstado()).isEqualTo(CobroQrParada.PAGADO_CONFLICTO);
        assertThat(pedido.getMetodoPago()).isEqualTo("CONTRA_ENTREGA");
        verify(pagos, never()).save(any());
        verify(paymentService, never()).acreditarContraEntregaConfirmada(any(), any());
    }

    @Test
    @DisplayName("ONVO devuelve otro monto: no se confirma")
    void montoDistinto() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(1));
        prepararCobroEnBase(c);
        onvoPagado(100L);

        assertThat(service.confirmarPorWebhook("cs_qr_1")).isEqualTo(ResultadoWebhook.DATOS_DISTINTOS);
        assertThat(c.getEstado()).isEqualTo(CobroQrParada.CREADO);
        verify(pagos, never()).save(any());
    }

    @Test
    @DisplayName("sesión que no es de un QR de repartidor: NO_ES_COBRO_QR (sigue el flujo normal)")
    void noEsCobroQr() {
        when(cobros.findByOnvoSessionId("cs_otro")).thenReturn(Optional.empty());
        assertThat(service.confirmarPorWebhook("cs_otro")).isEqualTo(ResultadoWebhook.NO_ES_COBRO_QR);
    }

    @Test
    @DisplayName("conciliación: QR vencido sin pagar se expira en ONVO y se cierra EXPIRADO")
    void conciliaVencido() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(30));
        prepararCobroEnBase(c);
        doReturn(Map.of("paymentStatus", "unpaid", "status", "open", "mode", "test")).when(onvo).obtenerCheckoutSession("cs_qr_1");
        when(provider.expirarSesionParaCancelar("cs_qr_1")).thenReturn(true);

        service.conciliarUno(77L);

        assertThat(c.getEstado()).isEqualTo(CobroQrParada.EXPIRADO);
    }

    // ── Cancelar ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("cancelar: solo con ONVO confirmando la expiración el QR se cierra y vuelve el efectivo")
    void cancelar() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(2));
        prepararCobroEnBase(c);
        when(cobros.findFirstByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(Optional.of(c));
        when(provider.expirarSesionParaCancelar("cs_qr_1")).thenReturn(true);

        assertThat(service.cancelar(TOKEN, 40L)).isTrue();
        assertThat(c.getEstado()).isEqualTo(CobroQrParada.CANCELADO);
    }

    @Test
    @DisplayName("cancelar sin confirmación de ONVO: 409 y el QR sigue abierto (bloquea el efectivo)")
    void cancelarSinConfirmar() {
        CobroQrParada c = cobro(CobroQrParada.CREADO, AHORA.minusMinutes(2));
        prepararCobroEnBase(c);
        when(cobros.findFirstByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(Optional.of(c));
        when(provider.expirarSesionParaCancelar("cs_qr_1")).thenReturn(false);
        doReturn(Map.of("paymentStatus", "unpaid", "status", "open", "mode", "test")).when(onvo).obtenerCheckoutSession("cs_qr_1");

        assertThatThrownBy(() -> service.cancelar(TOKEN, 40L))
            .hasMessage(CobroQrRepartidorService.MSG_CANCELAR_SIN_CONFIRMAR);
        assertThat(c.getEstado()).isEqualTo(CobroQrParada.CREADO);
    }

    @Test
    @DisplayName("cancelar con token de otra ruta: false (404)")
    void cancelarTokenAjeno() {
        assertThat(service.cancelar("otro-token", 40L)).isFalse();
        verify(provider, never()).expirarSesionParaCancelar(anyString());
    }

    // ── Bloqueo del efectivo mientras hay QR abierto ─────────────────────────────────────────

    @Test
    @DisplayName("con un QR abierto el repartidor no puede marcar entregado (reportar efectivo) ni «no pude entregar»")
    void qrAbiertoBloqueaCierreDeParada() {
        when(cobros.existsByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(true);
        when(pedidoRepository.findById(40L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> rutas.marcarEntregado(TOKEN, 40L, 15_000))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(RutaEntregaService.MSG_QR_ABIERTO);
        assertThatThrownBy(() -> rutas.marcarNoEntregado(TOKEN, 40L, "No estaba"))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(RutaEntregaService.MSG_QR_ABIERTO);
        verify(pedidoService, never()).entregarContraEntregaPorRepartidor(anyLong());
    }

    @Test
    @DisplayName("la ruta pública muestra el QR abierto o «Pagado» sin ids internos del cobro")
    void vistaPublica() {
        ruta.getParadas().add(parada);
        ruta.setCreadaEn(AHORA);
        ruta.setNombreRepartidor("Repartidor");
        CobroQrParada c = cobro(CobroQrParada.PAGADO, AHORA.minusMinutes(1));
        when(cobros.findByPedidoIdInAndEstadoIn(any(), any())).thenReturn(List.of(c));

        RutaEntregaService.ParadaPublica p = rutas.verPorToken(TOKEN).orElseThrow().paradas().get(0);

        assertThat(p.cobroQr().estado()).isEqualTo(CobroQrPublico.PAGADO);
        assertThat(p.cobroQr().url()).isNull();
    }

    private CobroQrParada cobro(String estado, LocalDateTime creado) {
        CobroQrParada c = new CobroQrParada();
        c.setId(77L);
        c.setPedidoId(40L);
        c.setRutaId(3L);
        c.setMontoCrc((int) MONTO);
        c.setOnvoSessionId("cs_qr_1");
        c.setUrl("https://checkout.onvo.example/cs_qr_1");
        c.setEstado(estado);
        c.setCreadoEn(creado);
        c.setExpiraEn(creado.plusMinutes(CobroQrParadaEscritor.VIGENCIA_MINUTOS));
        return c;
    }

    private void prepararCobroEnBase(CobroQrParada c) {
        when(cobros.findByOnvoSessionId("cs_qr_1")).thenReturn(Optional.of(c));
        when(cobros.findById(77L)).thenReturn(Optional.of(c));
        when(cobros.findByIdForUpdate(77L)).thenReturn(Optional.of(c));
    }

    private void onvoPagado(long montoCentimos) {
        Map<String, Object> sesion = new HashMap<>();
        sesion.put("paymentStatus", "paid");
        sesion.put("status", "open");
        sesion.put("mode", "test");
        sesion.put("paymentIntentId", "pi_qr_1");
        Map<String, Object> intent = new HashMap<>();
        intent.put("id", "pi_qr_1");
        intent.put("status", "succeeded");
        intent.put("mode", "test");
        intent.put("amount", montoCentimos);
        intent.put("currency", "CRC");
        doReturn(sesion).when(onvo).obtenerCheckoutSession("cs_qr_1");
        doReturn(intent).when(onvo).obtenerPaymentIntent("pi_qr_1");
    }
}
