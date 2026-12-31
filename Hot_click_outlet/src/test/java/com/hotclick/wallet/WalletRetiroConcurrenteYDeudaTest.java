package com.hotclick.wallet;

import com.hotclick.exception.RetiroEnCursoException;
import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.MetodoCobro;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.Wallet;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.WalletService;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.service.wallet.WalletPayoutRequestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F3b-011 (retiros simultáneos) y F3b-001 (devolución de una venta ya retirada a mano).
 * H2 no tiene el índice único parcial de payout activo: aquí la única defensa es el bloqueo de fila de la
 * billetera, así que estas pruebas fallan si se quita {@code bloquearFila}.
 */
class WalletRetiroConcurrenteYDeudaTest extends BaseIntegrationTest {

    private static final long EMPRESA = 9311L;
    private static final long PEDIDO_RETIRADO = 93_110L;
    private static final long PEDIDO_NUEVO = 93_111L;

    @Autowired private WalletService walletService;
    @Autowired private WalletPayoutRequestService payoutRequestService;
    @Autowired private WalletCreditService creditService;
    @Autowired private WalletRepository walletRepo;
    @Autowired private WalletTransaccionRepository txRepo;

    @BeforeEach
    void limpiarAntes() {
        limpiar();
    }

    @AfterEach
    void limpiarDespues() {
        limpiar();
    }

    private void limpiar() {
        jdbcTemplate.update("DELETE FROM hot_click_payout_request_tb WHERE fk_id_empresa = ?", EMPRESA);
        jdbcTemplate.update("DELETE FROM hot_click_wallet_transaccion_tb WHERE fk_id_empresa = ?", EMPRESA);
        jdbcTemplate.update("DELETE FROM hot_click_wallet_tb WHERE fk_id_empresa = ?", EMPRESA);
    }

    private void billetera(long disponible) {
        jdbcTemplate.update("""
            INSERT INTO hot_click_wallet_tb
                (fk_id_empresa, saldo_disponible, saldo_retenido, total_acreditado, total_retirado,
                 saldo_adeudado, ultima_actualizacion)
            VALUES (?, ?, 0, ?, 0, 0, NOW())
            """, EMPRESA, disponible, disponible);
    }

    /** Crédito de venta todavía sin liquidación automática (como queda tras un retiro MANUAL). */
    private void creditoSinLiquidar(long pedidoId, long monto) {
        WalletTransaccion c = new WalletTransaccion();
        c.setEmpresaId(EMPRESA);
        c.setTipo(WalletTransaccion.CREDITO_VENTA);
        c.setMonto(monto);
        c.setSaldoTrasMovimiento(monto);
        c.setReferenciaTipo(WalletTransaccion.REF_PEDIDO);
        c.setReferenciaId(pedidoId);
        c.setDescripcion("Venta procesada — pedido #" + pedidoId);
        txRepo.saveAndFlush(c);
    }

    private static MetodoCobro cuentaSinpe() {
        MetodoCobro cuenta = new MetodoCobro();
        cuenta.setTipo(MetodoCobro.TIPO_SINPE);
        cuenta.setDestino("00000000");
        return cuenta;
    }

    private Wallet wallet() {
        return walletRepo.findByEmpresaId(EMPRESA).orElseThrow();
    }

    private long payouts() {
        Long n = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM hot_click_payout_request_tb WHERE fk_id_empresa = ?", Long.class, EMPRESA);
        return n == null ? 0 : n;
    }

