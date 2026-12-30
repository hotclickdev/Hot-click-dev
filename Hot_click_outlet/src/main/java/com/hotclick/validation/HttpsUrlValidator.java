package com.hotclick.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Regla de {@link HttpsUrl}: solo https, con servidor, sin credenciales en la dirección. */
public class HttpsUrlValidator implements ConstraintValidator<HttpsUrl, String> {

    @Override
    public boolean isValid(String valor, ConstraintValidatorContext contexto) {
        if (valor == null || valor.isBlank()) return true;
        // strip() y no trim(): trim() también quitaría un carácter de control en los extremos y lo dejaría pasar.
        String texto = valor.strip();
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c <= ' ' || c == 0x7f) return false;
        }
        try {
            URI uri = new URI(texto);
            return uri.getScheme() != null
                && "https".equals(uri.getScheme().toLowerCase(Locale.ROOT))
                && uri.getHost() != null
                && !uri.getHost().isBlank()
                && uri.getUserInfo() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
