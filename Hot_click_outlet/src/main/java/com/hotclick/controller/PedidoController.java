package com.hotclick.controller;

import com.hotclick.controller.pedido.PedidoAccessGuard;
import com.hotclick.controller.pedido.PedidoTenantResponder;
import com.hotclick.dto.CrearPedidoRequest;
import com.hotclick.dto.ManualPedidoDTO;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.DespachoPaqueteService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.PedidoService;
import com.hotclick.service.pedido.PedidoManualFactory;
import com.hotclick.service.pedido.PedidoPagoManualService;
import com.hotclick.service.telegram.TelegramTexto;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;

import static com.hotclick.service.pedido.PedidoManualFactory.MSG_CLIENTE;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/pedidos")
public class PedidoController {

    private static final Logger log = LoggerFactory.getLogger(PedidoController.class);

    @Autowired private PedidoService pedidoService;
    @Autowired private NotificacionEmailService notificacionEmailService;
    @Autowired private CompanyScope companyScope;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private InputSanitizer sanitizer;
    @Autowired private PedidoAccessGuard pedidoAccessGuard;
    @Autowired private com.hotclick.security.PropietarioGuard propietarioGuard;
    @Autowired private PedidoTenantResponder pedidoTenantResponder;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdminRegistroService;
    @Autowired private DespachoPaqueteService despachoPaqueteService;
    @Autowired private com.hotclick.security.RateLimiter rateLimiter;
    @Autowired private com.hotclick.repository.PedidoRepository pedidoRepository;

