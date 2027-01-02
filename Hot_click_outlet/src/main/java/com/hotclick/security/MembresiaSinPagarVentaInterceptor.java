package com.hotclick.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.suscripcion.MembresiaPlan;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.Set;

/**
 * H-37 (opción B, decisión del dueño 2026-12-11): un negocio aprobado que todavía no pagó la membresía
 * ({@code estado_plan = REQUIERE_MEMBRESIA}) puede preparar la tienda (productos, bodegas, datos) pero no vender.
 * Bloquea solo las rutas que registran una venta del negocio: abrir caja, venta y QR del POS, pedido y venta
 * manuales. Responde 403 {@code MEMBRESIA_INACTIVA}. Un negocio con membresía confirmada no se ve afectado.
 */
@Component
public class MembresiaSinPagarVentaInterceptor implements HandlerInterceptor {

    static final String CODIGO = "MEMBRESIA_INACTIVA";
    static final String CODIGO_SUSPENDIDO = "NEGOCIO_SUSPENDIDO_FACTURA";
    static final String MSG_SUSPENDIDO = "Tu caja y tus ventas están en pausa por un pago pendiente de recargo de factura. "
        + "Entrá a «Facturas de pedidos» en Mi dinero, pagá el enlace y se reactivan solas.";
    static final String MSG = "Activa tu membresía para vender. Ve a «Tu plan» para pagarla.";

    /** Método + ruta exacta de las ventas del negocio (también registradas en WebMvcConfig). */
    static final Set<String> VENTAS = Set.of(
        "POST /api/pos/caja/abrir", "POST /api/pos/venta", "POST /api/pos/qr",
        "POST /api/pedidos", "POST /api/pedidos/manual", "POST /api/ventas");

    /** Rutas para registrar el interceptor (sin método). */
    public static String[] rutas() {
        return VENTAS.stream().map(v -> v.substring(v.indexOf(' ') + 1)).distinct().toArray(String[]::new);
    }

    private final CompanyScope companyScope;
    private final EmpresaRepository empresaRepository;
    private final ObjectMapper objectMapper;

    public MembresiaSinPagarVentaInterceptor(CompanyScope companyScope, EmpresaRepository empresaRepository,
                                             ObjectMapper objectMapper) {
        this.companyScope = companyScope;
        this.empresaRepository = empresaRepository;
        this.objectMapper = objectMapper;
    }

    static boolean esVenta(String metodo, String ruta) {
        String r = ruta == null ? "" : ruta;
        if (r.length() > 1 && r.endsWith("/")) r = r.substring(0, r.length() - 1);
        return VENTAS.contains(metodo + " " + r);
    }

    @Override
    public boolean preHandle(@NonNull HttpServletRequest req, @NonNull HttpServletResponse res, @NonNull Object handler)
            throws Exception {
        // Misma ruta canónica que usa Spring para enrutar (mismo criterio que SoloPropietarioNegocioInterceptor).
        String ruta = RutaCanonica.de(req.getRequestURI(), req.getContextPath());
        if (ruta == null) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        if (!esVenta(req.getMethod(), ruta)) return true;
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return true;
        String estadoPlan = empresaRepository.findEstadoPlanById(empresaId).orElse(null);
        boolean sinMembresia = MembresiaPlan.sinConfirmar(estadoPlan);
        // V299: suspendido por un recargo de factura sin pagar. Solo bloquea ventas; el panel sigue disponible.
        boolean suspendido = !sinMembresia && Boolean.TRUE.equals(empresaRepository.findSuspendidoFacturaById(empresaId).orElse(false));
        if (!sinMembresia && !suspendido) return true;
        res.setStatus(HttpServletResponse.SC_FORBIDDEN);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(res.getWriter(), sinMembresia
            ? ResponseDTO.error(MSG, Map.of("codigo", CODIGO))
            : ResponseDTO.error(MSG_SUSPENDIDO, Map.of("codigo", CODIGO_SUSPENDIDO)));
        return false;
    }
}
