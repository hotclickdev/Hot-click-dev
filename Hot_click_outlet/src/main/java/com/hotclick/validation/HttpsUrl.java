package com.hotclick.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * El texto, si viene con contenido, es una dirección {@code https://} con servidor, sin usuario ni contraseña
 * incrustados y sin espacios ni caracteres de control. Null y vacío pasan: la obligatoriedad se pide aparte.
 *
 * <p>Solo revisa la forma: no resuelve DNS ni descarga nada (para eso está {@code UrlExternaSegura}). Sirve para
 * enlaces que el servidor guarda y el negocio abre desde su pantalla, como el comprobante de un gasto.
 */
@Documented
@Constraint(validatedBy = HttpsUrlValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface HttpsUrl {

    String message() default "La dirección debe empezar con https://";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
