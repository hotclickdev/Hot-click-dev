package com.hotclick.service.email;

import com.hotclick.service.email.CancelacionCorreoDatos.Quien;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Vista previa de los correos de la fase (c) con datos ficticios. Siempre comprueba que cada correo se arma completo; solo
 * escribe los .html si se pasa {@code -Dcorreos.previa.dir=<carpeta>} (para revisarlos a ojo).
 */
@DisplayName("Vista previa — correos de cancelación, factura, plan y comisión")
class CorreosEscenariosPreviaTest {

    @Test
    void generaLasVistasPrevias() throws IOException {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        CancelacionEmailBuilder cancelacion = new CancelacionEmailBuilder();
        FacturaEmailBuilder factura = new FacturaEmailBuilder();
        PlanEmailBuilder plan = new PlanEmailBuilder();
        ComisionEmailBuilder comision = new ComisionEmailBuilder();
        for (Object b : new Object[] {cancelacion, factura, plan, comision}) ReflectionTestUtils.setField(b, "layout", layout);

        String token = "e".repeat(64); // token de seguimiento ficticio (64 hex)
        CancelacionCorreoDatos tienda = new CancelacionCorreoDatos(1L, "HC-2040", "Sofía", "comprador@ejemplo.test", token,
            "Tienda Luna", "negocio@ejemplo.test", 18_350, Quien.TIENDA, "Nos quedamos sin stock de este producto.", false, false);
        CancelacionCorreoDatos hotclick = new CancelacionCorreoDatos(2L, "HC-2041", "Sofía", "comprador@ejemplo.test", token,
            "Tienda Luna", "negocio@ejemplo.test", 18_350, Quien.HOTCLICK, "No pudimos verificar el pago.", true, false);
        FacturaCorreoDatos fe = new FacturaCorreoDatos(7L, "HC-2040", "Sofía", "comprador@ejemplo.test", token, "Tienda Luna",
            "factura electrónica", "00100001010000000123", 18_350, LocalDateTime.of(2026, 12, 19, 10, 30), false);
        PlanCorreoDatos prueba = new PlanCorreoDatos(9L, "Tienda Luna", "negocio@ejemplo.test",
            PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, LocalDate.of(2026, 12, 19), 8);
        PlanCorreoDatos suspendido = new PlanCorreoDatos(9L, "Tienda Luna", "negocio@ejemplo.test",
            PlanCorreoDatos.Tipo.SUSPENDIDO_IMPAGO, LocalDate.of(2026, 12, 28), 0);
        ComisionCorreoDatos aprobada = new ComisionCorreoDatos(9L, "Tienda Luna", "negocio@ejemplo.test", true,
            new BigDecimal("23.00"), new BigDecimal("10.00"), null);
        ComisionCorreoDatos rechazada = new ComisionCorreoDatos(9L, "Tienda Luna", "negocio@ejemplo.test", false,
            new BigDecimal("23.00"), new BigDecimal("23.00"), "La cédula declarada no coincide con la de Hacienda.");

        Map<String, String> correos = new LinkedHashMap<>();
        correos.put("1-comprador-cancelado-por-tienda", cancelacion.buildComprador(tienda));
        correos.put("2-comprador-cancelado-por-hotclick-con-cobro", cancelacion.buildComprador(hotclick));
        correos.put("3-negocio-cancelado-por-su-tienda", cancelacion.buildNegocio(tienda));
        correos.put("4-negocio-cancelado-por-hotclick", cancelacion.buildNegocio(hotclick));
        correos.put("5-comprador-factura-emitida", factura.build(fe));
        correos.put("6-negocio-prueba-terminada", plan.build(prueba));
        correos.put("7-negocio-suspendido-por-impago", plan.build(suspendido));
        correos.put("8-negocio-comision-baja", comision.build(aprobada));
        correos.put("9-negocio-verificacion-rechazada", comision.build(rechazada));

        correos.values().forEach(html -> assertThat(html).startsWith("<!DOCTYPE html>").endsWith("</html>"));

        String dir = System.getProperty("correos.previa.dir");
        if (dir == null || dir.isBlank()) return;
        Path carpeta = Files.createDirectories(Path.of(dir));
        for (var e : correos.entrySet()) {
            Files.writeString(carpeta.resolve(e.getKey() + ".html"), e.getValue(), StandardCharsets.UTF_8);
        }
    }
}
