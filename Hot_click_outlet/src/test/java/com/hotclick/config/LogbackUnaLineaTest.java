package com.hotclick.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.assertj.core.api.Assertions.assertThat;

/** Un mensaje con saltos de línea no puede fabricar renglones nuevos en el log. */
class LogbackUnaLineaTest {

    @Test
    void elMensajeQuedaEnUnSoloRenglon() throws Exception {
        String patron;
        try (var in = getClass().getResourceAsStream("/logback-spring.xml")) {
            var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
            var propiedad = (org.w3c.dom.Element) doc.getElementsByTagName("property").item(0);
            assertThat(propiedad.getAttribute("name")).isEqualTo("PATRON");
            patron = propiedad.getAttribute("value");
        }
        LoggerContext contexto = new LoggerContext();
        contexto.setMDCAdapter(new ch.qos.logback.classic.util.LogbackMDCAdapter());
        PatternLayout layout = new PatternLayout();
        layout.setContext(contexto);
        layout.setPattern(patron);
        layout.start();
        Logger logger = contexto.getLogger("prueba");

        String salida = layout.doLayout(new LoggingEvent("x", logger, Level.INFO,
            "buscar: {}", null, new Object[] {"a\r\nINFO falso\nfin"}));

        assertThat(salida).endsWith("buscar: a INFO falso fin" + System.lineSeparator());
        assertThat(salida.strip().lines()).hasSize(1);
    }
}
