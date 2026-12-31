package com.hotclick.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.hotclick.model.Empresa;
import org.hibernate.Hibernate;

import java.io.IOException;

/**
 * Serializa una relación {@code Empresa} como {@code {"nombreEmpresa": "..."}} y nada más.
 *
 * <p>Con {@code spring.jpa.open-in-view=false}, serializar la entidad {@code Empresa} desde otra entidad
 * fallaba (500) si llegaba como proxy LAZY sin cargar, o si la empresa tenía {@code plan} o
 * {@code bodegaVentaOnline} asignados; y de cargarse exponía datos internos del negocio. Si la empresa no
 * está cargada se escribe {@code null} en vez de intentar abrir el proxy fuera de la sesión.
 */
public class EmpresaNombreJsonSerializer extends StdSerializer<Empresa> {

    public EmpresaNombreJsonSerializer() {
        super(Empresa.class);
    }

    @Override
    public void serialize(Empresa empresa, JsonGenerator gen, SerializerProvider provider) throws IOException {
        if (empresa == null || !Hibernate.isInitialized(empresa)) {
            gen.writeNull();
            return;
        }
        gen.writeStartObject();
        gen.writeStringField("nombreEmpresa", empresa.getNombreEmpresa());
        gen.writeEndObject();
    }
}
