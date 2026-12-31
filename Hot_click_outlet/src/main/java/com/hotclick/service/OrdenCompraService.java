package com.hotclick.service;

import com.hotclick.service.hacienda.MontoExacto;
import com.hotclick.dto.OrdenCompraDTO;
import com.hotclick.dto.OrdenCompraRespuestaDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.OrdenCompra;
import com.hotclick.model.OrdenCompraItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Proveedor;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.OrdenCompraRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.ProveedorRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.utils.Constants;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class OrdenCompraService {

    // Mismo texto para lo ajeno y lo inexistente: la respuesta no confirma que el id exista.
    private static final String ORDEN_NO_ENCONTRADA = "Orden no encontrada";
    private static final String PROVEEDOR_NO_ENCONTRADO = "Proveedor no encontrado";
    private static final String PRODUCTO_NO_ENCONTRADO = "Producto no encontrado";

    @Autowired private OrdenCompraRepository ordenCompraRepository;
    @Autowired private ProveedorRepository proveedorRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private StockService stockService;
    @Autowired private CompanyScope companyScope;

    public List<OrdenCompra> listarDeEmpresa(Long empresaId) {
        return ordenCompraRepository.findByEmpresaIdConDetalles(empresaId);
    }

    /** La orden, solo si la sesión puede verla; la de otro negocio responde como inexistente. */
    public OrdenCompra buscarConDetalles(Long id) {
        return exigirAcceso(ordenCompraRepository.findByIdConDetalles(id)
            .orElseThrow(() -> new RecursoNoEncontradoException(ORDEN_NO_ENCONTRADA)));
    }

    /** Lista ya armada como DTO (la consulta trae items, producto, proveedor y usuario con JOIN FETCH). */
    public List<OrdenCompraRespuestaDTO> listarRespuestaDeEmpresa(Long empresaId) {
        return listarDeEmpresa(empresaId).stream().map(OrdenCompraRespuestaDTO::from).toList();
    }

    /**
     * Crea la orden y devuelve el DTO armado dentro de la transacción: así la respuesta no depende de
     * relaciones LAZY (antes: guardaba y aun así respondía 500 → riesgo de que el cliente reintentara).
     */
    @Transactional
    public OrdenCompraRespuestaDTO crearRespuesta(OrdenCompraDTO dto, Long empresaId, Long userId) {
        return OrdenCompraRespuestaDTO.from(crear(dto, empresaId, userId));
    }

    @Transactional
    public OrdenCompraRespuestaDTO recibirRespuesta(Long id, List<Map<String, Object>> itemsBody, String correo) {
        return OrdenCompraRespuestaDTO.from(recibir(id, itemsBody, correo));
    }

    @Transactional
    public OrdenCompraRespuestaDTO cancelarRespuesta(Long id) {
        return OrdenCompraRespuestaDTO.from(cancelar(id));
    }

    @Transactional
    public OrdenCompra crear(OrdenCompraDTO dto, Long empresaId, Long userId) {
        OrdenCompra orden = new OrdenCompra();
        orden.setNumeroOrden(Constants.generarNumeroPedido("OC-"));
        orden.setFechaOrden(LocalDateTime.now(Constants.ZONA_CR));
        orden.setEstado("PENDIENTE");
        empresaRepository.findById(empresaId).ifPresent(orden::setEmpresa);
        usuarioRepository.findById(userId).ifPresent(orden::setUsuario);
        if (dto.getProveedorId() != null) {
            orden.setProveedor(proveedorRepository.findByIdAndEmpresa_Id(dto.getProveedorId(), empresaId)
                .orElseThrow(() -> new RecursoNoEncontradoException(PROVEEDOR_NO_ENCONTRADO)));
        }
        if (dto.getNotas() != null) orden.setNotas(dto.getNotas());
        orden.setTotal(agregarItems(orden, dto.getItems(), empresaId));
        OrdenCompra saved = ordenCompraRepository.save(orden);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    @Transactional
    public OrdenCompra recibir(Long id, List<Map<String, Object>> itemsBody, String correo) {
        OrdenCompra orden = buscarConDetalles(id);
        if ("RECIBIDA".equals(orden.getEstado()) || "CANCELADA".equals(orden.getEstado())) {
            throw new IllegalStateException("La orden ya está " + orden.getEstado().toLowerCase(Locale.ROOT));
        }
        exigirMismoNegocio(orden);
        aplicarRecepcion(orden, itemsBody, correo);
        boolean todoRecibido = orden.getItems().stream()
            .allMatch(i -> i.getCantidadRecibida() >= i.getCantidad());
        orden.setEstado(todoRecibido ? "RECIBIDA" : "PARCIAL");
        if (todoRecibido) orden.setFechaRecepcion(LocalDateTime.now(Constants.ZONA_CR));
        return ordenCompraRepository.save(orden);
    }

    @Transactional
    public OrdenCompra cancelar(Long id) {
        OrdenCompra orden = exigirAcceso(ordenCompraRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException(ORDEN_NO_ENCONTRADA)));
        if ("RECIBIDA".equals(orden.getEstado())) {
            throw new IllegalStateException("No se puede cancelar una orden ya recibida");
        }
        orden.setEstado("CANCELADA");
        return ordenCompraRepository.save(orden);
    }

    private OrdenCompra exigirAcceso(OrdenCompra orden) {
        try {
            companyScope.assertCanAccessNullable(orden.getEmpresa() != null ? orden.getEmpresa().getId() : null);
        } catch (TenantAccessDeniedException e) {
            throw new RecursoNoEncontradoException(ORDEN_NO_ENCONTRADA);
        }
        return orden;
    }

    /**
     * Antes de mover stock: proveedor y productos deben ser del negocio de la orden, también si la recibe el
     * ADMIN. Una orden sin negocio solo la alcanza el ADMIN y sigue como antes.
     */
    private void exigirMismoNegocio(OrdenCompra orden) {
        if (orden.getEmpresa() == null) return;
        Long empresaId = orden.getEmpresa().getId();
        Proveedor proveedor = orden.getProveedor();
        if (proveedor != null
                && (proveedor.getEmpresa() == null || !empresaId.equals(proveedor.getEmpresa().getId()))) {
            throw new RecursoNoEncontradoException(PROVEEDOR_NO_ENCONTRADO);
        }
        if (orden.getItems().stream().anyMatch(i -> !empresaId.equals(i.getProducto().getEmpresaId()))) {
            throw new RecursoNoEncontradoException(PRODUCTO_NO_ENCONTRADO);
        }
    }

    /** Los productos de todas las líneas en una sola consulta; nulo, inexistente o ajeno dan el mismo 404. */
    private int agregarItems(OrdenCompra orden, List<OrdenCompraDTO.Item> items, Long empresaId) {
        List<Long> productoIds = items.stream()
            .map(OrdenCompraDTO.Item::getProductoId)
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        Map<Long, Producto> productos = productoIds.isEmpty() ? Map.of()
            : productoRepository.findAllById(productoIds).stream()
                .filter(p -> empresaId.equals(p.getEmpresaId()))
                .collect(Collectors.toMap(Producto::getId, p -> p));
        int total = 0;
        for (OrdenCompraDTO.Item itemDto : items) {
            Producto producto = itemDto.getProductoId() == null ? null : productos.get(itemDto.getProductoId());
            if (producto == null) {
                throw new RecursoNoEncontradoException(PRODUCTO_NO_ENCONTRADO);
            }
            int cant = itemDto.getCantidad() != null ? itemDto.getCantidad() : 1;
            int precio = itemDto.getPrecioUnitario() != null ? itemDto.getPrecioUnitario() : 0;
            if (cant < 1 || precio < 0) {
                throw new IllegalArgumentException("La cantidad debe ser al menos 1 y el precio no puede ser negativo.");
            }
            OrdenCompraItem item = new OrdenCompraItem();
            item.setOrden(orden);
            item.setProducto(producto);
            item.setCantidad(cant);
            item.setPrecioUnitario(precio);
            item.setCantidadRecibida(0);
            orden.getItems().add(item);
            total = MontoExacto.aInt(total + (long) cant * precio);
        }
        return total;
    }

    private void aplicarRecepcion(OrdenCompra orden, List<Map<String, Object>> itemsBody, String correo) {
        Map<Long, Producto> productosPorId = bloquearProductos(orden, itemsBody);
        for (Map<String, Object> itemMap : itemsBody) {
            Long itemId = Long.parseLong(itemMap.get("itemId").toString());
            int recibido = Integer.parseInt(itemMap.get("cantidadRecibida").toString());
            OrdenCompraItem item = orden.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElse(null);
            if (item == null || recibido <= 0) continue;
            int delta = Math.min(recibido, item.getCantidad() - item.getCantidadRecibida());
            if (delta <= 0) continue;
            item.setCantidadRecibida(item.getCantidadRecibida() + delta);
            Producto producto = productosPorId.get(item.getProducto().getId());
            if (producto == null) {
                throw new RecursoNoEncontradoException("Producto", item.getProducto().getId());
            }
            stockService.ajustarEntrada(producto.getId(), delta,
                "Recepción OC " + orden.getNumeroOrden(), correo);
        }
    }

    private Map<Long, Producto> bloquearProductos(OrdenCompra orden, List<Map<String, Object>> itemsBody) {
        List<Long> productoIds = itemsBody.stream()
            .map(m -> productoIdDeItem(orden, Long.parseLong(m.get("itemId").toString())))
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toList());
        if (productoIds.isEmpty()) return Map.of();
        return productoRepository.findAllByIdsForUpdate(productoIds).stream()
            .collect(Collectors.toMap(Producto::getId, p -> p));
    }

    private Long productoIdDeItem(OrdenCompra orden, Long itemId) {
        return orden.getItems().stream()
            .filter(i -> i.getId().equals(itemId))
            .findFirst()
            .map(i -> i.getProducto().getId())
            .orElse(null);
    }
}
