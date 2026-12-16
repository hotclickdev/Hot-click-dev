package com.hotclick.service.pedido;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.RutaEntrega;
import com.hotclick.model.RutaEntregaPedido;
import com.hotclick.repository.RutaEntregaRepository;
import com.hotclick.security.CompanyScope;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * «Avisar al negocio»: para cada negocio de una ruta de reparto, los datos con los que el admin arma un WhatsApp
 * (el front solo prepara el texto; nadie envía nada automáticamente).
 *
 * <p>Cada aviso lleva SOLO los productos de ese negocio. Si un pedido tiene productos de varios negocios, cada uno
 * recibe su parte y el monto a cobrar es el subtotal de sus productos (nunca el total del pedido ajeno).
 */
@Service
public class AvisoNegocioRutaService {

    public static final String PAGO_EFECTIVO = "EFECTIVO";
    public static final String PAGO_PAGADO = "PAGADO";

    private final RutaEntregaRepository rutaRepository;
    private final RutaEntregaService rutaEntregaService;
    private final CompanyScope companyScope;

    public AvisoNegocioRutaService(RutaEntregaRepository rutaRepository, RutaEntregaService rutaEntregaService,
                                   CompanyScope companyScope) {
        this.rutaRepository = rutaRepository;
        this.rutaEntregaService = rutaEntregaService;
        this.companyScope = companyScope;
    }

    public record ProductoAviso(String nombre, int cantidad) {}

    /** metodoPago: EFECTIVO (el repartidor cobra {@code cobrar}) o PAGADO (cobrar = 0). */
    public record PedidoAviso(Long pedidoId, String numeroPedido, String direccion, String metodoPago, long cobrar,
                              List<ProductoAviso> productos) {}

    /** telefono null si el negocio no tiene uno guardado (el botón se deshabilita). */
    public record AvisoNegocio(Long negocioId, String nombre, String telefono, List<PedidoAviso> pedidos) {}

    /** @return vacío si la ruta no existe. */
    @Transactional(readOnly = true)
    public Optional<List<AvisoNegocio>> avisosDeRuta(Long rutaId) {
        if (!companyScope.isAdminIT() || companyScope.isImpersonating()) {
            throw new AccessDeniedException("Solo el admin de plataforma, sin sesión de soporte.");
        }
        return rutaRepository.findById(rutaId).map(this::avisos);
    }

    List<AvisoNegocio> avisos(RutaEntrega ruta) {
        Map<Long, Acumulado> porNegocio = new LinkedHashMap<>();
        List<RutaEntregaPedido> paradas = new ArrayList<>(ruta.getParadas());
        paradas.sort(Comparator.comparing(RutaEntregaPedido::getOrden, Comparator.nullsLast(Integer::compare)));
        for (RutaEntregaPedido parada : paradas) {
            agregarPedido(porNegocio, parada.getPedido());
        }
        return porNegocio.values().stream().map(Acumulado::aviso).toList();
    }

    private void agregarPedido(Map<Long, Acumulado> porNegocio, Pedido p) {
        Empresa duenoPedido = p.getEmpresa();
        Map<Long, List<PedidoItem>> itemsPorNegocio = new LinkedHashMap<>();
        Map<Long, Empresa> negocios = new LinkedHashMap<>();
        for (PedidoItem item : p.getItems()) {
            Empresa e = negocioDeItem(item, duenoPedido);
            if (e == null) continue; // sin negocio identificable: no se le manda a nadie
            negocios.putIfAbsent(e.getId(), e);
            itemsPorNegocio.computeIfAbsent(e.getId(), k -> new ArrayList<>()).add(item);
        }
        if (itemsPorNegocio.isEmpty() && duenoPedido != null) {
            negocios.put(duenoPedido.getId(), duenoPedido);
            itemsPorNegocio.put(duenoPedido.getId(), List.of());
        }
        long cobrarPedido = rutaEntregaService.cobrarEfectivo(p);
        boolean unSoloNegocio = itemsPorNegocio.size() == 1;
        for (Map.Entry<Long, List<PedidoItem>> entrada : itemsPorNegocio.entrySet()) {
            Empresa e = negocios.get(entrada.getKey());
            List<PedidoItem> items = entrada.getValue();
            long cobrar = montoNegocio(cobrarPedido, unSoloNegocio, items);
            String metodo = cobrarPedido > 0 ? PAGO_EFECTIVO : PAGO_PAGADO;
            PedidoAviso aviso = new PedidoAviso(p.getId(), p.getNumeroPedido(), p.getDireccionEntrega(), metodo, cobrar,
                items.stream().map(AvisoNegocioRutaService::producto).toList());
            porNegocio.computeIfAbsent(e.getId(), k -> new Acumulado(e, telefono(e, p))).pedidos.add(aviso);
        }
    }

    /** El negocio del producto; si el producto no lo trae, el del pedido. */
    private static Empresa negocioDeItem(PedidoItem item, Empresa duenoPedido) {
        Producto prod = item.getProducto();
        Empresa e = prod == null ? null : prod.getEmpresa();
        return e != null ? e : duenoPedido;
    }

    /**
     * Lo que el repartidor cobra por la parte de este negocio: 0 si ya está pagado; todo lo del pedido si el pedido
     * es de un solo negocio; si hay varios, solo el subtotal de los productos de este negocio.
     */
    static long montoNegocio(long cobrarPedido, boolean unSoloNegocio, List<PedidoItem> items) {
        if (cobrarPedido <= 0) return 0;
        if (unSoloNegocio) return cobrarPedido;
        return subtotal(items);
    }

    private static long subtotal(List<PedidoItem> items) {
        long suma = 0;
        for (PedidoItem i : items) {
            if (i.getSubtotalItem() != null) {
                suma += i.getSubtotalItem();
            } else if (i.getPrecioUnitarioMomento() != null && i.getCantidad() != null) {
                suma += (long) i.getPrecioUnitarioMomento() * i.getCantidad();
            }
        }
        return Math.max(0, suma);
    }

    private static ProductoAviso producto(PedidoItem i) {
        String nombre = i.getProducto() == null ? null : i.getProducto().getNombreProducto();
        return new ProductoAviso(nombre == null || nombre.isBlank() ? "Producto" : nombre.trim(),
            i.getCantidad() == null ? 1 : i.getCantidad());
    }

    /** Teléfono del negocio: el de la bodega del pedido si es de ese negocio, si no el de la empresa. */
    private static String telefono(Empresa e, Pedido p) {
        Bodega b = p.getBodega();
        boolean bodegaDelNegocio = p.getEmpresa() != null && p.getEmpresa().getId() != null
            && p.getEmpresa().getId().equals(e.getId());
        if (bodegaDelNegocio && b != null && b.getTelefono() != null && !b.getTelefono().isBlank()) {
            return b.getTelefono().trim();
        }
        String t = e.getTelefonoEmpresa();
        return t == null || t.isBlank() ? null : t.trim();
    }

    private static String nombre(Empresa e) {
        String comercial = e.getNombreComercial();
        return comercial != null && !comercial.isBlank() ? comercial.trim() : e.getNombreEmpresa();
    }

    private static final class Acumulado {
        private final Empresa empresa;
        private final String telefono;
        private final List<PedidoAviso> pedidos = new ArrayList<>();

        Acumulado(Empresa empresa, String telefono) {
            this.empresa = empresa;
            this.telefono = telefono;
        }

        AvisoNegocio aviso() {
            return new AvisoNegocio(empresa.getId(), nombre(empresa), telefono, List.copyOf(pedidos));
        }
    }
}
