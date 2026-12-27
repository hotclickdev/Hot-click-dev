package com.hotclick.service.copilot;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Copiloto y Asesor: el modelo por defecto es claude-haiku-5-5")
class AsesorModeloFijoTest {

    @Test
    void elValorPorDefectoEs55() throws Exception {
        assertThat(AiCopilotClaudeClient.MODELO_POR_DEFECTO).isEqualTo("claude-haiku-5-5");
        String valor = AiCopilotClaudeClient.class.getDeclaredField("claudeModel").getAnnotation(Value.class).value();
        assertThat(valor).isEqualTo("${hotclick.ia.copilot.modelo:claude-haiku-5-5}");
        assertThat(new AiCopilotClaudeClient().modelo()).isEqualTo("claude-haiku-5-5");
    }

    @Test
    void application_properties_noLoCambiaA45YElAsesorNace_apagado() throws Exception {
        String props = Files.readString(Path.of("src/main/resources/application.properties"));
        assertThat(props).contains("hotclick.ia.copilot.modelo=${HOTCLICK_COPILOTO_MODELO:claude-haiku-5-5}");
        assertThat(props).contains("hotclick.asesor.habilitado=${HOTCLICK_ASESOR:false}");
        assertThat(new AsesorFlag().habilitado()).isFalse();
    }
}
