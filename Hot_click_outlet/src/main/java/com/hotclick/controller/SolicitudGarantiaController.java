package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Pedido;
import com.hotclick.model.SolicitudGarantia;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudGarantiaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.garantia.GarantiaPlazo;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/garantias/solicitudes")
public class SolicitudGarantiaController {

    @Autowired private SolicitudGarantiaRepository solicitudRepo;
    @Autowired private UsuarioRepository usuarioRepo;
    @Autowired private ProductoRepository productoRepo;
    @Autowired private PedidoRepository pedidoRepo;
    @Autowired private CompanyScope companyScope;

    @Autowired private TelegramNotificacionClienteService telegramNotificacion;

    private static final Logger log = LoggerFactory.getLogger(SolicitudGarantiaController.class);

    static final String MSG_PEDIDO_NO_ENCONTRADO = "Pedido no encontrado";

    /** Tope de los textos que el cliente manda (descripción) y el negocio (nota). */
    static final int MAX_CARACTERES_TEXTO = 2000;

    /** Estados que el negocio puede poner; el frontend usa la misma lista. */
    static final Set<String> ESTADOS_VALIDOS = Set.of("PENDIENTE", "EN_REVISION", "APROBADA", "RECHAZADA", "RESUELTA");

    /** Días de garantía desde la entrega (decisión de producto; el frontend usa el mismo valor). */
    @Value("${hotclick.garantia.dias:" + GarantiaPlazo.DIAS_GARANTIA_DEFAULT + "}")
    private int diasGarantia = GarantiaPlazo.DIAS_GARANTIA_DEFAULT;

    /**
     * Cliente: crea una solicitud de garantía sobre un producto que compró.
     * Transaccional con bloqueo de la fila del producto: cierra el doble toque (dos peticiones
     * simultáneas que pasan la validación y crean duplicados), mismo patrón que OcasionService.
     */
    @Transactional
    @com.hotclick.security.PermiteLector // acción personal / de comprador
    @PostMapping
    public ResponseEntity<ResponseDTO> crear(
            @RequestBody Map<String, Object> body,
            @AuthenticationPrincipal UserDetails userDetails) {

        if (userDetails == null)
            return ResponseEntity.status(401).body(ResponseDTO.error("No autenticado"));

        var usuarioOpt = usuarioRepo.findByCorreo(userDetails.getUsername());
        if (usuarioOpt.isEmpty())
            return ResponseEntity.status(404).body(ResponseDTO.error("Usuario no encontrado"));

        if (!(body.get("descripcion") instanceof String descripcionRaw) || descripcionRaw.isBlank())
            return ResponseEntity.badRequest().body(ResponseDTO.error("La descripción es requerida"));
        String descripcion = descripcionRaw.trim();
        if (descripcion.length() > MAX_CARACTERES_TEXTO)
            return ResponseEntity.badRequest().body(ResponseDTO.error(
                "La descripción no puede pasar de " + MAX_CARACTERES_TEXTO + " caracteres"));

        Object productoIdRaw = body.get("productoId");
        if (productoIdRaw == null)
            return ResponseEntity.badRequest().body(ResponseDTO.error("productoId requerido"));
        if (!(productoIdRaw instanceof Number productoNum))
            return ResponseEntity.badRequest().body(ResponseDTO.error("productoId inválido"));
        Long productoId = productoNum.longValue();

        // Bloqueo pesimista de la fila del producto: serializa el check-then-save de abajo
        // (sin unique en BD ni advisory locks — ambos fuera de alcance en este repo).
        var productoOpt = productoRepo.findByIdForUpdate(productoId);
        if (productoOpt.isEmpty())
            return ResponseEntity.badRequest().body(ResponseDTO.error("Producto no encontrado"));

        var solicitud = new SolicitudGarantia();
        solicitud.setUsuario(usuarioOpt.get());
        solicitud.setProducto(productoOpt.get());
        solicitud.setDescripcion(descripcion.trim());

        Long pedidoResueltoId = null;
        Object pedidoIdRaw = body.get("pedidoId");
        if (pedidoIdRaw != null) {
            if (!(pedidoIdRaw instanceof Number num))
                return ResponseEntity.badRequest().body(ResponseDTO.error("pedidoId inválido"));
            // El pedido tiene que ser del usuario y contener el producto; si no, el mismo 404 genérico.
            Pedido pedido = pedidoRepo.findByIdWithDetails(num.longValue())
                .filter(p -> esDelUsuario(p, usuarioOpt.get().getId()) && contieneProducto(p, productoId))
                .orElse(null);
            if (pedido == null)
                return ResponseEntity.status(404).body(ResponseDTO.error(MSG_PEDIDO_NO_ENCONTRADO));
            int plazo = GarantiaPlazo.plazoEfectivo(productoOpt.get().getGarantiaDias(), diasGarantia);
            if (GarantiaPlazo.vencido(pedido, LocalDate.now(Constants.ZONA_CR), plazo))
                return ResponseEntity.badRequest().body(ResponseDTO.error(
                    "El plazo de garantía de " + plazo + " días desde la entrega ya venció"));
            solicitud.setPedido(pedido);
            pedidoResueltoId = pedido.getId();
        }

        // Doble toque: si ya hay una abierta (PENDIENTE o EN_REVISION) del mismo producto y pedido, no se guarda ni se avisa.
        // Con la fila del producto bloqueada, la segunda petición concurrente espera el commit de la
        // primera y aquí ya ve la solicitud recién creada.
        if (solicitudRepo.existeAbierta(usuarioOpt.get().getId(), productoId, pedidoResueltoId))
            return ResponseEntity.badRequest().body(ResponseDTO.error(
                "Ya tienes una solicitud abierta para este producto"));

        solicitudRepo.save(solicitud);
        avisarNegocio(solicitud);
        return ResponseEntity.ok(ResponseDTO.success("Solicitud de garantía enviada", null));
    }

