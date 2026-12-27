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
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Cobro sin registro | alerta [ALERTA-PAGO], contador y dedupe por intent")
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

    private List<ILoggingEvent> errores() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
    }

    @Test
    @DisplayName("Intent sin Pago: una alerta ERROR [ALERTA-PAGO] con id enmascarado, monto, moneda y fecha, y contador en 1")
    void alertaYContador() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("pedidoId", "4821", "numeroPedido", "HC-77")))).isTrue();

        assertThat(contador()).isEqualTo(1.0);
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

        String todo = logs.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", String::concat);
        assertThat(todo).doesNotContain(INTENT).doesNotContain(INTENT.substring(4, 20))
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

        assertThat(alerta.registrar("cmgxzzzz1234567890abcdefWXYZ", intent(Map.of()))).isTrue();
        assertThat(errores()).hasSize(2);
        assertThat(contador()).isEqualTo(2.0);
    }

    @Test
    @DisplayName("Pasada la vigencia (24 h) un intent que sigue sin registro vuelve a alertar una vez")
    void vigenciaVence() {
        alerta.registrar(INTENT, intent(Map.of()));
        ms.addAndGet(CobroHuerfanoAlerta.VIGENCIA.toMillis() - 1);
        assertThat(alerta.registrar(INTENT, intent(Map.of()))).isFalse();
        ms.addAndGet(2);
        assertThat(alerta.registrar(INTENT, intent(Map.of()))).isTrue();
        assertThat(errores()).hasSize(2);
    }

    @Test
    @DisplayName("La memoria está acotada: nunca recuerda más de MAX_RECORDADOS intents")
    void memoriaAcotada() {
        for (int i = 0; i < CobroHuerfanoAlerta.MAX_RECORDADOS + 50; i++) {
            alerta.registrar("cmgx_intent_" + i + "_abcdefghij", intent(Map.of()));
        }
        assertThat(alerta.recordadosAhora()).isEqualTo(CobroHuerfanoAlerta.MAX_RECORDADOS);
    }

    @Test
    @DisplayName("Intent de otro flujo propio (POS tarjeta, enlace de pago, cobro QR): no es huérfano, sin alerta ni contador")
    void otrosFlujosNoAlertan() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("origen", "pos-qr", "posQrSesionId", "5")))).isFalse();
        assertThat(alerta.registrar(INTENT, intent(Map.of("tipo", "ENLACE_FACTURA_TARDIA", "empresaId", "3")))).isFalse();
        assertThat(alerta.registrar(INTENT, intent(Map.of("tipo", "COBRO_QR_REPARTIDOR", "pedidoId", "8")))).isFalse();
        assertThat(errores()).isEmpty();
        assertThat(contador()).isZero();
    }

    @Test
    @DisplayName("SINPE del marketplace sin Pago (checkout revertido) sí alerta, con su origen y pagoId")
    void sinpeMarketplaceAlerta() {
        assertThat(alerta.registrar(INTENT, intent(Map.of("origen", "marketplace-sinpe", "pagoId", "77")))).isTrue();
        assertThat(errores().get(0).getFormattedMessage()).contains("origen=marketplace-sinpe").contains("pagoId=77");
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
            "metadata", Map.of("origen", "x\ny", "pedidoId", "no-numero"));
        alerta.registrar(INTENT, raro);

        String msg = errores().get(0).getFormattedMessage();
        assertThat(msg).doesNotContain("\n").doesNotContain("\r").doesNotContain("falsa")
            .contains("montoCentimos=?").contains("moneda=?").contains("modo=?").contains("origen=?")
            .contains("pedidoId=?").contains("creadoEnOnvo=?");
    }

    @Test
    @DisplayName("Sin datos del intent (mapa vacío o nulo) igual avisa, con signos de pregunta; id nulo o vacío no avisa")
    void datosFaltantes() {
        assertThat(alerta.registrar(INTENT, Map.of())).isTrue();
        assertThat(alerta.registrar("cmgxotro1234567890abcdefQRST", null)).isTrue();
        assertThat(alerta.registrar(null, Map.of())).isFalse();
        assertThat(alerta.registrar("  ", Map.of())).isFalse();
        assertThat(errores()).hasSize(2);
        assertThat(errores().get(0).getFormattedMessage()).contains("montoCentimos=?").contains("moneda=?");
    }
}
