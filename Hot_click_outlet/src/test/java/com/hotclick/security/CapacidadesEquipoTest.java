package com.hotclick.security;

import com.hotclick.dto.AuthResponse;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.security.CapacidadesEquipo.Capacidad;
import com.hotclick.service.auth.AuthSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CapacidadesEquipo — tabla rol × capacidad (modelo Dueño + Empleado)")
class CapacidadesEquipoTest {

    private static final Set<Capacidad> LECTURA =
        EnumSet.of(Capacidad.PEDIDOS, Capacidad.PRODUCTOS, Capacidad.STOCK, Capacidad.CLIENTES);

    /**
     * Tabla esperada. Si alguien agrega una capacidad al enum sin decidir quién la tiene, la prueba
     * {@link #todaCapacidadEstaClasificada()} falla: hay que agregarla aquí y en {@code CapacidadesEquipo}.
     */
    private static final Map<String, Set<Capacidad>> ESPERADO = Map.of(
        "PROPIETARIO", EnumSet.allOf(Capacidad.class),
        "ADMIN", union(CapacidadesEquipo.OPERACION, EnumSet.of(Capacidad.VISIBILIDAD)),
        "EDITOR", EnumSet.copyOf(CapacidadesEquipo.OPERACION),
        "LECTOR", LECTURA,
        "CAJERO", EnumSet.of(Capacidad.POS));

    @Test
    @DisplayName("cada rol de equipo tiene exactamente las capacidades de la tabla")
    void tablaRolPorCapacidad() {
        ESPERADO.forEach((rol, esperado) ->
            assertThat(CapacidadesEquipo.conjunto(rol)).as(rol).containsExactlyInAnyOrderElementsOf(esperado));
    }

    @Test
    @DisplayName("toda capacidad está en OPERACION o en SOLO_DUENO (o es VISIBILIDAD), sin solaparse")
    void todaCapacidadEstaClasificada() {
        Set<Capacidad> clasificadas = union(CapacidadesEquipo.OPERACION, CapacidadesEquipo.SOLO_DUENO);
        clasificadas.add(Capacidad.VISIBILIDAD);
        assertThat(clasificadas).containsExactlyInAnyOrder(Capacidad.values());
        assertThat(CapacidadesEquipo.OPERACION).doesNotContainAnyElementsOf(CapacidadesEquipo.SOLO_DUENO);
    }

    @Test
    @DisplayName("ningún miembro que no es el dueño recibe una capacidad solo del dueño")
    void soloDuenoNuncaParaMiembros() {
        for (String rol : List.of("ADMIN", "EDITOR", "LECTOR", "CAJERO")) {
            assertThat(CapacidadesEquipo.conjunto(rol)).as(rol)
                .doesNotContainAnyElementsOf(CapacidadesEquipo.SOLO_DUENO);
        }
    }

    @Test
    @DisplayName("rol desconocido o nulo → nada (falla cerrado); mayúsculas y espacios se normalizan")
    void rolDesconocido_nada() {
        assertThat(CapacidadesEquipo.de("SUPERVISOR")).isEmpty();
        assertThat(CapacidadesEquipo.de(null)).isEmpty();
        assertThat(CapacidadesEquipo.de(" editor ")).containsExactly("pos", "pedidos", "productos", "stock",
            "clientes", "editar");
    }

    @Test
    @DisplayName("identificadores únicos y estables para el SPA")
    void idsUnicos() {
        List<String> ids = Arrays.stream(Capacidad.values()).map(Capacidad::id).toList();
        assertThat(ids).doesNotHaveDuplicates().contains("plan", "dinero", "equipo", "reportes.costos", "borrar-datos");
    }

    @Test
    @DisplayName("login: AuthResponse lleva capacidades según la membresía; sin membresía queda null")
    void authResponse_capacidades() {
        MiembroEmpresa editor = new MiembroEmpresa();
        editor.setRolEnEmpresa("EDITOR");
        AuthResponse resp = new AuthResponse();
        AuthSupport.aplicarRolEquipo(resp, editor, List.of("pos.usar"));
        assertThat(resp.getCapacidades()).contains("pos", "pedidos").doesNotContain("plan", "dinero", "equipo");

        AuthResponse sinMembresia = new AuthResponse();
        AuthSupport.aplicarRolEquipo(sinMembresia, (MiembroEmpresa) null, List.of());
        assertThat(sinMembresia.getCapacidades()).isNull();
    }

    private static Set<Capacidad> union(Set<Capacidad> a, Set<Capacidad> b) {
        Set<Capacidad> s = EnumSet.copyOf(a);
        s.addAll(b);
        return s;
    }
}
