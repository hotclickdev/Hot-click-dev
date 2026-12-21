package com.hotclick.exception;

/**
 * F3b-011: el negocio ya tiene un retiro (o una liquidación del mismo tipo) PENDIENTE / EN_PROCESO.
 * Se responde 409 con el mensaje tal cual. Extiende {@link IllegalStateException} para que quien ya
 * capturaba ese tipo (liquidaciones automáticas) siga funcionando igual.
 */
public class RetiroEnCursoException extends IllegalStateException {

    public static final String MENSAJE =
        "Ya tienes un retiro en proceso. Espera a que sea resuelto antes de solicitar otro.";

    public RetiroEnCursoException() {
        super(MENSAJE);
    }
}
