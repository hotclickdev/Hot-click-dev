package com.hotclick.model;

import com.hotclick.utils.Constants;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Política de cancelación y devolución del pedido (decisión del dueño, 2026-12-22). Regla pura y única: la usan la
 * cancelación, los reembolsos y las pantallas. Fail-closed: lo que no se conoce no se devuelve.
 * <ul>
 *   <li>Antes de preparar: siempre se puede.</li>
 *   <li>En preparación: un personalizado nunca; un producto normal solo si el negocio lo permitía al comprar. Con
 *       varios productos basta uno que no lo permita para que el pedido no se pueda cancelar.</li>
 *   <li>Desde que se avisa que está listo para retirar o que va en camino: nunca.</li>
 * </ul>
 */
public final class PoliticaDevolucion {

    /** Regla de una línea del pedido; se guarda en {@link PedidoItem} al comprar. */
    public enum Regla { PERMITIDA, NO_PERMITIDA, PERSONALIZADO }

    /** Código estable para las pantallas (se traduce en el frontend). */
    public enum Motivo { PERSONALIZADO_EN_ELABORACION, NEGOCIO_NO_PERMITE, EN_ENTREGA, ESTADO_NO_ADMITE }

    public record Evaluacion(boolean permitida, Motivo motivo) {}

    private static final Evaluacion SI = new Evaluacion(true, null);

    private static final Set<String> ANTES_DE_PREPARAR = Set.of(
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PENDIENTE_APROBACION,
        Constants.PEDIDO_PAGADO, Constants.PEDIDO_CONFIRMADO);
    private static final Set<String> EN_PREPARACION = Set.of(
        Constants.PEDIDO_PREPARANDO, Constants.PEDIDO_EN_PREPARACION);
    private static final Set<String> EN_ENTREGA = Set.of(
        Constants.PEDIDO_LISTO_RETIRO, Constants.PEDIDO_ENVIADO, Constants.PEDIDO_ENTREGADO,
        Constants.PEDIDO_COMPLETADO);

    private PoliticaDevolucion() {}

    public static Evaluacion evaluar(Pedido pedido) {
        String estado = normalizar(pedido.getEstadoPedido());
        if (ANTES_DE_PREPARAR.contains(estado)) return SI;
        if (EN_ENTREGA.contains(estado)) return no(Motivo.EN_ENTREGA);
        if (!EN_PREPARACION.contains(estado)) return no(Motivo.ESTADO_NO_ADMITE);
        return evaluarItems(pedido.getItems());
    }

    private static Evaluacion evaluarItems(List<PedidoItem> items) {
        if (items == null || items.isEmpty()) return no(Motivo.NEGOCIO_NO_PERMITE);
        List<Regla> reglas = items.stream().map(PoliticaDevolucion::reglaDe).toList();
        if (reglas.contains(Regla.PERSONALIZADO)) return no(Motivo.PERSONALIZADO_EN_ELABORACION);
        return reglas.contains(Regla.NO_PERMITIDA) ? no(Motivo.NEGOCIO_NO_PERMITE) : SI;
    }

    /** Regla guardada al comprar; los pedidos anteriores a V306 usan la del producto. */
    private static Regla reglaDe(PedidoItem item) {
        return item.getReglaDevolucion() != null ? item.getReglaDevolucion() : reglaDelProducto(item.getProducto());
    }

    public static Regla reglaDelProducto(Producto producto) {
        if (producto == null) return Regla.NO_PERMITIDA;
        if (Boolean.TRUE.equals(producto.getEsPersonalizado())) return Regla.PERSONALIZADO;
        return producto.isDevolucionEnPreparacion() ? Regla.PERMITIDA : Regla.NO_PERMITIDA;
    }

    public static String mensaje(Motivo motivo) {
        return switch (motivo) {
            case PERSONALIZADO_EN_ELABORACION ->
                "Este pedido tiene un producto personalizado y su elaboración ya empezó: no se puede cancelar ni devolver el dinero.";
            case NEGOCIO_NO_PERMITE ->
                "La preparación de este pedido ya empezó y el negocio no acepta devoluciones de estos productos desde ese momento.";
            case EN_ENTREGA ->
                "Ya se avisó que este pedido está en proceso de entrega: no se puede cancelar ni devolver el dinero.";
            case ESTADO_NO_ADMITE -> "El estado actual del pedido no permite cancelarlo ni devolver el dinero.";
        };
    }

    private static Evaluacion no(Motivo motivo) { return new Evaluacion(false, motivo); }

    /** Vacío cuenta como PENDIENTE, igual que en la máquina de estados. */
    private static String normalizar(String estado) {
        return estado == null || estado.isBlank()
            ? Constants.PEDIDO_PENDIENTE : estado.trim().toUpperCase(Locale.ROOT);
    }
}
