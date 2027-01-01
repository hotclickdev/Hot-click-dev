package com.hotclick.model.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.hotclick.model.Usuario;

import java.io.IOException;

/**
 * Serializa al comprador de un pedido solo con lo que un negocio necesita para entregar: nombre y contacto.
 * Evita que las respuestas con el {@code Pedido} completo lleven el resto de la cuenta (estado de seguridad,
 * identificadores internos, notas internas, historial en toda la plataforma). Minimización de datos (Ley 8968).
 */
public class UsuarioContactoSerializer extends StdSerializer<Usuario> {

    public UsuarioContactoSerializer() {
        super(Usuario.class);
    }

    @Override
    public void serialize(Usuario u, JsonGenerator gen, SerializerProvider provider) throws IOException {
        if (!org.hibernate.Hibernate.isInitialized(u)) { // proxy perezoso sin sesión: solo el id, sin tocar la base
            gen.writeStartObject();
            gen.writeObjectField("id", u.getId());
            gen.writeEndObject();
            return;
        }
        // En un pedido el negocio ve el contacto guardado en el pedido, nunca el de la cuenta.
        if (gen.currentValue() instanceof com.hotclick.model.Pedido p) {
            gen.writeStartObject();
            gen.writeObjectField("id", u.getId());
            gen.writeObjectField("nombre", p.nombreComprador());
            gen.writeObjectField("correo", u.getCorreo());
            gen.writeObjectField("telefono", p.getClienteTel());
            gen.writeEndObject();
            return;
        }
        gen.writeStartObject();
        gen.writeObjectField("id", u.getId());
        gen.writeObjectField("nombre", u.getNombre());
        gen.writeObjectField("apellidoPaterno", u.getApellidoPaterno());
        gen.writeObjectField("apellidoMaterno", u.getApellidoMaterno());
        gen.writeObjectField("correo", u.getCorreo());
        gen.writeObjectField("telefono", u.getTelefono());
        gen.writeObjectField("telefonoAlterno", u.getTelefonoAlterno());
        gen.writeEndObject();
    }
}
