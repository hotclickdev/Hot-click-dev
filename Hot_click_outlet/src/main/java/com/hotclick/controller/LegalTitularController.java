package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Identificación pública del titular que exigen las leyes N.° 7472 y 8968 en /privacidad y /terminos.
 * Los valores salen solo de la configuración del servidor: el repositorio es público y no los lleva.
 * Sin configurar, cada campo sale vacío y la página muestra «HotClick».
 */
@RestController
@RequestMapping("/api")
public class LegalTitularController {

    private final Map<String, String> titular;

    public LegalTitularController(@Value("${hotclick.legal.titular.nombre:}") String nombre,
                                  @Value("${hotclick.legal.titular.cedula:}") String cedula,
                                  @Value("${hotclick.legal.titular.domicilio:}") String domicilio) {
        this.titular = Map.of("nombre", nombre.trim(), "cedula", cedula.trim(), "domicilio", domicilio.trim());
        if (titular.containsValue("")) {
            LoggerFactory.getLogger(LegalTitularController.class).warn(
                "Faltan datos del titular (HOTCLICK_LEGAL_TITULAR_*): /privacidad y /terminos no identifican al responsable");
        }
    }

    @GetMapping("/legal/titular")
    public ResponseDTO titular() {
        return ResponseDTO.success("Titular de la plataforma", titular);
    }
}
