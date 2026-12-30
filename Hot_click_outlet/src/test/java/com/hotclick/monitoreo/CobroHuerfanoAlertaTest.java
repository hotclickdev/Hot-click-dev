package com.hotclick.monitoreo;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Cobro sin registro | alerta [ALERTA-PAGO] solo con marca propia, contadores y dedupe por intent")
class CobroHuerfanoAlertaTest {

    private static final String INTENT = "cmgxy1234567890abcdefQRST";

    private final AtomicLong ms = new AtomicLong(1_800_000_000_000L);
    private final Clock clock = new Clock() {
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return Instant.ofEpochMilli(ms.get()); }
    };

    private MeterRegistry registry;
    private CobroHuerfanoAlerta alerta;
    private ListAppender<ILoggingEvent> logs;
    private Logger logger;

    @BeforeEach
    void armar() {
        registry = new SimpleMeterRegistry();
        alerta = new CobroHuerfanoAlerta(registry, clock);
        logger = (Logger) LoggerFactory.getLogger(CobroHuerfanoAlerta.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void cerrar() {
        logger.detachAppender(logs);
    }

    private static Map<String, Object> intent(Map<String, String> metadata) {
        return Map.of("id", INTENT, "status", "succeeded", "amount", 1_250_000, "currency", "CRC", "mode", "live",
            "createdAt", "2026-12-27T15:04:05.000Z", "metadata", metadata);
    }

    private double contador() {
        return registry.get(CobroHuerfanoAlerta.METRICA).counter().count();
    }

    private double contadorSinMarca() {
        return registry.get(CobroHuerfanoAlerta.METRICA_SIN_MARCA).counter().count();
    }

    private List<ILoggingEvent> errores() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
    }

    private List<ILoggingEvent> advertencias() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    }

    @Test
    @DisplayName("Intent con pedidoId y sin Pago: una alerta ERROR [ALERTA-PAGO] con id enmascarado, monto, moneda y fecha, y contador en 1")
    void alertaYContador() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "4821", "numeroPedido", "HC-77")))).isTrue();

        assertThat(contador()).isEqualTo(1.0);
        assertThat(contadorSinMarca()).isZero();
        assertThat(errores()).hasSize(1);
        String msg = errores().get(0).getFormattedMessage();
        assertThat(msg).startsWith("[ALERTA-PAGO]")
            .contains("intent=cmgx...QRST")
            .contains("montoCentimos=1250000")
            .contains("moneda=CRC")
            .contains("modo=live")
            .contains("pedidoId=4821")
            .contains("recibido=2027-01-15T08:00:00Z")
            .contains("creadoEnOnvo=2026-12-27T15:04:05.000Z");
    }

    @Test
    @DisplayName("El log no contiene el id completo del intent ni datos del comprador (aunque estén en la metadata)")
    void sinIdCompletoNiDatosPersonales() {
        alerta.registrar(INTENT, intent(Map.of("pedidoId", "9", "customerEmail", "comprador@example.com",
            "telefono", "88887777", "nombre", "Ana Pérez")));
        alerta.registrar(INTENT + "2", intent(Map.of("customerEmail", "comprador@example.com",
            "telefono", "88887777", "nombre", "Ana Pérez")));

        String todo = logs.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", String::concat);
        assertThat(todo).contains("Intent sin marca propia y sin Pago").contains("[ALERTA-PAGO]")
            .doesNotContain(INTENT).doesNotContain(INTENT.substring(4, 20))
            .doesNotContain("comprador@example.com").doesNotContain("88887777").doesNotContain("Ana");
    }

    @Test
    @DisplayName("Reintento del mismo intent: una sola alerta y el contador sigue en 1; otro intent: segunda alerta")
    void reintentoNoRepite() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "1")))).isTrue();
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "1")))).isFalse();
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "1")))).isFalse();
        assertThat(errores()).hasSize(1);
        assertThat(contador()).isEqualTo(1.0);

        assertThat(alerta.registrar("cmgxzzzz1234567890abcdefWXYZ", intent(Map.of("pedidoId", "2")))).isTrue();
        assertThat(errores()).hasSize(2);
        assertThat(contador()).isEqualTo(2.0);
    }

    @Test
    @DisplayName("Pasada la vigencia (24 h) un intent que sigue sin registro vuelve a alertar una vez")
    void vigenciaVence() {
        alerta.registrar(INTENT, intent(Map.of("pedidoId", "3")));
        ms.addAndGet(CobroHuerfanoAlerta.VIGENCIA.toMillis() - 1);
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "3")))).isFalse();
        ms.addAndGet(2);
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "3")))).isTrue();
        assertThat(errores()).hasSize(2);
    }

    @Test
    @DisplayName("La memoria está acotada en los dos caminos: nunca recuerda más de MAX_RECORDADOS intents")
    void memoriaAcotada() {
        for (int i = 0; i < CobroHuerfanoAlerta.MAX_RECORDADOS + 50; i++) {
            alerta.registrar("cmgx_intent_" + i + "_abcdefghij", intent(Map.of("pedidoId", "5")));
            alerta.registrar("cmgx_sinmarca_" + i + "_abcdefghij", intent(Map.of()));
        }
        assertThat(alerta.recordadosAhora()).isEqualTo(CobroHuerfanoAlerta.MAX_RECORDADOS);
        assertThat(alerta.recordadosSinMarcaAhora()).isEqualTo(CobroHuerfanoAlerta.MAX_RECORDADOS);
    }

    @Test
    @DisplayName("Intent de otro flujo propio (POS tarjeta, enlace de pago, cobro QR): ni alerta ni contadores, aunque traiga pedidoId")
    void otrosFlujosNoAlertan() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("origen", "pos-qr", "posQrSesionId", "5")))).isFalse();
        assertThat(alerta.registrar(INTENT, intent(Map.of("tipo", "ENLACE_FACTURA_TARDIA", "empresaId", "3")))).isFalse();
        assertThat(alerta.registrar(INTENT, intent(Map.of("tipo", "COBRO_QR_REPARTIDOR", "pedidoId", "8")))).isFalse();
        assertThat(errores()).isEmpty();
        assertThat(advertencias()).isEmpty();
        assertThat(contador()).isZero();
        assertThat(contadorSinMarca()).isZero();
    }

    @Test
    @DisplayName("SINPE del marketplace sin Pago (checkout revertido) sí alerta, con su origen y pagoId")
    void sinpeMarketplaceAlerta() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("origen", "marketplace-sinpe", "pagoId", "77")))).isTrue();
        assertThat(errores().get(0).getFormattedMessage()).contains("origen=marketplace-sinpe").contains("pagoId=77");
    }

    @Test
    @DisplayName("Cada marca propia sola basta: pagoId válido, o origen=marketplace-sinpe")
    void cadaMarcaPropiaBasta() {
        assertThat(alerta.registrar("cmgx_a_1234567890abcdef", intent(Map.of("pagoId", "12")))).isTrue();
        assertThat(alerta.registrar("cmgx_b_1234567890abcdef", intent(Map.of("origen", "marketplace-sinpe")))).isTrue();
        assertThat(contador()).isEqualTo(2.0);
        assertThat(contadorSinMarca()).isZero();
    }

    @Test
    @DisplayName("Intent succeeded SIN marca propia (metadata vacía): sin alerta fuerte; solo WARN y el contador aparte")
    void sinMarcaVaciaSoloWarn() {
        assertThat(alerta.registrar(INTENT, intent(Map.of()))).isFalse();

        assertThat(errores()).isEmpty();
        assertThat(advertencias()).hasSize(1);
        String msg = advertencias().get(0).getFormattedMessage();
        assertThat(msg).contains("Intent sin marca propia y sin Pago").contains("intent=cmgx...QRST")
            .contains("montoCentimos=1250000").doesNotContain("[ALERTA-PAGO]");
        assertThat(contadorSinMarca()).isEqualTo(1.0);
        assertThat(contador()).isZero();
    }

    @Test
    @DisplayName("Metadata de suscripción, numeroPedido suelto o pedidoId/pagoId inválidos: no son marca propia")
    void sinMarcaSuscripcionEInvalidas() {
        assertThat(alerta.registrar("cmgx_1_1234567890abcdef", intent(Map.of("empresa_id", "4", "plan_id", "2")))).isFalse();
        assertThat(alerta.registrar("cmgx_2_1234567890abcdef", intent(Map.of("numeroPedido", "HC-77")))).isFalse();
        assertThat(alerta.registrar("cmgx_3_1234567890abcdef", intent(Map.of("pedidoId", "no-numero", "pagoId", "0")))).isFalse();
        assertThat(alerta.registrar("cmgx_4_1234567890abcdef", intent(Map.of("pedidoId", "-5", "origen", "otro")))).isFalse();

        assertThat(errores()).isEmpty();
        assertThat(contador()).isZero();
        assertThat(contadorSinMarca()).isEqualTo(4.0);
    }

    @Test
    @DisplayName("Sin marca propia, el reintento del mismo intent no repite el WARN ni suma al contador aparte")
    void sinMarcaDedupe() {
        alerta.registrar(INTENT, intent(Map.of()));
        alerta.registrar(INTENT, intent(Map.of()));
        alerta.registrar(INTENT, null);

        assertThat(advertencias()).hasSize(1);
        assertThat(contadorSinMarca()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Sentry: la alerta fuerte hace captureMessage una vez (ERROR, [ALERTA-PAGO], sin id completo); sin marca propia o reintento, nunca")
    void sentrySoloConAlertaFuerte() {
        List<String> enviados = new ArrayList<>();
        CobroHuerfanoAlerta conSentry = new CobroHuerfanoAlerta(registry, clock, enviados::add);

        conSentry.registrar(INTENT, intent(Map.of())); // sin marca
        conSentry.registrar(INTENT + "x", intent(Map.of("pedidoId", "7"))); // fuerte
        conSentry.registrar(INTENT + "x", intent(Map.of("pedidoId", "7"))); // reintento

        assertThat(enviados).hasSize(1);
        assertThat(enviados.get(0)).startsWith("[ALERTA-PAGO]").contains("pedidoId=7").doesNotContain(INTENT + "x");
    }

    @Test
    @DisplayName("Si Sentry lanza, la alerta igual queda en el log y registrar no lanza")
    void sentryQueFallaNoRompe() {
        CobroHuerfanoAlerta rota = new CobroHuerfanoAlerta(registry, clock, t -> { throw new IllegalStateException("sin red"); });

        assertThat(rota.registrar(INTENT, intent(Map.of("pedidoId", "7")))).isTrue();
        assertThat(errores()).hasSize(1);
    }

    @Test
    @DisplayName("Las constantes de otros flujos coinciden con las de los servicios (guarda contra desfase)")
    void constantesAlDia() throws Exception {
        assertThat(CobroHuerfanoAlerta.TIPOS_OTRO_FLUJO).containsExactlyInAnyOrder(
            constante("com.hotclick.service.onvo.cuenta.EnlacePagoOnvoService", "TIPO_METADATA"),
            constante("com.hotclick.service.pedido.CobroQrRepartidorService", "TIPO_METADATA"));
        assertThat(CobroHuerfanoAlerta.ORIGEN_POS_QR)
            .isEqualTo(constante("com.hotclick.service.pos.PosTarjetaOnvoService", "ORIGEN_POS_QR"));
    }

    private static String constante(String clase, String campo) throws Exception {
        Field f = Class.forName(clase).getDeclaredField(campo);
        f.setAccessible(true);
        return (String) f.get(null);
    }

    @Test
    @DisplayName("Valores de ONVO o de la metadata con forma rara no se imprimen (sin saltos de línea ni inyección en el log)")
    void valoresNoConfiables() {
        Map<String, Object> raro = Map.of("id", INTENT, "status", "succeeded", "amount", "12\n[ALERTA-PAGO] falsa",
            "currency", "CR\nC", "mode", "live\r\nFAKE", "createdAt", "ayer\n",
            "metadata", Map.of("origen", "x\ny", "pedidoId", "12", "pagoId", "no-numero"));
        alerta.registrar(INTENT, raro);

        String msg = errores().get(0).getFormattedMessage();
        assertThat(msg).doesNotContain("\n").doesNotContain("\r").doesNotContain("falsa")
            .contains("montoCentimos=?").contains("moneda=?").contains("modo=?").contains("origen=?")
            .contains("pedidoId=12").contains("pagoId=?").contains("creadoEnOnvo=?");
    }

    @Test
    @DisplayName("Sin datos del intent (mapa vacío o nulo) cuenta como sin marca propia, con signos de pregunta; id nulo o vacío no avisa")
    void datosFaltantes() {
        assertThat(alerta.registrar(INTENT, Map.of())).isFalse();
        assertThat(alerta.registrar("cmgxotro1234567890abcdefQRST", null)).isFalse();
        assertThat(alerta.registrar(null, Map.of())).isFalse();
        assertThat(alerta.registrar("  ", Map.of())).isFalse();

        assertThat(errores()).isEmpty();
        assertThat(advertencias()).hasSize(2);
        assertThat(advertencias().get(0).getFormattedMessage()).contains("montoCentimos=?").contains("moneda=?");
        assertThat(contadorSinMarca()).isEqualTo(2.0);
    }
}
