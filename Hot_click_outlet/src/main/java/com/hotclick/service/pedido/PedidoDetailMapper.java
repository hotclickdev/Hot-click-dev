package com.hotclick.service.pedido;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class PedidoDetailMapper {

    private static final Logger log = LoggerFactory.getLogger(PedidoDetailMapper.class);

    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private ObjectMapper objectMapper;

    public List<Map<String, Object>> listarResumenPaginado(int page, int size) {
        return listarResumenPaginadoPorEmpresa(page, size, null);
    }

    /** Resumen paginado (sin items): mismo patrón de dos pasos de {@link #paginaConDetalles}, clientes en una sola consulta. */
    public List<Map<String, Object>> listarResumenPaginadoPorEmpresa(int page, int size, Long empresaId) {
        var pageable = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, TOPE_LISTA_SIN_PAGINAR), Sort.by("fechaPedido").descending());
        // tenant-global-ok: VentaController pasa requireEmpresaIdOrAdmin; listarResumenPaginado(null) no tiene llamadores HTTP
        return cargarPedidosDePagina(empresaId, pageable).getContent().stream().map(p -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id",            p.getId());
                m.put("numeroPedido",  p.getNumeroPedido());
                m.put("fechaCreacion", p.getFechaPedido());
                m.put("estado",        p.getEstadoPedido());
                m.put("total",         p.getTotalPedido());
                m.put("metodoPago",    p.getMetodoPago());
                m.put("metodoEnvio",   p.getMetodoEnvio());
                m.put("origen",        p.getOrigen());
                m.put("costoEnvio",    p.getCostoEnvio());
                m.put("nombreCliente", nombreCliente(p));
                m.put("clienteCorreo", p.getUsuarioFinal() != null ? p.getUsuarioFinal().getCorreo() : "—");
                m.put("items", List.of());
                return m;
            }).toList();
    }

    public List<Map<String, Object>> listarTodosConDetallesByEmpresa(Long empresaId) {
        return cargarPagina(empresaId, PageRequest.of(0, TOPE_LISTA_SIN_PAGINAR)).getContent();
    }

    public List<Map<String, Object>> listarTodosConDetalles() {
        return cargarPagina(null, PageRequest.of(0, TOPE_LISTA_SIN_PAGINAR)).getContent();
    }

    /** Tope de la lista sin paginar (compatibilidad): los más recientes. */
    public static final int TOPE_LISTA_SIN_PAGINAR = 1000;
    /** Tope de tamaño de página. */
    public static final int MAX_PAGE_SIZE = 100;

    /**
     * Página de pedidos con detalle, más recientes primero. Dos pasos: ids paginados (con total) y luego un único
     * fetch join de esos ids; el orden de los ids se conserva. {@code empresaId == null} solo para ADMIN de plataforma.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public org.springframework.data.domain.Page<Map<String, Object>> paginaConDetalles(Long empresaId, int page, int size) {
        return cargarPagina(empresaId, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_PAGE_SIZE)));
    }

    /** Dos pasos compartidos: ids paginados (con total) y luego un único fetch join de esos ids; el orden de los ids se conserva. */
    private org.springframework.data.domain.Page<Pedido> cargarPedidosDePagina(Long empresaId, org.springframework.data.domain.Pageable pageable) {
        // tenant-global-ok: empresaId de requireEmpresaIdOrAdmin: null solo ADMIN
        var ids = empresaId != null
            ? pedidoRepository.findIdsByEmpresaIdRecientes(empresaId, pageable)
            : pedidoRepository.findIdsRecientes(pageable);
        if (ids.isEmpty()) return new org.springframework.data.domain.PageImpl<>(List.of(), pageable, ids.getTotalElements());
        Map<Long, Pedido> porId = new LinkedHashMap<>();
        for (Pedido p : pedidoRepository.findAllWithDetailsByIdIn(ids.getContent())) porId.put(p.getId(), p);
        var contenido = ids.getContent().stream().map(porId::get).filter(java.util.Objects::nonNull).toList();
        return new org.springframework.data.domain.PageImpl<>(contenido, pageable, ids.getTotalElements());
    }

    private org.springframework.data.domain.Page<Map<String, Object>> cargarPagina(Long empresaId, org.springframework.data.domain.Pageable pageable) {
        var page = cargarPedidosDePagina(empresaId, pageable);
        return new org.springframework.data.domain.PageImpl<>(
            page.getContent().stream().map(this::mapPedidoDetalle).toList(), pageable, page.getTotalElements());
    }

    static String nombreCliente(Pedido p) {
        String nombre = p.nombreComprador();
        return nombre != null ? nombre : "—";
    }

    static String telefonoCliente(Pedido p) {
        if (p.getClienteTel() != null && !p.getClienteTel().isBlank()) return p.getClienteTel();
        String tel = p.getUsuarioFinal() != null ? p.getUsuarioFinal().getTelefono() : null;
        return tel != null ? tel : "";
    }

    public Map<String, Object> mapPedidoDetalle(Pedido p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id",            p.getId());
        m.put("numeroPedido",  p.getNumeroPedido());
        m.put("fechaCreacion", p.getFechaPedido());
        m.put("estado",        p.getEstadoPedido());
        m.put("total",         p.getTotalPedido());
        m.put("metodoPago",    p.getMetodoPago());
        m.put("metodoEnvio",   p.getMetodoEnvio());
        m.put("origen",        p.getOrigen());
        m.put("costoEnvio",    p.getCostoEnvio());
        m.put("numeroGuia",    p.getNumeroGuia());
        m.put("notas",         p.getNotas());
        m.put("direccionEntrega", p.getDireccionEntrega());
        // MED-5: el negocio ve la zona que se cobró y el destino declarado.
        m.put("destinoProvincia", p.getDestinoProvincia());
        m.put("destinoCanton",    p.getDestinoCanton());
        m.put("envioZona",        p.getEnvioZona());
        m.put("envioMontoZona",   p.getEnvioMontoZona());
        try {
            String rawN = p.getNotificaciones();
            m.put("notificaciones", objectMapper.readValue(
                (rawN != null && !rawN.isBlank()) ? rawN : "[]",
                new TypeReference<List<Map<String, Object>>>() {}));
        } catch (Exception e) { log.warn("notificaciones parse error: {}", e.getMessage()); m.put("notificaciones", List.of()); }
        m.put("clienteId",     p.getUsuarioFinal() != null ? p.getUsuarioFinal().getId()       : null);
        // NP-18: invitado de la tienda propia: nombre y teléfono que escribió en el pedido (el listado ya es del negocio).
        m.put("nombreCliente", nombreCliente(p));
        m.put("clienteCorreo", p.getUsuarioFinal() != null ? p.getUsuarioFinal().getCorreo()   : "—");
        m.put("clienteTel",    telefonoCliente(p));
        List<Map<String, Object>> items = p.getItems().stream().map(i -> {
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("productoId",      i.getProducto() != null ? i.getProducto().getId() : null);
            im.put("nombreProducto",  i.getProducto() != null ? i.getProducto().getNombreProducto() : "—");
            im.put("imagenUrl",       i.getProducto() != null ? i.getProducto().getImagenPrincipalUrl() : null);
            im.put("categoriaId",     i.getProducto() != null && i.getProducto().getCategoria() != null ? i.getProducto().getCategoria().getId() : null);
            im.put("categoriaNombre", i.getProducto() != null && i.getProducto().getCategoria() != null ? i.getProducto().getCategoria().getNombreCategoria() : "—");
            im.put("cantidad",        i.getCantidad());
            im.put("precioUnitario",  i.getPrecioUnitarioMomento());
            return im;
        }).toList();
        m.put("items", items);
        return m;
    }
}
