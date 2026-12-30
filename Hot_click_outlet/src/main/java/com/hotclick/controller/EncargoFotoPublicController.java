package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.security.IpParaLlave;
import com.hotclick.service.TurnstileFormGuard;
import com.hotclick.service.encargofoto.EncargoFotoEntrada;
import com.hotclick.service.encargofoto.EncargoFotoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Dejar un encargo desde /buscar/foto, con o sin cuenta. El comprador lo sigue en «Mis solicitudes»
 * ({@code GET /api/servicios/mis-solicitudes}, siempre por el usuario de la sesión): acá no hay lecturas.
 */
@RestController
@RequestMapping("/api/public/encargos-foto")
public class EncargoFotoPublicController {

    private final EncargoFotoService encargos;
    private final TurnstileFormGuard antiBot;
    private final ClientIpResolver ips;

    public EncargoFotoPublicController(EncargoFotoService encargos, TurnstileFormGuard antiBot, ClientIpResolver ips) {
        this.encargos = encargos;
        this.antiBot = antiBot;
        this.ips = ips;
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> crear(@RequestBody EncargoFotoEntrada.Peticion peticion,
                                             @AuthenticationPrincipal UserDetails sesion,
                                             HttpServletRequest request) {
        encargos.exigirHabilitado();
        if (!antiBot.verificado(peticion.turnstileToken(), request)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(TurnstileFormGuard.MSG_ANTI_BOT));
        }
        Long id = encargos.crear(peticion, sesion == null ? null : sesion.getUsername(),
            IpParaLlave.clave(ips.resolve(request)));
        return ResponseEntity.ok(ResponseDTO.success("Encargo recibido", Map.of("id", id)));
    }

    /** Función apagada (404) o tope diario (429): sin esto el manejador global respondería 500. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ResponseDTO> estado(ResponseStatusException ex) {
        return respuestaDe(ex);
    }

    static ResponseEntity<ResponseDTO> respuestaDe(ResponseStatusException ex) {
        String mensaje = ex.getReason() == null ? "Recurso no encontrado" : ex.getReason();
        return ResponseEntity.status(ex.getStatusCode()).body(ResponseDTO.error(mensaje));
    }
}