    @PostMapping("/manual")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> crearPedidoManual(@Valid @RequestBody ManualPedidoDTO dto) {
        // P7-02: el cliente no elige ENTREGADO u otros estados finales.
        if (dto.getEstadoPedido() != null
                && !com.hotclick.service.pedido.PedidoManualFactory.ESTADOS_INICIALES.contains(dto.getEstadoPedido())) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Estado inicial no permitido para un pedido manual."));
        }
        // P7-02: vendedor sin negocio → 403 (null solo para ADMIN de plataforma).
        companyScope.requireEmpresaIdOrAdmin();
        // P-07: todo pedido creado por /manual es MANUAL; se ignora el origen del request (el front no lo manda
        // y caía en ONLINE, así ENTREGADO no descontaba stock).
        dto.setOrigen(com.hotclick.model.OrigenPedido.MANUAL.codigo());
        Empresa empresa = empresaDelScope();
        try {
            Pedido nuevo = pedidoService.crearPedidoManual(dto, empresa);
            return ResponseEntity.ok(ResponseDTO.success(com.hotclick.service.pedido.PedidoManualEntregaStockService.mensajeConAvisos("Pedido creado", nuevo), nuevo));
        } catch (com.hotclick.exception.RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se pudo crear el pedido."));
        }
    }

    // Restringido a ADMIN/EMPRENDEDOR: el storefront público crea pedidos vía
    // /api/tienda/{slug}/pedido y /api/qr/{token}/pedido, no por acá. Este endpoint
    // quedaba abierto a cualquier usuario autenticado y aceptaba precios/empresa
    // arbitrarios del cliente — ver recalcularDesdeCatalogo().
    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> crearPedido(@Valid @RequestBody CrearPedidoRequest solicitud) {
        if (solicitud.items() != null && solicitud.items().size() > PaymentCheckoutRequest.MAX_ITEMS) {
            // Antes de cualquier lectura a BD (empresaDelScope / catálogo): acota el trabajo por request.
            return ResponseEntity.badRequest()
                .body(ResponseDTO.error("El pedido no puede tener más de " + PaymentCheckoutRequest.MAX_ITEMS + " productos distintos"));
        }
        // Las gift cards se retiraron: este endpoint ya no admite ese método de pago.
        if ("GIFT_CARD".equalsIgnoreCase(solicitud.metodoPago())) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Las gift cards ya no están disponibles."));
        }
        // Fail-closed, fuera del try: sin negocio → 403 (EmpresaRequeridaException); no caer al catálogo global.
        Empresa empresa = empresaDelScope();
        try {
            Pedido pedido = pedidoDesde(solicitud, empresa);
            recalcularDesdeCatalogo(pedido);
            Pedido nuevo = pedidoService.crearPedido(pedido);
            return ResponseEntity.ok(ResponseDTO.success(com.hotclick.service.pedido.PedidoManualEntregaStockService.mensajeConAvisos("Pedido creado", nuevo), nuevo));
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(e.getMessage()));
        } catch (ArithmeticException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Total del pedido fuera de rango"));
        } catch (DataAccessException e) {
            // El mensaje de la base trae la fila rechazada (nombre, teléfono, dirección): al log va saneado.
            log.warn("No se pudo crear el pedido: {}", e.getClass().getSimpleName(), TelegramTexto.paraLog(e));
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se pudo crear el pedido."));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /** Arma un pedido nuevo solo con lo que la persona captura; el cliente y la bodega deben ser del negocio. */
    private Pedido pedidoDesde(CrearPedidoRequest solicitud, Empresa empresa) {
        Long empresaId = empresa != null ? empresa.getId() : null; // null solo ADMIN de plataforma
        Pedido pedido = new Pedido();
        pedido.setEmpresa(empresa);
        pedido.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        // El origen lo decide el servidor (igual que /manual): un panel no puede declarar POS/ONLINE.
        pedido.setOrigen(com.hotclick.model.OrigenPedido.MANUAL.codigo());
        pedido.setMetodoPago(solicitud.metodoPago());
        pedido.setMetodoEnvio(solicitud.metodoEnvio());
        pedido.setCostoEnvio(solicitud.costoEnvio() != null ? solicitud.costoEnvio() : 0);
        pedido.setNotas(solicitud.notas());
        pedido.setClienteNombre(solicitud.clienteNombre());
        pedido.setDireccionEntrega(solicitud.direccionEntrega());
        pedido.setFechaEntregaEstimada(solicitud.fechaEntregaEstimada());
        Usuario cliente = clienteDelNegocio(solicitud.usuarioFinal(), empresaId);
        pedido.setUsuarioFinal(cliente);
        pedido.setClienteTel(cliente != null ? pedidoRepository.telefonoClienteVisible(cliente, empresaId) : null);
        if (solicitud.clienteTel() != null) pedido.setClienteTel(solicitud.clienteTel());
        pedido.setBodega(bodegaDelNegocio(solicitud.bodega(), empresaId));
        if (solicitud.items() != null) {
            for (CrearPedidoRequest.Item linea : solicitud.items()) {
                PedidoItem item = new PedidoItem();
                if (linea.producto() != null) {
                    Producto referencia = new Producto();
                    referencia.setId(linea.producto().id());
                    item.setProducto(referencia);
                }
                item.setCantidad(linea.cantidad());
                pedido.getItems().add(item);
            }
        }
        return pedido;
    }

    /** Sin id se deja nulo (la base lo exige); con id, mismo criterio y mensaje que /manual. */
    private Usuario clienteDelNegocio(CrearPedidoRequest.Referencia ref, Long empresaId) {
        if (ref == null || ref.id() == null) return null;
        // tenant-global-ok: empresaId null solo ADMIN de plataforma
        Optional<Usuario> cliente = usuarioRepository.findById(ref.id())
            .filter(u -> empresaId == null || usuarioRepository.esClienteDeEmpresa(u.getId(), empresaId));
        return cliente.orElseThrow(() -> new RecursoNoEncontradoException(MSG_CLIENTE));
    }

    private Bodega bodegaDelNegocio(CrearPedidoRequest.Referencia ref, Long empresaId) {
        if (ref == null || ref.id() == null) return null;
        // tenant-global-ok: empresaId null solo ADMIN de plataforma
        Optional<Bodega> bodega = bodegaRepository.findById(ref.id())
            .filter(b -> empresaId == null || empresaId.equals(b.getEmpresaId()));
        return bodega.orElseThrow(() -> new RecursoNoEncontradoException("Bodega no encontrada"));
    }

    /**
     * Recalcula precios/totales desde el catálogo real: el cliente nunca decide
     * cuánto vale un producto, aunque su rol tenga permiso para crear el pedido.
     */
    private void recalcularDesdeCatalogo(Pedido pedido) {
        java.util.List<PedidoItem> items = pedido.getItems();
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("El pedido debe tener al menos un producto");
        }
        int subtotal = 0;
        int costoTotalProductos = 0;
        // null solo para ADMIN de plataforma (pedido sin negocio): catálogo global, mismo criterio que empresaDelScope().
        Long empresaId = pedido.getEmpresa() != null ? pedido.getEmpresa().getId() : null;
        for (PedidoItem item : items) {
            if (item.getProducto() == null || item.getProducto().getId() == null) {
                throw new IllegalArgumentException("Cada item debe indicar un producto válido");
            }
            Long productoId = item.getProducto().getId();
            // IDOR: un producto de otro negocio es «no encontrado» (no se filtra su costo ni se toca su stock).
            // tenant-global-ok: empresaId null solo ADMIN de plataforma
            Optional<Producto> encontrado = empresaId != null
                ? productoRepository.findByIdAndEmpresaId(productoId, empresaId)
                : productoRepository.findById(productoId);
            Producto producto = encontrado.orElseThrow(() -> RecursoNoEncontradoException.conDetalle("Producto no encontrado", "productoId=" + item.getProducto().getId()));
            Bodega bodegaProducto = producto.getBodega();
            if (bodegaProducto != null) {
                Bodega bodegaPedido = pedido.getBodega();
                if (bodegaPedido == null || bodegaPedido.getId() == null) {
                    pedido.setBodega(bodegaProducto);
                } else if (bodegaProducto.getId() != null && !bodegaPedido.getId().equals(bodegaProducto.getId())) {
                    throw new IllegalArgumentException("El producto no pertenece a la bodega del pedido");
                }
            }
            Integer cantidadRaw = item.getCantidad();
            if (cantidadRaw == null || cantidadRaw < 1) {
                throw new IllegalArgumentException("La cantidad debe ser al menos 1");
            }
            if (cantidadRaw > CrearPedidoRequest.MAX_CANTIDAD) {
                throw new IllegalArgumentException("La cantidad es demasiado alta");
            }
            int cantidad = cantidadRaw;
            int precio = producto.getPrecioVenta()  != null ? producto.getPrecioVenta()  : 0;
            int costo  = producto.getPrecioCompra() != null ? producto.getPrecioCompra() : 0;

            item.setId(null); // el body no puede reutilizar/actualizar un PedidoItem existente
            item.setPedido(pedido);
            item.setProducto(producto);
            item.setCantidad(cantidad);
            item.setPrecioUnitarioMomento(precio);
            item.setCostoUnitarioMomento(costo);
            item.setDescuentoAplicado(0);
            item.setSubtotalItem(Math.multiplyExact(precio, cantidad));
            item.setUtilidadItem(Math.multiplyExact(Math.subtractExact(precio, costo), cantidad));
            item.setEstado(Constants.ESTADO_ACTIVO);

            subtotal             = Math.addExact(subtotal, Math.multiplyExact(precio, cantidad));
            costoTotalProductos  = Math.addExact(costoTotalProductos, Math.multiplyExact(costo, cantidad));
        }
        int envio = pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0;
        if (envio < 0) {
            throw new IllegalArgumentException("El costo de envío no puede ser negativo");
        }
        if (envio > CrearPedidoRequest.MAX_COSTO_ENVIO) {
            throw new IllegalArgumentException("El costo de envío es demasiado alto");
        }
        pedido.setSubtotal(subtotal);
        pedido.setCostoTotalProductos(costoTotalProductos);
        pedido.setUtilidadBruta(Math.subtractExact(subtotal, costoTotalProductos));
        pedido.setTotalPedido(Math.addExact(subtotal, envio));
    }

    // noRollbackFor: si el pedido no existe, buscarPorId lanza RecursoNoEncontradoException.
    // Sin esto, la excepción marca la transacción readOnly como rollback-only y, aunque el
    // catch devuelva 404, el commit falla con UnexpectedRollbackException → 500 en vez de 404.
    @Transactional(readOnly = true,
        noRollbackFor = com.hotclick.exception.RecursoNoEncontradoException.class)
    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> obtenerPedido(@PathVariable Long id, HttpServletRequest request) {
        try {
            Pedido pedido = pedidoService.buscarPorId(id);
            ResponseEntity<ResponseDTO> denied = pedidoAccessGuard.denyIfCannotView(pedido, request);
            if (denied != null) return denied;
            return ResponseEntity.ok(ResponseDTO.success("Pedido encontrado", pedido));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @Transactional(readOnly = true,
        noRollbackFor = com.hotclick.exception.RecursoNoEncontradoException.class)
    @GetMapping("/{id}/compra")
    public ResponseEntity<ResponseDTO> paquetesDeLaCompra(@PathVariable Long id, HttpServletRequest request) {
        try {
            Pedido pedido = pedidoService.buscarPorId(id);
            ResponseEntity<ResponseDTO> denied = pedidoAccessGuard.denyIfCannotView(pedido, request);
            if (denied != null) return denied;
            List<Pedido> paquetes = pedidoAccessGuard.puedeVerCompraCompleta()
                ? pedidoService.paquetesDeLaCompra(pedido)
                : List.of(pedido);
            return ResponseEntity.ok(ResponseDTO.success("Paquetes de la compra", paquetes));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @GetMapping("/usuario/{usuarioId}")
    public ResponseEntity<ResponseDTO> pedidosPorUsuario(
            @PathVariable Long usuarioId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        Long userId = pedidoAccessGuard.extractUserId(request);
        if (!pedidoAccessGuard.isAdmin() && !userId.equals(usuarioId)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Acceso denegado"));
        }
        var pedidos = pedidoService.listarPorUsuario(usuarioId, PageRequest.of(page, size));
        return ResponseEntity.ok(ResponseDTO.success("Pedidos obtenidos", pedidos));
    }

    @PutMapping("/{id}/estado")
    public ResponseEntity<ResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        try {
            String estado = body.get("estado");
            if (estado == null || estado.isBlank()) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Estado requerido"));
            }
            String nota = sanitizer.cleanWithLimit(body.get("nota"), 500);
            String referenciaCruda = body.get("referencia");
            if (referenciaCruda != null && referenciaCruda.length() > PedidoPagoManualService.LARGO_MAXIMO_REFERENCIA) {
                return ResponseEntity.badRequest().body(ResponseDTO.error(PedidoPagoManualService.MENSAJE_REFERENCIA_LARGA));
            }
            String referencia = sanitizer.clean(referenciaCruda);
            return pedidoTenantResponder.conAcceso(id, "Estado actualizado",
                existente -> {
                    String anterior = existente.getEstadoPedido();
                    com.hotclick.service.pedido.PedidoEstadoMaquina.verificarCierreManualCorreos(
                        existente.getMetodoEnvio(),
                        com.hotclick.service.pedido.PedidoEstadoMaquina.normalizarActual(anterior),
                        estado.trim().toUpperCase(java.util.Locale.ROOT), existente.getNumeroGuia(),
                        pedidoAccessGuard.isAdmin());
                    Pedido resultado = pedidoService.cambiarEstado(existente.getId(), estado, nota, referencia);
                    // SEC-05: el cambio de estado queda auditado para cualquier rol, no solo ADMIN.
                    auditoriaAdminRegistroService.registrar("PEDIDO_CAMBIO_ESTADO", "PEDIDO",
                        existente.getId(), existente.getEmpresaId(),
                        "Estado " + anterior + " → " + resultado.getEstadoPedido());
                    return resultado;
                });
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /** S-041: el ADMIN confirma que recibió el efectivo de una contra entrega de Envío Normal ya entregada. */
    @PutMapping("/{id}/efectivo-recibido")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> efectivoRecibido(@PathVariable Long id) {
        try {
            Pedido p = pedidoService.confirmarEfectivoContraEntrega(id);
            auditoriaAdminRegistroService.registrar("PEDIDO_EFECTIVO_CONTRA_ENTREGA", "PEDIDO", p.getId(),
                p.getEmpresaId(), "Efectivo contra entrega confirmado");
            return ResponseEntity.ok(ResponseDTO.success("Efectivo confirmado y acreditado al negocio", p));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /** Vista «Despachar paquete»: solo el negocio dueño del paquete (o admin) ve la dirección del cliente. */
    @GetMapping("/{id}/despacho")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> despachoPaquete(@PathVariable Long id) {
        return pedidoTenantResponder.conAcceso(id, "Paquete a despachar",
            existente -> despachoPaqueteService.armar(existente.getId()));
    }

    @PutMapping("/{id}/guia")
    public ResponseEntity<ResponseDTO> asignarGuia(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        try {
            String guia = sanitizer.cleanWithLimit(body.get("numeroGuia"), 100);
            if (guia == null || guia.isBlank()) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Número de guía requerido"));
            }
            return pedidoTenantResponder.conAcceso(id, "Guía asignada y cliente notificado",
                existente -> {
                    Object resultado = pedidoService.asignarGuia(existente.getId(), guia);
                    auditoriaAdminRegistroService.registrarSiAdmin("PEDIDO_ASIGNAR_GUIA", "PEDIDO",
                        existente.getId(), existente.getEmpresaId(), "Guía asignada: " + guia);
                    return resultado;
                });
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PutMapping("/{id}/envio")
    public ResponseEntity<ResponseDTO> procesarEnvio(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        try {
            String guia = sanitizer.cleanWithLimit((String) body.get("guia"), 100);
            if (guia == null || guia.isBlank()) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Número de guía requerido"));
            }
            Integer costoEnvio = body.get("costoEnvio") != null
                ? ((Number) body.get("costoEnvio")).intValue() : null;
            return pedidoTenantResponder.conAcceso(id, "Envío procesado y cliente notificado",
                existente -> {
                    Object resultado = pedidoService.procesarEnvio(existente.getId(), guia, costoEnvio);
                    auditoriaAdminRegistroService.registrarSiAdmin("PEDIDO_PROCESAR_ENVIO", "PEDIDO",
                        existente.getId(), existente.getEmpresaId(),
                        "Envío procesado, guía: " + guia + (costoEnvio != null ? ", costo: " + costoEnvio : ""));
                    return resultado;
                });
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @GetMapping("/pendientes")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> listarPendientes() {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin(); // IDOR-06
        return ResponseEntity.ok(ResponseDTO.success("Pedidos pendientes",
            pedidoService.listarPendientes(empresaId)));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> listarTodos(@RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        try {
            if (page != null || size != null) {
                // Con page/size: página + total (content, totalElements...). Sin ellos: lista de siempre con tope.
                Long empresaId = companyScope.requireEmpresaIdOrAdmin();
                var pagina = pedidoService.paginaConDetalles(empresaId, page != null ? page : 0, size != null ? size : 20);
                return ResponseEntity.ok(ResponseDTO.success("Pedidos", pagina));
            }
            return ResponseEntity.ok(ResponseDTO.success("Pedidos", listarConDetalles()));
        } catch (com.hotclick.exception.TenantAccessDeniedException e) {
            throw e;
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PostMapping("/{id}/notificar")
    public ResponseEntity<ResponseDTO> notificarCliente(@PathVariable Long id) {
        return pedidoTenantResponder.conAcceso(id, "Email enviado al cliente", existente -> {
            // Tope por pedido: el aviso manual va a una persona que pudo no haber hecho el pedido.
            if (!rateLimiter.tryAcquire("pedido-notificar:" + existente.getId(), 3, 86400)) {
                throw new IllegalStateException("Ya enviaste 3 avisos de este pedido hoy. Probá de nuevo mañana.");
            }
            notificacionEmailService.enviarSeguimientoEstadoSync(existente, null);
            return null;
        });
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO> eliminarPedido(@PathVariable Long id) {
        return pedidoTenantResponder.conAcceso(id, "Pedido eliminado", existente -> {
            // QA R-001: borrar un pedido es irreversible; solo el propietario (o el ADMIN de plataforma, también en soporte), no el equipo.
            if (!propietarioGuard.puedeEditarNegocio(existente.getEmpresaId())) {
                throw new com.hotclick.exception.TenantAccessDeniedException(com.hotclick.security.PropietarioGuard.MSG);
            }
            pedidoService.eliminarPedido(existente.getId());
            return null;
        });
    }

    private Empresa empresaDelScope() {
        // 403 si no hay negocio; null SOLO para ADMIN de plataforma sin impersonar (catálogo global).
        Long eid = companyScope.requireEmpresaIdOrAdmin();
        if (eid == null) return null;
        // Fail-closed: id de scope sin fila Empresa → rechazo (nunca null, que degradaría al catálogo global).
        // tenant-global-ok: resuelve la entidad Empresa del scope
        return empresaRepository.findById(eid).orElseThrow(com.hotclick.exception.EmpresaRequeridaException::new);
    }

    private Object listarConDetalles() {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        // tenant-global-ok: empresaId de requireEmpresaIdOrAdmin: null solo ADMIN
        return empresaId != null
            ? pedidoService.listarTodosConDetallesByEmpresa(empresaId)
            : pedidoService.listarTodosConDetalles();
    }
}
