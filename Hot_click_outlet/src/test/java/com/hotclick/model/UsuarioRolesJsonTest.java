package com.hotclick.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regresión patrón LAZY (QA 2026-12-11): {@code Usuario.roles} es {@code @ManyToMany(LAZY)} y no estaba fuera
 * del JSON; cualquier Usuario serializado sin los roles cargados daba 500 con open-in-view=false.
 */
@DisplayName("[REGRESION LAZY] Usuario.roles no se serializa ni se deserializa")
class UsuarioRolesJsonTest {

    private final ObjectMapper mapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** Imita una colección LAZY sin sesión: cualquier acceso lanza, como la PersistentBag de Hibernate. */
    private static final class ListaSinSesion extends AbstractList<Rol> {
        @Override public Rol get(int index) { throw new IllegalStateException("could not initialize - no Session"); }
        @Override public int size() { throw new IllegalStateException("could not initialize - no Session"); }
    }

    @Test
    @DisplayName("Serializar un Usuario con roles sin cargar no lanza y no trae 'roles'")
    void serializarSinTocarRoles() throws Exception {
        Usuario u = new Usuario();
        u.setNombre("Ana");
        u.setRoles(new ListaSinSesion());

        String json = mapper.writeValueAsString(u);

        assertThat(json).contains("\"nombre\":\"Ana\"").doesNotContain("\"roles\"");
    }

    @Test
    @DisplayName("Un cuerpo JSON con roles no asigna roles al Usuario")
    void deserializarIgnoraRoles() throws Exception {
        Usuario u = mapper.readValue("{\"nombre\":\"Ana\",\"roles\":[{\"nombreRol\":\"ADMIN\"}]}", Usuario.class);

        List<Rol> roles = u.getRoles();
        assertThat(roles).isEqualTo(new ArrayList<Rol>());
    }
}
