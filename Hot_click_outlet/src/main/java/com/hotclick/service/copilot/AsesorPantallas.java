package com.hotclick.service.copilot;

import com.hotclick.security.CapacidadesEquipo.Capacidad;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lista blanca de pantallas que el Asesor puede abrir. NO son rutas: son claves simbólicas del panel
 * (el cliente las traduce con su propia función de ruta, que depende del plan). Una clave fuera de la lista
 * nunca llega al cliente, y cada pantalla exige la capacidad que ya exige el panel.
 */
public final class AsesorPantallas {

    /** @param capacidad id de {@link Capacidad}; null = cualquier rol con acceso al Asesor */
    public record Pantalla(String clave, String etiqueta, String capacidad, Set<String> filtros) {}

    private static final Map<String, Pantalla> TODAS = new LinkedHashMap<>();

    static {
        add("pos", "Caja", Capacidad.POS.id());
        add("pedidos", "Pedidos", Capacidad.PEDIDOS.id(), "pendientes", "sin_atender", "por_entregar");
        add("productos", "Mis productos", Capacidad.PRODUCTOS.id(), "agotandose", "sin_foto", "sin_venta");
        add("productos/nuevo", "Nuevo producto", Capacidad.PRODUCTOS.id());
        add("bodegas", "Mis bodegas", Capacidad.STOCK.id());
        add("recoleccion", "Recolección", Capacidad.PEDIDOS.id());
        add("encargos", "Encargos", Capacidad.PEDIDOS.id());
        add("reportes", "Reportes", Capacidad.PANEL.id());
        add("opciones", "Opciones", Capacidad.PANEL.id());
        add("tienda", "Tienda", Capacidad.PANEL.id());
        add("cobro", "Cobro", Capacidad.DINERO.id());
        add("plan", "Tu plan", Capacidad.PLAN.id());
        add("equipo", "Equipo", Capacidad.EQUIPO.id());
        add("ayuda", "Ayuda y soporte", null);
    }

    private AsesorPantallas() {}

    private static void add(String clave, String etiqueta, String capacidad, String... filtros) {
        TODAS.put(clave, new Pantalla(clave, etiqueta, capacidad, Set.of(filtros)));
    }

    /** La pantalla si existe en la lista blanca y el acceso la permite; null si no. */
    public static Pantalla permitida(String clave, AsesorAcceso acceso) {
        if (clave == null) return null;
        Pantalla p = TODAS.get(clave);
        if (p == null) return null;
        return p.capacidad() == null || acceso.puede(p.capacidad()) ? p : null;
    }

    /** Claves que este acceso puede abrir (para el esquema de la herramienta y para {@code GET /acceso}). */
    public static List<String> clavesPara(AsesorAcceso acceso) {
        return TODAS.values().stream()
            .filter(p -> p.capacidad() == null || acceso.puede(p.capacidad()))
            .map(Pantalla::clave).toList();
    }
}
