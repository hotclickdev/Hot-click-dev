package com.hotclick.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.hotclick.model.Usuario;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Lo único que el formulario de registro puede fijar en {@code /api/auth/send-verification}. El resto de la cuenta
 * (rol, estado, saldos, acceso social, 2FA…) lo decide el servidor. La política de contraseña y la mayoría de
 * edad las valida {@code AuthVerificationHandler}; {@code contrasenaHash} llega en texto plano y ahí se cifra.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistroCompradorRequest(
        @Size(max = 20) String identificacion,
        @Size(max = 50) String nombre,
        @Size(max = 50) String apellidoPaterno,
        @Size(max = 50) String apellidoMaterno,
        @NotBlank(message = "El correo es requerido") @Size(max = 100) String correo,
        @Size(max = 20) String telefono,
        @Size(max = 20) String telefonoAlterno,
        @NotBlank(message = "La contraseña es requerida") String contrasenaHash,
        Boolean declaraMayoriaEdad) {

    public Usuario aUsuario() {
        Usuario u = new Usuario();
        u.setIdentificacion(identificacion);
        u.setNombre(nombre);
        u.setApellidoPaterno(apellidoPaterno);
        u.setApellidoMaterno(apellidoMaterno);
        u.setCorreo(correo);
        u.setTelefono(telefono);
        u.setTelefonoAlterno(telefonoAlterno);
        u.setContrasenaHash(contrasenaHash);
        u.setDeclaraMayoriaEdad(declaraMayoriaEdad);
        return u;
    }
}
