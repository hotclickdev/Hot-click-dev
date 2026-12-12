package com.hotclick.dto;

import com.hotclick.model.OrdenCompra;
import com.hotclick.model.OrdenCompraItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Proveedor;
import com.hotclick.model.Usuario;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Respuesta de {@code /api/compras}. Antes se serializaba la entidad {@link OrdenCompra}: con
 * {@code open-in-view=false} el {@code Usuario} (y sus {@code roles} LAZY) o el {@code Proveedor} sin cargar
 * hacían que Jackson lanzara {@code LazyInitializationException} después del {@code return} → 500, aunque la
 * orden ya se hubiera guardado. Además exponía la entidad {@code Usuario} completa.
 *
 * <p>Conserva los nombres de campo que lee el frontend ({@code proveedor.nombre}, {@code usuario.nombre},
 * {@code items[].producto.nombreProducto}). Debe construirse con la orden y sus relaciones ya cargadas
 * (JOIN FETCH o dentro de la transacción).
 */
public record OrdenCompraRespuestaDTO(
    Long id,
    String numeroOrden,
    String estado,
    LocalDateTime fechaOrden,
    LocalDateTime fechaRecepcion,
    Integer total,
    String notas,
    ProveedorRef proveedor,
    UsuarioRef usuario,
    List<Item> items
) {

    public record ProveedorRef(Long id, String nombre) {
        static ProveedorRef from(Proveedor p) {
            return p == null ? null : new ProveedorRef(p.getId(), p.getNombre());
        }
    }

    /** Solo el nombre de quien creó la orden: nada de correo, cédula, teléfono ni roles. */
    public record UsuarioRef(String nombre) {
        static UsuarioRef from(Usuario u) {
            return u == null ? null : new UsuarioRef(u.getNombre());
        }
    }

    public record ProductoRef(Long id, String nombreProducto) {
        static ProductoRef from(Producto p) {
            return p == null ? null : new ProductoRef(p.getId(), p.getNombreProducto());
        }
    }

    public record Item(Long id, Integer cantidad, Integer cantidadRecibida, Integer precioUnitario,
                       ProductoRef producto) {
        static Item from(OrdenCompraItem i) {
            return new Item(i.getId(), i.getCantidad(), i.getCantidadRecibida(), i.getPrecioUnitario(),
                ProductoRef.from(i.getProducto()));
        }
    }

    public static OrdenCompraRespuestaDTO from(OrdenCompra o) {
        List<Item> items = o.getItems() == null ? List.of()
            : o.getItems().stream().map(Item::from).toList();
        return new OrdenCompraRespuestaDTO(
            o.getId(), o.getNumeroOrden(), o.getEstado(), o.getFechaOrden(), o.getFechaRecepcion(),
            o.getTotal(), o.getNotas(),
            ProveedorRef.from(o.getProveedor()), UsuarioRef.from(o.getUsuario()), items);
    }
}
