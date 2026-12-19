package com.hotclick.service.email;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Fechas de los correos en español de Costa Rica: «19 de diciembre de 2026». */
final class CorreoFechas {

    private static final DateTimeFormatter LARGA = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CR"));

    private CorreoFechas() {}

    static String larga(LocalDate fecha) {
        return fecha == null ? "" : fecha.format(LARGA);
    }

    static String larga(LocalDateTime fecha) {
        return fecha == null ? "" : fecha.toLocalDate().format(LARGA);
    }
}
