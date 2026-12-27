package com.hotclick.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Sesión QR: el receptor de la factura se borra al cerrarse (minimización)")
class PosQrSesionReceptorTest {

    @Test
    @DisplayName("limpiarReceptorFactura deja las cuatro columnas en NULL")
    void limpia() {
        PosQrSesion s = new PosQrSesion();
        s.setReceptorFactura("01", "111111111", "Ana Mora", "ana@example.test");
        s.limpiarReceptorFactura();
        assertThat(s.getReceptorFacturaTipo()).isNull();
        assertThat(s.getReceptorFacturaIdentificacion()).isNull();
        assertThat(s.getReceptorFacturaNombre()).isNull();
        assertThat(s.getReceptorFacturaCorreo()).isNull();
    }

    @Test
    @DisplayName("Cada punto donde la sesión pasa a PAGADO, EXPIRADO o CANCELADO (y el barrido masivo) lo limpia")
    void todosLosPuntosDeCierreLimpian() throws Exception {
        String base = "src/main/java/com/hotclick/";
        String venta = Files.readString(Path.of(base + "service/pos/PosQrVentaService.java"));
        String sesiones = Files.readString(Path.of(base + "service/pos/PosQrSessionService.java"));
        String factory = Files.readString(Path.of(base + "service/pos/PosQrPedidoFactory.java"));
        String repo = Files.readString(Path.of(base + "repository/PosQrSesionRepository.java"));
        assertThat(venta.split("sesion.limpiarReceptorFactura\\(\\);", -1)).hasSize(4);   // 3 expiraciones
        assertThat(sesiones.split("sesion.limpiarReceptorFactura\\(\\);", -1)).hasSize(3); // cancelar + expirar
        assertThat(factory).contains("sesion.limpiarReceptorFactura();");
        assertThat(repo).contains("s.receptorFacturaIdentificacion = NULL");
    }
}
