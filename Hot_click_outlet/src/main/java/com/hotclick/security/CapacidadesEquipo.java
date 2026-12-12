package com.hotclick.security;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Modelo Dueño + Empleado: qué partes del panel puede usar cada rol de equipo ({@code rol_en_empresa}).
 * Es <b>informativo para el SPA</b> (arma el menú por capacidad y no por nombre de rol); la barrera real siguen
 * siendo {@link SoloPropietarioNegocioInterceptor}, {@link PropietarioGuard}, {@link LectorSoloLecturaInterceptor},
 * {@link CajeroSoloPosInterceptor} y {@link CajeroSinCatalogoInterceptor}. Esta clase no autoriza nada.
 *
 * <p>Las listas reflejan lo que esas reglas ya permiten hoy (matriz de permisos de QA, sesión B). Si se agrega una
 * capacidad nueva, {@code CapacidadesEquipoTest} obliga a clasificarla para cada rol.
 */
public final class CapacidadesEquipo {

    public static final String PROPIETARIO = "PROPIETARIO";
    public static final String ADMIN = "ADMIN";
    public static final String EDITOR = "EDITOR";
    public static final String LECTOR = "LECTOR";
    public static final String CAJERO = "CAJERO";

    /** Identificadores estables que lee el SPA ({@code capacidades} en la respuesta de login). */
    public enum Capacidad {
        POS("pos"),
        PEDIDOS("pedidos"),
        PRODUCTOS("productos"),
        STOCK("stock"),
        CLIENTES("clientes"),
        /** Escrituras operativas (crear, editar). El LECTOR solo mira. */
        EDITAR("editar"),
        /** Visibilidad pública de la tienda: {@link PropietarioGuard#puedeCambiarVisibilidad}. */
        VISIBILIDAD("visibilidad"),
        PANEL("panel"),
        REPORTES_COSTOS("reportes.costos"),
        PLAN("plan"),
        DINERO("dinero"),
        FISCAL("fiscal"),
        EQUIPO("equipo"),
        SUCURSALES("sucursales"),
        PUBLICIDAD("publicidad"),
        IMPORTAR("importar"),
        IA("ia"),
        BORRAR_DATOS("borrar-datos");

        private final String id;

        Capacidad(String id) { this.id = id; }

        public String id() { return id; }
    }

    /** Operación diaria: lo que hoy deja pasar el servidor a un EDITOR. */
    static final Set<Capacidad> OPERACION = EnumSet.of(
        Capacidad.POS, Capacidad.PEDIDOS, Capacidad.PRODUCTOS, Capacidad.STOCK, Capacidad.CLIENTES, Capacidad.EDITAR);

    /**
     * Solo el PROPIETARIO (o el ADMIN de plataforma): rutas de {@link SoloPropietarioNegocioInterceptor} y acciones de
     * {@link PropietarioGuard#puedeGestionarEmpresa}.
     */
    static final Set<Capacidad> SOLO_DUENO = EnumSet.of(
        Capacidad.PANEL, Capacidad.REPORTES_COSTOS, Capacidad.PLAN, Capacidad.DINERO, Capacidad.FISCAL,
        Capacidad.EQUIPO, Capacidad.SUCURSALES, Capacidad.PUBLICIDAD, Capacidad.IMPORTAR, Capacidad.IA,
        Capacidad.BORRAR_DATOS);

    private CapacidadesEquipo() {}

    /**
     * Capacidades del rol de equipo, en el orden del enum. Rol desconocido → lista vacía (falla cerrado).
     * {@code null} (sin membresía activa) no se resuelve aquí: el llamador decide no mandar el campo.
     */
    public static List<String> de(String rolEquipo) {
        if (rolEquipo == null) return List.of();
        return conjunto(rolEquipo.trim().toUpperCase(Locale.ROOT)).stream().map(Capacidad::id).toList();
    }

    static Set<Capacidad> conjunto(String rol) {
        return switch (rol) {
            case PROPIETARIO -> EnumSet.allOf(Capacidad.class);
            case ADMIN -> {
                Set<Capacidad> s = EnumSet.copyOf(OPERACION);
                s.add(Capacidad.VISIBILIDAD);
                yield s;
            }
            case EDITOR -> EnumSet.copyOf(OPERACION);
            case LECTOR -> EnumSet.of(Capacidad.PEDIDOS, Capacidad.PRODUCTOS, Capacidad.STOCK, Capacidad.CLIENTES);
            case CAJERO -> EnumSet.of(Capacidad.POS);
            default -> EnumSet.noneOf(Capacidad.class);
        };
    }
}
