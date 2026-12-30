package com.hotclick.service.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Vista previa de los correos de entrega y dinero liberado con datos ficticios. Siempre comprueba que cada correo se
 * arma completo; solo escribe los .html si se pasa {@code -Dcorreos.previa.dir=<carpeta>} (para revisarlos a ojo).
 */
@DisplayName("Vista previa — correos de entrega y dinero liberado")
class CorreosEntregaPreviaTest {

    @Test
    void generaLasVistasPrevias() throws IOException {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        EntregaEmailBuilder entrega = new EntregaEmailBuilder();
        LiberacionEmailBuilder liberacion = new LiberacionEmailBuilder();
        ReflectionTestUtils.setField(entrega, "layout", layout);
        ReflectionTestUtils.setField(liberacion, "layout", layout);

        String token = "b".repeat(64); // token de seguimiento ficticio (64 hex)
        EntregaCorreoDatos normal = new EntregaCorreoDatos(1L, "HC-2040", "Sofía", "comprador@ejemplo.test", token,
            "Tienda Luna", false, "Lo dejamos con el guarda del condominio.", false);
        EntregaCorreoDatos propio = new EntregaCorreoDatos(2L, "HC-2041", "Sofía", "comprador@ejemplo.test", token,
            "Tienda Luna", true, null, false);
        LiberacionCorreoDatos dinero = new LiberacionCorreoDatos(2L, "HC-2041", "Tienda Luna", "negocio@ejemplo.test", 18_350, false);

        Map<String, String> correos = new LinkedHashMap<>();
        correos.put("1-comprador-entregado", entrega.buildEntregado(normal));
        correos.put("2-comprador-confirma-recibido", entrega.buildConfirmarRecibido(propio));
        correos.put("3-comprador-recordatorio", entrega.buildRecordatorio(propio));
        correos.put("4-negocio-dinero-liberado", liberacion.build(dinero));

        correos.values().forEach(html -> assertThat(html).startsWith("<!DOCTYPE html>").endsWith("</html>"));

        String dir = System.getProperty("correos.previa.dir");
        if (dir == null || dir.isBlank()) return;
        Path carpeta = Files.createDirectories(Path.of(dir));
        for (var e : correos.entrySet()) {
            Files.writeString(carpeta.resolve(e.getKey() + ".html"), e.getValue(), StandardCharsets.UTF_8);
        }
    }
}
