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
    void numeroGiganteDevuelveNull() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de 123456789012345678901234567890")).isNull();
    }

    @Test
    void millonConTilde() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("1 millón")).isEqualTo(1_000_000L);
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de 1 millón de colones")).isEqualTo(1_000_000L);
    }

    @Test
    void limiteSuperiorInclusivo() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("5 millones")).isEqualTo(5_000_000L);
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("menos de 5 millones")).isEqualTo(5_000_000L);
    }

    @Test
    void mensajeNuloOVacioDevuelveNull() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget(null)).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("   ")).isNull();
    }

    @Test
    void mensajesConDolaresSeRechazan() {
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta 50000 dólares")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("presupuesto de $50000")).isNull();
        assertThat(PublicChatBudgetExtractor.extractMaxBudget("hasta 50000 usd")).isNull();
    }
}
