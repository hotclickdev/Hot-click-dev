package com.hotclick.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** Un error de base trae la fila en el mensaje; los demás errores conservan el suyo para diagnosticar. */
@DisplayName("GlobalExceptionHandler: los errores de base no vuelcan datos personales al log")
class GlobalExceptionHandlerLogPiiTest {

    private static final String CORREO = "pii.global@example.test";

    private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @BeforeEach
    void escuchar() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void soltar() {
        logger.detachAppender(appender);
    }

    private static SQLException filaRechazada() {
        return new SQLException("ERROR: duplicate key\n  Detail: Key (correo)=(" + CORREO + ") already exists.");
    }

    private String registrado() {
        assertThat(appender.list).hasSize(1);
        ILoggingEvent evento = appender.list.get(0);
        StringBuilder todo = new StringBuilder(evento.getFormattedMessage());
        for (var t = evento.getThrowableProxy(); t != null; t = t.getCause()) todo.append(' ').append(t.getMessage());
        return todo.toString();
    }

    @Test
    @DisplayName("excepción de base sin manejar: queda la clase, no la fila")
    void errorDeBase() {
        var respuesta = handler.handleGeneral(new DataIntegrityViolationException("no se guardó " + CORREO, filaRechazada()));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(500);
        assertThat(registrado()).doesNotContain(CORREO)
            .contains("DataIntegrityViolationException").contains("java.sql.SQLException");
    }

    @Test
    @DisplayName("IllegalStateException causada por la base: tampoco")
    void estadoConCausaDeBase() {
        handler.handleIllegalState(new IllegalStateException("falló", filaRechazada()));

        assertThat(registrado()).doesNotContain(CORREO).contains("IllegalStateException");
    }

    @Test
    @DisplayName("un error que no es de base conserva su mensaje")
    void otroErrorConservaMensaje() {
        handler.handleGeneral(new RuntimeException("detalle para diagnosticar"));

        assertThat(registrado()).contains("detalle para diagnosticar");
    }

    @Test
    @DisplayName("un error ajeno con token, saltos de línea o texto largo se recorta en el log")
    void otroErrorSeRecortaYSeLimpia() {
        String falsoToken = "bot123456789:AA" + "x".repeat(30);
        String largo = "inicio\n" + "a".repeat(200) + " " + falsoToken;
        handler.handleGeneral(new RuntimeException(largo));

        String log = registrado();
        assertThat(log).contains("inicio").doesNotContain(falsoToken).doesNotContain("\n")
            .doesNotContain("a".repeat(150));
        assertThat(appender.list.get(0).getFormattedMessage().length())
            .isLessThanOrEqualTo(com.hotclick.service.telegram.TelegramTexto.MAX_MENSAJE_LOG + 80);
    }
}
