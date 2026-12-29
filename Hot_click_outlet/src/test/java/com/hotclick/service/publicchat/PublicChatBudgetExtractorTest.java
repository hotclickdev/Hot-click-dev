package com.hotclick.service.publicchat;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PublicChatBudgetExtractorTest {
    @Test
    void millonesSeInterpretanComoUnMillon() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de 5 millones")).isEqualTo(5_000_000L);
    }

    @Test
    void milConDecimalSeLeeBien() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta 15.5 mil")).isEqualTo(15_500L);
    }

    @Test
    void colonesConPuntoDeMilesSigueFuncionando() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de ₡20.000")).isEqualTo(20_000L);
    }

    @Test
    void numerosQueNoSonDineroSeIgnoran() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta 2 personas")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta 3 kilos")).isNull();
    }

    @Test
    void milColones() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("10 mil colones")).isEqualTo(10_000L);
    }

    @Test
    void sufijoK() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("20k")).isEqualTo(20_000L);
    }

    @Test
    void presupuestoSinSeparadores() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("presupuesto de 30000")).isEqualTo(30_000L);
    }

    @Test
    void signoPesoConMontoGrandeSonColones() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de $20.000")).isEqualTo(20_000L);
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("algo de $15 mil")).isEqualTo(15_000L);
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta $5,000")).isEqualTo(5_000L);
    }

    @Test
    void signoPesoJuntoAColonesSonColones() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta $3000 colones")).isEqualTo(3_000L);
    }

    @Test
    void dolaresNoSeTomanComoPresupuesto() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de $800")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta $1,500")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta $1,500.00")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de US$10.000")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("presupuesto de 20000 dólares")).isNull();
    }

    @Test
    void numeroGiganteDevuelveNull() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de 123456789012345678901234567890")).isNull();
    }
}
