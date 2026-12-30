package com.hotclick.exception;

/** F3a-004: un admin no puede bloquearse, eliminarse ni degradarse a sí mismo, ni dejar la plataforma sin admin activo (409). */
public class AdminProtegidoException extends RuntimeException {

    public static final String MENSAJE_PROPIA_CUENTA =
        "No podés bloquear, eliminar ni cambiar el rol de tu propia cuenta de administrador.";
    public static final String MENSAJE_ULTIMO_ADMIN =
        "No se puede: la plataforma debe tener al menos un administrador activo.";

    public AdminProtegidoException(String mensaje) {
        super(mensaje);
    }
}
