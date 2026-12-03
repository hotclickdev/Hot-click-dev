package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.fondo.FondoBlancoService;
import com.hotclick.service.fondo.FondoBlancoService.Codigo;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FondoBlancoControllerTest {

    @Test
    void cadaRechazoTieneSuEstadoYCodigo() {
        assertThat(FondoBlancoController.rechazo(Codigo.URL_INVALIDA).getStatusCode().value()).isEqualTo(400);
        assertThat(FondoBlancoController.rechazo(Codigo.EN_REVISION).getStatusCode().value()).isEqualTo(409);
        assertThat(FondoBlancoController.rechazo(Codigo.SIN_CUPO).getStatusCode().value()).isEqualTo(429);
        assertThat(FondoBlancoController.rechazo(Codigo.COLA_LLENA).getStatusCode().value()).isEqualTo(429);
        assertThat(FondoBlancoController.rechazo(Codigo.APAGADO).getStatusCode().value()).isEqualTo(503);
        assertThat(FondoBlancoController.rechazo(Codigo.NO_DISPONIBLE).getStatusCode().value()).isEqualTo(503);
        for (Codigo c : Codigo.values()) {
            ResponseEntity<ResponseDTO> r = FondoBlancoController.rechazo(c);
            assertThat(r.getBody()).isNotNull();
            assertThat(r.getBody().getData()).isEqualTo(Map.of("codigo", c.name()));
            assertThat(FondoBlancoController.mensaje(c)).isNotBlank();
        }
    }

    @Test
    void laVistaPreviaVaEnBase64SoloCuandoEstaLista() {
        var listo = FondoBlancoController.vista(new FondoBlancoService.Estado("a", FondoBlancoService.LISTO, null,
            new byte[]{(byte) 0xFF, (byte) 0xD8}));
        assertThat(listo.get("imagen")).isEqualTo("data:image/jpeg;base64,/9g=");
        var error = FondoBlancoController.vista(new FondoBlancoService.Estado("b", FondoBlancoService.ERROR,
            Codigo.NO_DISPONIBLE, null));
        assertThat(error).doesNotContainKey("imagen").containsEntry("codigo", "NO_DISPONIBLE");
    }
}