    /** S-025: el negocio dueño del producto recibe el aviso por Telegram (mismo canal que las ventas). Fail-safe. */
    private void avisarNegocio(SolicitudGarantia solicitud) {
        try {
            var producto = solicitud.getProducto();
            Long empresaId = producto.getEmpresa() != null ? producto.getEmpresa().getId() : null;
            if (empresaId == null) return;
            String numeroPedido = solicitud.getPedido() != null ? solicitud.getPedido().getNumeroPedido() : null;
            telegramNotificacion.notificarGarantiaSolicitada(empresaId, producto.getNombreProducto(), numeroPedido);
        } catch (RuntimeException e) {
            log.warn("[garantia] no se pudo avisar al negocio: {}", e.getClass().getSimpleName());
        }
    }

    private static boolean esDelUsuario(Pedido pedido, Long usuarioId) {
        return pedido.getUsuarioFinal() != null && usuarioId != null
            && usuarioId.equals(pedido.getUsuarioFinal().getId());
    }

    private static boolean contieneProducto(Pedido pedido, Long productoId) {
        return pedido.getItems() != null && pedido.getItems().stream()
            .anyMatch(i -> i.getProducto() != null && productoId.equals(i.getProducto().getId()));
    }

    /** Cliente: lista sus propias solicitudes */
    @GetMapping("/mis-solicitudes")
    public ResponseEntity<ResponseDTO> misSolicitudes(
            @AuthenticationPrincipal UserDetails userDetails) {

        if (userDetails == null)
            return ResponseEntity.status(401).body(ResponseDTO.error("No autenticado"));

        var usuarioOpt = usuarioRepo.findByCorreo(userDetails.getUsername());
        if (usuarioOpt.isEmpty())
            return ResponseEntity.status(404).body(ResponseDTO.error("Usuario no encontrado"));

        var lista = solicitudRepo.findByUsuarioIdActivas(usuarioOpt.get().getId());
        return ResponseEntity.ok(ResponseDTO.success("Solicitudes obtenidas", lista));
    }

    /** ADMIN: todas. Vendedor: solo las de productos de su negocio (sin negocio → 403). */
    @GetMapping
    public ResponseEntity<ResponseDTO> listarTodas() {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        var lista = empresaId == null // tenant-global-ok: requireEmpresaIdOrAdmin, null solo ADMIN
            ? solicitudRepo.findAllActivas()
            : solicitudRepo.findActivasByEmpresaId(empresaId);
        return ResponseEntity.ok(ResponseDTO.success("Solicitudes obtenidas", lista));
    }

    /** Cambia estado y agrega nota; solo sobre solicitudes de productos del propio negocio (ADMIN: todas). */
    @PutMapping("/{id}/estado")
    public ResponseEntity<ResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {

        var opt = solicitudRepo.findById(id);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        companyScope.assertCanAccessNullable(solicitudRepo.findEmpresaIdDeSolicitud(id));
        SolicitudGarantia s = opt.get();
        String estado = body.get("estado");
        String notas  = body.get("notasAdmin");
        if (estado != null && !estado.isBlank()) {
            if (!ESTADOS_VALIDOS.contains(estado))
                return ResponseEntity.badRequest().body(ResponseDTO.error("Estado de garantía inválido"));
            s.setEstado(estado);
        }
        if (notas  != null) {
            String notasTrim = notas.trim();
            if (notasTrim.length() > MAX_CARACTERES_TEXTO)
                return ResponseEntity.badRequest().body(ResponseDTO.error(
                    "La nota no puede pasar de " + MAX_CARACTERES_TEXTO + " caracteres"));
            s.setNotasAdmin(notasTrim.isEmpty() ? null : notasTrim);
        }
        solicitudRepo.save(s);
        return ResponseEntity.ok(ResponseDTO.success("Solicitud actualizada", s));
    }
}
