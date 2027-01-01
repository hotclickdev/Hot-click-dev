package com.hotclick.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("S-031: el pedido solo expone nombre y contacto del comprador")
class PedidoUsuarioFinalJsonTest {

    @Test
    @DisplayName("el JSON del pedido trae solo los campos de contacto, no el resto de la cuenta")
    void soloContacto() throws Exception {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setNombre("Ana");
        u.setApellidoPaterno("Mora");
        u.setCorreo("ana@example.com");
        u.setTelefono("70000000");
        u.setNotasInternas("nota interna");
        u.setIdentificacion("1-1111-1111");
        Pedido p = new Pedido();
        p.setUsuarioFinal(u);

        JsonNode nodo = new ObjectMapper().registerModule(new JavaTimeModule())
            .findAndRegisterModules().valueToTree(p).get("usuarioFinal");

        Set<String> campos = new TreeSet<>();
        nodo.fieldNames().forEachRemaining(campos::add);
        assertThat(campos).containsExactlyInAnyOrder(
            "id", "nombre", "correo", "telefono");
        assertThat(nodo.get("nombre").asText()).isEqualTo("Ana");
        assertThat(nodo.get("telefono").isNull()).isTrue(); // el de la cuenta nunca sale por el pedido
    }

    @Test
    @DisplayName("S-032: solicitudes de servicio y testimonios tampoco llevan la cuenta completa")
    void solicitudesYTestimonios() throws Exception {
        Usuario u = new Usuario();
        u.setId(8L);
        u.setNombre("Luis");
        u.setCorreo("luis@example.com");
        u.setNotasInternas("nota interna");
        SolicitudServicio ss = new SolicitudServicio();
        ss.setUsuario(u);
        Testimonio t = new Testimonio();
        t.setUsuario(u);
        ObjectMapper om = new ObjectMapper().findAndRegisterModules();
        for (JsonNode raiz : new JsonNode[] { om.valueToTree(ss), om.valueToTree(t) }) {
            JsonNode nodo = raiz.get("usuario");
            assertThat(nodo.has("notasInternas")).isFalse();
            assertThat(nodo.has("segmento")).isFalse();
            assertThat(nodo.get("nombre").asText()).isEqualTo("Luis");
        }
    }
}
