package com.hotclick.wallet;

import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.Empresa;
import com.hotclick.model.MetodoCobro;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.Wallet;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.service.WalletService;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.service.wallet.WalletLiquidacionService;
import com.hotclick.service.wallet.WalletPayoutRequestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Revisión del PR #931: rechazar un retiro cobra la deuda antes de liberar el dinero (931-1) y la devolución de
 * una venta ya liquidada baja el disponible o queda como deuda (931-2). Recorre los servicios reales contra H2.
 */
class WalletRechazoYLiquidacionConDeudaTest extends BaseIntegrationTest {

    private static final long VENTA_A = 94_001L;
    private static final long VENTA_B = 94_002L;
    private static final long VENTA_C = 94_003L;

    @Autowired private WalletService walletService;
    @Autowired private WalletPayoutRequestService payoutRequestService;
    @Autowired private WalletLiquidacionService liquidacionService;
    @Autowired private WalletCreditService creditService;
    @Autowired private WalletRepository walletRepo;
    @Autowired private PayoutRequestRepository payoutRepo;
    @Autowired private EmpresaRepository empresaRepo;
    @Autowired private MetodoCobroRepository metodoRepo;

    private Long empresaId;
    private Long cuentaId;

    @BeforeEach
    void crearNegocioConCuentaVerificada() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("wallet-deuda");
        e.setNombreComercial("wallet-deuda");
        e.setSlug("wallet-deuda-" + System.nanoTime());
        e.setCorreoEmpresa("wallet-deuda@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepo.saveAndFlush(e);
        empresaId = e.getId();

        MetodoCobro cuenta = new MetodoCobro();
        cuenta.setEmpresa(e);
        cuenta.setTipo(MetodoCobro.TIPO_SINPE);
        cuenta.setDestino("00000000");
        cuenta.setMascara("••••-0000");
        cuenta.setActivo(true);
        cuenta.setFechaCreacion(LocalDateTime.now().minusMonths(2));
        cuentaId = metodoRepo.saveAndFlush(cuenta).getId();
    }

    @AfterEach
    void limpiar() {
        jdbcTemplate.update("DELETE FROM hot_click_payout_request_tb WHERE fk_id_empresa = ?", empresaId);
        jdbcTemplate.update("DELETE FROM hot_click_wallet_transaccion_tb WHERE fk_id_empresa = ?", empresaId);
        jdbcTemplate.update("DELETE FROM hot_click_wallet_tb WHERE fk_id_empresa = ?", empresaId);
        metodoRepo.deleteById(cuentaId);
        empresaRepo.deleteById(empresaId);
    }

    private void vender(long pedidoId, long neto) {
        walletService.acreditarVenta(empresaId, neto, neto, 0L, 0L, pedidoId);
    }

    private PayoutRequest pedirRetiro(long monto) {
        return payoutRequestService.solicitarPayout(empresaId, monto, null, null, null, null, null, "retiro");
    }

    private PayoutRequest liquidarTarjeta() {
        return liquidacionService.liquidar(empresaId, PayoutRequest.LIQ_TARJETA, LocalDateTime.now().plusDays(1))
            .orElseThrow();
    }

    private void pagar(PayoutRequest pr) {
        walletService.aprobarPayout(pr.getId(), "pagado");
    }

    private void rechazar(PayoutRequest pr) {
        walletService.rechazarPayout(pr.getId(), "rechazado");
    }

    private void verificarSaldos(long disponible, long retenido, long adeudado) {
        Wallet w = walletRepo.findByEmpresaId(empresaId).orElseThrow();
        assertThat(w.getSaldoDisponible()).as("disponible").isEqualTo(disponible);
        assertThat(w.getSaldoRetenido()).as("retenido").isEqualTo(retenido);
        assertThat(w.getSaldoAdeudado()).as("adeudado").isEqualTo(adeudado);
    }

    private String descripcionLiberacion(PayoutRequest pr) {
        return jdbcTemplate.queryForObject(
            "SELECT descripcion FROM hot_click_wallet_transaccion_tb WHERE tipo = ? AND referencia_id = ?",
            String.class, WalletTransaccion.LIBERACION_PAYOUT, pr.getId());
    }

