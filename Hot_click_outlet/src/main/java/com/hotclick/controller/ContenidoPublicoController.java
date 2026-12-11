package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.contenido.ContenidoPublicoVista;
import com.hotclick.model.Empresa;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.security.IpParaLlave;
import com.hotclick.security.RateLimiter;
import com.hotclick.security.SlugTenantInterceptor;
import com.hotclick.service.contenido.ContenidoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lectura pública del contenido: solo PUBLICADO y de tiendas visibles (activas, públicas, no de prueba, no pausadas).
 * Nunca devuelve borradores, rechazados ni en revisión. Apagado ({@code hotclick.contenido.enabled}) responde 404.
 */
@RestController
public class ContenidoPublicoController {

    /** Una vista por IP y contenido cada hora. */
    private static final int VISTAS_POR_VENTANA = 1;
    private static final int VENTANA_SEGUNDOS = 3600;

    private final ContenidoService service;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public ContenidoPublicoController(ContenidoService service, RateLimiter rateLimiter, ClientIpResolver clientIpResolver) {
        this.service = service;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    /** {@code tipo}: DETRAS, CONSEJO, USO o HISTORIA. {@code grupo}: categoría del negocio (por ejemplo "Ropa"). */
    @GetMapping("/api/public/contenido")
    public ResponseEntity<ResponseDTO> listar(@RequestParam(required = false) String tipo,
                                              @RequestParam(required = false) String grupo,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "12") int size) {
        return ResponseEntity.ok(ResponseDTO.success("Contenido", pagina(service.publicos(tipo, grupo, page, size))));
    }

    /** Detalle. Suma una vista, con límite por IP. */
    @GetMapping("/api/public/contenido/{id}")
    public ResponseEntity<ResponseDTO> detalle(@PathVariable Long id, HttpServletRequest request) {
        ContenidoPublicoVista v = service.publico(id);
        String ip = clientIpResolver.resolve(request);
        if (rateLimiter.tryAcquire("contenido:vista:" + id + ":" + IpParaLlave.clave(ip), VISTAS_POR_VENTANA, VENTANA_SEGUNDOS)) {
            service.sumarVista(id);
        }
        return ResponseEntity.ok(ResponseDTO.success("Contenido", v));
    }

    /** Contenido de una tienda. El {@code SlugTenantInterceptor} ya validó que la tienda es visible. */
    @GetMapping("/api/tienda/{slug}/contenido")
    public ResponseEntity<ResponseDTO> deTienda(@PathVariable String slug, HttpServletRequest request,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "12") int size) {
        Empresa empresa = (Empresa) request.getAttribute(SlugTenantInterceptor.ATTR_EMPRESA);
        if (empresa == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(ResponseDTO.success("Contenido", pagina(service.publicosDeTienda(empresa.getId(), page, size))));
    }

    private static Map<String, Object> pagina(Page<ContenidoPublicoVista> p) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", p.getContent());
        data.put("total", p.getTotalElements());
        data.put("page", p.getNumber());
        data.put("totalPages", p.getTotalPages());
        return data;
    }
}
