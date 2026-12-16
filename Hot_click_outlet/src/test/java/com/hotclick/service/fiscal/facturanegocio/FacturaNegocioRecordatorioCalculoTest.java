package com.hotclick.service.fiscal.facturanegocio;

import com.hotclick.model.FacturaNegocio;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo.Periodo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.hotclick.service.fiscal.facturanegocio.FacturaNegocioRecordatorioCalculo.*;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Recordatorios de la factura a HotClick: plazo, intervalo, tope y trimestre")
class FacturaNegocioRecordatorioCalculoTest {

    static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 16, 9, 0);
    static final LocalDate LIMITE_VENCIDO = LocalDate.of(2026, 12, 7);

    @Test
    @DisplayName("Pendiente: solo después del plazo de la regla fiscal, nunca el mismo día del límite")
    void pendientePorPlazo() {
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, 0, null, AHORA)).isTrue();
        assertThat(toca(FacturaNegocio.PENDIENTE, LIMITE_VENCIDO, 0, null, AHORA)).isTrue();
        assertThat(toca(FacturaNegocio.RECHAZADA, LIMITE_VENCIDO, 0, null, AHORA)).isTrue();
        assertThat(toca(FacturaNegocio.PENDIENTE, AHORA.toLocalDate(), 0, null, AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.PENDIENTE, AHORA.toLocalDate().plusDays(2), 0, null, AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.PENDIENTE, null, 0, null, AHORA)).isFalse();
    }

    @Test
    @DisplayName("Si ya la subió (recibida o aceptada) o no le aplica, no se recuerda")
    void yaSubidaNoSeRecuerda() {
        assertThat(toca(FacturaNegocio.RECIBIDA, LIMITE_VENCIDO, 0, null, AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.ACEPTADA, LIMITE_VENCIDO, 0, null, AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.NO_APLICA, LIMITE_VENCIDO, 0, null, AHORA)).isFalse();
        assertThat(toca(null, LIMITE_VENCIDO, 0, null, AHORA)).isFalse();
    }

    @Test
    @DisplayName("Intervalo: el siguiente sale a los 7 días exactos del anterior, no antes")
    void intervalo() {
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, 1, AHORA.minusDays(INTERVALO_DIAS), AHORA)).isTrue();
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, 1, AHORA.minusDays(INTERVALO_DIAS).plusMinutes(1), AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, 1, AHORA.minusDays(1), AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, 1, AHORA, AHORA)).isFalse();
        assertThat(corte(AHORA)).isEqualTo(AHORA.minusDays(7));
    }

    @Test
    @DisplayName("Tope: después del cuarto recordatorio no se manda otro")
    void tope() {
        LocalDateTime viejo = AHORA.minusDays(30);
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, MAX_RECORDATORIOS - 1, viejo, AHORA)).isTrue();
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, MAX_RECORDATORIOS, viejo, AHORA)).isFalse();
        assertThat(toca(FacturaNegocio.VENCIDA, LIMITE_VENCIDO, MAX_RECORDATORIOS + 3, viejo, AHORA)).isFalse();
    }

    @Test
    @DisplayName("IVA incluido al 13 %: ₡11 300 traen ₡1 300; cero o negativo da cero")
    void ivaIncluidoEnElMonto() {
        assertThat(ivaIncluido(11_300)).isEqualTo(1_300);
        assertThat(ivaIncluido(100)).isEqualTo(12);
        assertThat(ivaIncluido(0)).isZero();
        assertThat(ivaIncluido(-50)).isZero();
        Resumen r = resumen(3, 2, 226_000);
        assertThat(r.ivaSinRespaldarCrc()).isEqualTo(26_000);
        assertThat(r.facturasFaltantes()).isEqualTo(3);
        assertThat(r.negocios()).isEqualTo(2);
    }

    @Test
    @DisplayName("Trimestre calendario y ventana de 10 días antes del cierre")
    void trimestre() {
        assertThat(trimestreDe(LocalDate.of(2026, 12, 16)))
            .isEqualTo(new Periodo(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31)));
        assertThat(trimestreDe(LocalDate.of(2027, 2, 28)))
            .isEqualTo(new Periodo(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 31)));
        assertThat(tocaResumenTrimestral(LocalDate.of(2026, 12, 20))).isFalse();
        assertThat(tocaResumenTrimestral(LocalDate.of(2026, 12, 21))).isTrue();
        assertThat(tocaResumenTrimestral(LocalDate.of(2026, 12, 31))).isTrue();
        assertThat(tocaResumenTrimestral(LocalDate.of(2027, 1, 1))).isFalse();
    }

    @Test
    @DisplayName("Claves de la bandeja del ADMIN: una por trimestre y una por semana")
    void claves() {
        assertThat(claveTrimestre(trimestreDe(LocalDate.of(2026, 11, 3)))).isEqualTo("FACTURAS_TRIMESTRE:2026-10-01");
        // 16 y 20 de diciembre de 2026 caen en la misma semana (lunes 14).
        assertThat(claveSemanal(LocalDate.of(2026, 12, 16))).isEqualTo("FACTURAS_PENDIENTES:2026-12-14");
        assertThat(claveSemanal(LocalDate.of(2026, 12, 20))).isEqualTo(claveSemanal(LocalDate.of(2026, 12, 14)));
        assertThat(claveSemanal(LocalDate.of(2026, 12, 21))).isEqualTo("FACTURAS_PENDIENTES:2026-12-21");
    }
}