    /** Lanza las tareas a la vez y devuelve el resultado o la excepción de cada una. */
    private static List<Object> simultaneos(List<Callable<Object>> tareas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tareas.size());
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<Object>> futuros = new ArrayList<>();
        for (Callable<Object> t : tareas) {
            futuros.add(pool.submit(() -> {
                salida.await();
                try {
                    return t.call();
                } catch (Exception e) {
                    return e;
                }
            }));
        }
        salida.countDown();
        List<Object> resultados = new ArrayList<>();
        for (Future<Object> f : futuros) resultados.add(f.get(20, TimeUnit.SECONDS));
        pool.shutdown();
        return resultados;
    }

    @Test
    @DisplayName("F3b-011: 3 retiros simultáneos → 1 payout y 2 RetiroEnCursoException (409), sin saldo negativo")
    void tresRetirosSimultaneos() throws Exception {
        billetera(14_637L);
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            tareas.add(() -> payoutRequestService.retenerYCrear(
                EMPRESA, 4_000L, PayoutRequest.LIQ_MANUAL, cuentaSinpe(), "retiro simultáneo"));
        }

        List<Object> r = simultaneos(tareas);

        assertThat(r).filteredOn(PayoutRequest.class::isInstance).hasSize(1);
        assertThat(r).filteredOn(RetiroEnCursoException.class::isInstance).hasSize(2);
        assertThat(payouts()).isEqualTo(1L);
        Wallet w = wallet();
        assertThat(w.getSaldoDisponible()).isEqualTo(10_637L);
        assertThat(w.getSaldoRetenido()).isEqualTo(4_000L);
    }

    @Test
    @DisplayName("F3b-011: un segundo retiro con uno abierto responde RetiroEnCursoException, no saldo insuficiente")
    void retiroConUnoAbierto() {
        billetera(10_000L);
        payoutRequestService.retenerYCrear(EMPRESA, 3_000L, PayoutRequest.LIQ_MANUAL, cuentaSinpe(), "primero");

        Object segundo;
        try {
            segundo = payoutRequestService.retenerYCrear(EMPRESA, 3_000L, PayoutRequest.LIQ_MANUAL, cuentaSinpe(), "segundo");
        } catch (RuntimeException e) {
            segundo = e;
        }

        assertThat(segundo).isInstanceOf(RetiroEnCursoException.class)
            .hasFieldOrPropertyWithValue("message", RetiroEnCursoException.MENSAJE);
        assertThat(wallet().getSaldoDisponible()).isEqualTo(7_000L);
    }

    @Test
    @DisplayName("F3b-001: devolución de una venta ya retirada a mano deja deuda visible y la cobra de la venta siguiente")
    void devolucionTrasRetiroManualDejaDeuda() {
        // El negocio ya retiró todo con un retiro MANUAL: disponible 0 y el crédito sigue sin liquidación automática.
        billetera(0L);
        creditoSinLiquidar(PEDIDO_RETIRADO, 11_110L);

        assertThat(creditService.registrarDevolucion(PEDIDO_RETIRADO)).isTrue();

        Wallet tras = wallet();
        assertThat(tras.getSaldoDisponible()).isZero();
        assertThat(tras.getSaldoAdeudado()).as("deuda visible, no se pierde").isEqualTo(11_110L);
        WalletTransaccion dev = txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo(
            WalletTransaccion.REF_PEDIDO, PEDIDO_RETIRADO, WalletTransaccion.DEVOLUCION).orElseThrow();
        assertThat(dev.getMonto()).isEqualTo(-11_110L);
        assertThat(dev.getDescripcion()).contains("queda como deuda");

        // La próxima venta paga primero la deuda.
        walletService.acreditarVenta(EMPRESA, 15_000L, 16_500L, 750L, 750L, PEDIDO_NUEVO);

        Wallet fin = wallet();
        assertThat(fin.getSaldoAdeudado()).isZero();
        assertThat(fin.getSaldoDisponible()).isEqualTo(15_000L - 11_110L);
        assertThat(fin.getTotalAcreditado()).isEqualTo(15_000L);
    }

    @Test
    @DisplayName("F3b-001: con disponible parcial toma lo que hay y adeuda solo el faltante")
    void devolucionConDisponibleParcial() {
        billetera(5_000L);
        creditoSinLiquidar(PEDIDO_RETIRADO, 11_110L);

        creditService.registrarDevolucion(PEDIDO_RETIRADO);

        Wallet w = wallet();
        assertThat(w.getSaldoDisponible()).isZero();
        assertThat(w.getSaldoAdeudado()).isEqualTo(6_110L);
    }

    @Test
    @DisplayName("F3b-001: una venta menor que la deuda la reduce sin liberar disponible")
    void ventaMenorQueDeuda() {
        billetera(0L);
        creditoSinLiquidar(PEDIDO_RETIRADO, 11_110L);
        creditService.registrarDevolucion(PEDIDO_RETIRADO);

        walletService.acreditarVenta(EMPRESA, 4_000L, 4_400L, 200L, 200L, PEDIDO_NUEVO);

        Wallet w = wallet();
        assertThat(w.getSaldoDisponible()).isZero();
        assertThat(w.getSaldoAdeudado()).isEqualTo(7_110L);
    }

    @Test
    @DisplayName("Retiro y devolución simultáneos: nunca saldo negativo y el dinero cuadra en cualquier orden")
    void retiroYDevolucionSimultaneos() throws Exception {
        billetera(11_110L);
        creditoSinLiquidar(PEDIDO_RETIRADO, 11_110L);

        List<Object> r = simultaneos(List.of(
            () -> payoutRequestService.retenerYCrear(EMPRESA, 11_110L, PayoutRequest.LIQ_MANUAL, cuentaSinpe(), "retiro"),
            () -> creditService.registrarDevolucion(PEDIDO_RETIRADO)));

        assertThat(r.get(1)).isEqualTo(Boolean.TRUE);
        Wallet w = wallet();
        assertThat(w.getSaldoDisponible()).isGreaterThanOrEqualTo(0L);
        // Lo retenido para el retiro, si ganó la carrera, queda compensado con deuda: HotClick no pierde.
        assertThat(w.getSaldoDisponible() + w.getSaldoRetenido() - w.getSaldoAdeudado()).isZero();
    }
}
