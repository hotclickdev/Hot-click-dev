package com.hotclick.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** El negocio llegó al tope de invitaciones de equipo en 24 horas (en total o a un mismo correo) → 429. */
@ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
public class LimiteInvitacionesEquipoException extends RuntimeException {
    public LimiteInvitacionesEquipoException(String mensaje) { super(mensaje); }
}