    @Test
    @DisplayName("931-1: retiro pendiente, reembolso y rechazo → disponible 0, deuda 0 y no se puede volver a retirar")
    void rechazoTrasReembolsoCobraLaDeuda() {
        vender(VENTA_A, 20_000L);
        pagar(pedirRetiro(20_000L)); // el crédito de A queda sin liquidar: el neto del ledger no frena el retiro
        vender(VENTA_B, 10_000L);
        PayoutRequest retiro = pedirRetiro(10_000L);
        creditService.registrarDevolucion(VENTA_B);
        verificarSaldos(0L, 10_000L, 10_000L);

        rechazar(retiro);

        verificarSaldos(0L, 0L, 0L);
        assertThat(descripcionLiberacion(retiro)).contains("₡").contains("cubre la deuda");
        assertThatThrownBy(() -> pedirRetiro(10_000L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("931-1: con deuda menor que el retiro rechazado solo se libera el resto")
    void rechazoConDeudaMenorLiberaElResto() {
        vender(VENTA_A, 10_000L);
        vender(VENTA_B, 4_000L);
        PayoutRequest retiro = pedirRetiro(14_000L);
        creditService.registrarDevolucion(VENTA_B);

        rechazar(retiro);

        verificarSaldos(10_000L, 0L, 0L);
    }

    @Test
    @DisplayName("931-1: con deuda mayor que el retiro rechazado no se libera nada y queda el resto de la deuda")
    void rechazoConDeudaMayorNoLibera() {
        vender(VENTA_A, 10_000L);
        pagar(pedirRetiro(10_000L));
        vender(VENTA_B, 4_000L);
        PayoutRequest retiro = pedirRetiro(4_000L);
        creditService.registrarDevolucion(VENTA_A);

        rechazar(retiro);

        verificarSaldos(0L, 0L, 6_000L);
    }

    @Test
    @DisplayName("Rechazo sin deuda: se libera todo, como siempre")
    void rechazoSinDeudaLiberaTodo() {
        vender(VENTA_A, 10_000L);
        PayoutRequest retiro = pedirRetiro(10_000L);

        rechazar(retiro);

        verificarSaldos(10_000L, 0L, 0L);
        assertThat(descripcionLiberacion(retiro)).doesNotContain("deuda");
    }

    @Test
    @DisplayName("931-1: si lo retenido no alcanza, el rechazo falla y el retiro sigue pendiente")
    void rechazoConRetenidoInconsistenteFalla() {
        vender(VENTA_A, 10_000L);
        PayoutRequest retiro = pedirRetiro(10_000L);
        jdbcTemplate.update("UPDATE hot_click_wallet_tb SET saldo_retenido = 0 WHERE fk_id_empresa = ?", empresaId);

        assertThatThrownBy(() -> rechazar(retiro)).isInstanceOf(IllegalStateException.class);

        verificarSaldos(0L, 0L, 0L);
        assertThat(payoutRepo.findById(retiro.getId()).orElseThrow().getEstado()).isEqualTo(PayoutRequest.PENDIENTE);
    }

    @Test
    @DisplayName("931-2: la devolución de una venta ya liquidada no deja disponible ajeno ni permite cobrar de más")
    void devolucionDeVentaLiquidadaNoInflaElDisponible() {
        vender(VENTA_A, 10_000L);
        pagar(liquidarTarjeta());
        creditService.registrarDevolucion(VENTA_A);
        verificarSaldos(0L, 0L, 10_000L);

        vender(VENTA_B, 15_000L);
        verificarSaldos(5_000L, 0L, 0L);
        PayoutRequest liquidacion = liquidarTarjeta();
        assertThat(liquidacion.getMonto()).as("la deuda se descuenta una sola vez").isEqualTo(5_000L);
        pagar(liquidacion);
        verificarSaldos(0L, 0L, 0L);

        vender(VENTA_C, 8_000L);
        pagar(pedirRetiro(8_000L));
        assertThatThrownBy(() -> pedirRetiro(8_000L)).isInstanceOf(IllegalStateException.class);

        verificarSaldos(0L, 0L, 0L);
        assertThat(walletRepo.findByEmpresaId(empresaId).orElseThrow().getTotalRetirado())
            .as("pagado = ventas menos lo reembolsado").isEqualTo(10_000L + 15_000L + 8_000L - 10_000L);
    }

    @Test
    @DisplayName("Con un retiro manual en revisión la liquidación espera; al rechazarlo liquida el total")
    void liquidacionEsperaAlRetiroEnRevision() {
        vender(VENTA_A, 10_000L);
        PayoutRequest retiro = pedirRetiro(6_000L);

        assertThat(liquidacionService.liquidar(
            empresaId, PayoutRequest.LIQ_TARJETA, LocalDateTime.now().plusDays(1))).isEmpty();
        rechazar(retiro);

        assertThat(liquidarTarjeta().getMonto()).isEqualTo(10_000L);
        verificarSaldos(0L, 10_000L, 0L);
    }

    @Test
    @DisplayName("Con el retiro manual ya pagado la liquidación paga el resto")
    void liquidacionPagaElRestoTrasRetiroPagado() {
        vender(VENTA_A, 10_000L);
        pagar(pedirRetiro(6_000L));

        assertThat(liquidarTarjeta().getMonto()).isEqualTo(4_000L);
        verificarSaldos(0L, 4_000L, 0L);
    }

    @Test
    @DisplayName("931-1 y 931-2: liquidación automática pendiente, reembolso y rechazo → todo queda en cero")
    void rechazoDeLiquidacionAutomaticaTrasReembolso() {
        vender(VENTA_A, 10_000L);
        PayoutRequest liquidacion = liquidarTarjeta();
        creditService.registrarDevolucion(VENTA_A);

        rechazar(liquidacion);

        verificarSaldos(0L, 0L, 0L);
        assertThat(liquidacionService.liquidar(
            empresaId, PayoutRequest.LIQ_TARJETA, LocalDateTime.now().plusDays(1))).isEmpty();
    }
}
