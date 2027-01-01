package com.hotclick.config;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.ImagenOcupadaException;
import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.exception.PedidoNoDespachableException;
import com.hotclick.exception.PlanLimitException;
import com.hotclick.exception.StockInsuficienteException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.exception.TenantNotFoundException;
import com.hotclick.controller.spa.SpaIndexHtml;
import com.hotclick.security.config.SpaVisitanteFallback;
import com.hotclick.service.telegram.TelegramTexto;
import io.sentry.Sentry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Opcional: en tests unitarios ({@code new GlobalExceptionHandler()}) queda null y se responde JSON. */
    @Autowired(required = false)
    private SpaIndexHtml spaIndexHtml;

    // ── Dominio ───────────────────────────────────────────────────────────────

    @ExceptionHandler(com.hotclick.exception.EmpresaRequeridaException.class)
    public ResponseEntity<ResponseDTO> handleEmpresaRequerida(com.hotclick.exception.EmpresaRequeridaException ex) {
        log.warn("Cuenta sin empresa en endpoint de negocio");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.EmpresaRequeridaException.CODIGO)));
    }

    @ExceptionHandler(com.hotclick.exception.ContraEntregaSoloPlataformaException.class)
    public ResponseEntity<ResponseDTO> handleContraEntregaSoloPlataforma(
            com.hotclick.exception.ContraEntregaSoloPlataformaException ex) {
        log.warn("Vendedor intentó confirmar a mano una contra entrega de Envío Normal");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.ContraEntregaSoloPlataformaException.CODIGO)));
    }

    @ExceptionHandler(com.hotclick.exception.AutocompraNegocioException.class)
    public ResponseEntity<ResponseDTO> handleAutocompra(com.hotclick.exception.AutocompraNegocioException ex) {
        log.warn("Autocompra de negocio bloqueada");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.AutocompraNegocioException.CODIGO)));
    }

    @ExceptionHandler(TenantAccessDeniedException.class)
    public ResponseEntity<ResponseDTO> handleTenantDenied(TenantAccessDeniedException ex) {
        log.warn("Tenant access denied: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(ex.getMessage()));
    }

    @ExceptionHandler(TenantNotFoundException.class)
    public ResponseEntity<ResponseDTO> handleTenantNotFound(TenantNotFoundException ex) {
        log.warn("Tenant not resolved: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(ResponseDTO.error(ex.getMessage()));
    }

    /** F3a-004: auto-acción del admin o último admin activo. */
    @ExceptionHandler(com.hotclick.exception.AdminProtegidoException.class)
    public ResponseEntity<ResponseDTO> handleAdminProtegido(com.hotclick.exception.AdminProtegidoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage()));
    }

    @ExceptionHandler(StockInsuficienteException.class)
    public ResponseEntity<ResponseDTO> handleStock(StockInsuficienteException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage()));
    }

    /** F3b-011: retiro simultáneo o repetido del mismo negocio (antes 400 o 500 según quién ganaba la carrera). */
    @ExceptionHandler(com.hotclick.exception.RetiroEnCursoException.class)
    public ResponseEntity<ResponseDTO> handleRetiroEnCurso(com.hotclick.exception.RetiroEnCursoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage()));
    }

    @ExceptionHandler(com.hotclick.exception.LimiteInvitacionesEquipoException.class)
    public ResponseEntity<ResponseDTO> handleLimiteInvitacionesEquipo(com.hotclick.exception.LimiteInvitacionesEquipoException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ResponseDTO.error(ex.getMessage()));
    }

    /** Despacho de un pedido sin pago confirmado o cancelado (PedidoDespachoPolicy). */
    @ExceptionHandler(PedidoNoDespachableException.class)
    public ResponseEntity<ResponseDTO> handlePedidoNoDespachable(PedidoNoDespachableException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage()));
    }

    /** Reactivación, publicación o cambio de plan de una tienda en impago sin pago (409 REACTIVACION_REQUIERE_PAGO). */
    @ExceptionHandler(com.hotclick.exception.ReactivacionSinPagoException.class)
    public ResponseEntity<ResponseDTO> handleReactivacionSinPago(com.hotclick.exception.ReactivacionSinPagoException ex) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.ReactivacionSinPagoException.CODIGO)));
    }

    /** Aprobar un Emprendedor cuyo propietario no verificó su correo: 409, sin consumir puesto de trial. */
    @ExceptionHandler(com.hotclick.exception.CupoEmprendedorCorreoNoVerificadoException.class)
    public ResponseEntity<ResponseDTO> handleCupoCorreoNoVerificado(com.hotclick.exception.CupoEmprendedorCorreoNoVerificadoException ex) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.CupoEmprendedorCorreoNoVerificadoException.CODIGO)));
    }

    /** Falló la BD al reservar el puesto Emprendedor: 409 con código, aprobación revertida, sin detalles de la causa. */
    @ExceptionHandler(com.hotclick.exception.CupoEmprendedorNoDisponibleException.class)
    public ResponseEntity<ResponseDTO> handleCupoNoDisponible(com.hotclick.exception.CupoEmprendedorNoDisponibleException ex) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).body(ResponseDTO.error(ex.getMessage(),
            java.util.Map.of("codigo", com.hotclick.exception.CupoEmprendedorNoDisponibleException.CODIGO)));
    }

    @ExceptionHandler(com.hotclick.exception.EnlaceNoVigenteException.class)
    public ResponseEntity<ResponseDTO> handleEnlaceNoVigente(com.hotclick.exception.EnlaceNoVigenteException ex) {
        return ResponseEntity.status(ex.getStatus()).body(ResponseDTO.error(ex.getMessage()));
    }

    @ExceptionHandler(com.hotclick.exception.CamposInvalidosException.class)
    public ResponseEntity<ResponseDTO> handleCamposInvalidos(com.hotclick.exception.CamposInvalidosException ex) {
        return ResponseEntity.badRequest().body(ResponseDTO.error(ex.getMessage(), java.util.Map.of("campos", ex.getCampos())));
    }

    @ExceptionHandler(PlanLimitException.class)
    public ResponseEntity<Object> handlePlanLimit(PlanLimitException ex) {
        log.warn("[plan-limit] entidad={} msg={}", ex.getEntidad(), ex.getMessage());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error",   "LIMIT_REACHED");
        body.put("message", ex.getMessage());
        body.put("upgrade", ex.getUpgrade() != null
                ? ex.getUpgrade()
                : "Actualiza tu suscripción en Configuración → Plan.");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    /** BAJO #447: config de envío no disponible → 503 genérico (no se cobra un monto por defecto). */
    @ExceptionHandler(com.hotclick.exception.EnvioNoDisponibleException.class)
    public ResponseEntity<Object> handleEnvioNoDisponible(com.hotclick.exception.EnvioNoDisponibleException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error",   "ENVIO_NO_DISPONIBLE");
        body.put("message", com.hotclick.exception.EnvioNoDisponibleException.MENSAJE);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "60").body(body);
    }

    /**
     * CONC-01: checkout con contención. Sin cupo con la pasarela → 503 con Retry-After; lock de productos vencido o
     * deadlock → 409. Mismo cuerpo que el resto de errores del checkout ({@code ResponseDTO}); texto fijo, sin PII.
     */
    @ExceptionHandler(com.hotclick.exception.CheckoutOcupadoException.class)
    public ResponseEntity<ResponseDTO> handleCheckoutOcupado(com.hotclick.exception.CheckoutOcupadoException ex) {
        return respuestaCheckoutOcupado(ex);
    }

    /**
     * Misma respuesta para el handler global y para los controladores de checkout, que la devuelven (no la relanzan):
     * así la clave de idempotencia del invitado se libera y los reintentos duplicados reciben el mismo 503/409.
     */
    public static ResponseEntity<ResponseDTO> respuestaCheckoutOcupado(com.hotclick.exception.CheckoutOcupadoException ex) {
        var cuerpo = ResponseDTO.error(ex.getMessage(), Map.of("codigo", ex.getCodigo()));
        if (ex.getCausa() == com.hotclick.exception.CheckoutOcupadoException.Causa.PROVEEDOR_OCUPADO) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .header("Retry-After", String.valueOf(com.hotclick.exception.CheckoutOcupadoException.RETRY_AFTER_SEGUNDOS))
                    .body(cuerpo);
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(cuerpo);
    }

    /**
     * CONC: choque de bloqueo en la base (lock pesimista no obtenido, deadlock o lock_timeout de JPA)
     * → 409 reintentable, no 500. Incluye {@link org.springframework.dao.CannotAcquireLockException}.
     */
    @ExceptionHandler(org.springframework.dao.PessimisticLockingFailureException.class)
    public ResponseEntity<ResponseDTO> handleBloqueoBase(org.springframework.dao.PessimisticLockingFailureException ex) {
        return respuestaBloqueoBase();
    }

    /** lock_timeout de JPA fuera del patrón {@code SET LOCAL}: mismo 409 reintentable. */
    @ExceptionHandler(jakarta.persistence.LockTimeoutException.class)
    public ResponseEntity<ResponseDTO> handleBloqueoBaseJpa(jakarta.persistence.LockTimeoutException ex) {
        return respuestaBloqueoBase();
    }

    /** Texto fijo, sin detalles de la excepción ni de la petición; aviso en el log. */
    private static ResponseEntity<ResponseDTO> respuestaBloqueoBase() {
        log.warn("Choque de bloqueo en la base: se responde 409 reintentable");
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header("Retry-After", "2")
                .body(ResponseDTO.error("Otra operación está usando estos datos. Intenta de nuevo en unos segundos.",
                        Map.of("codigo", "BLOQUEO_EN_CURSO")));
    }

    /** FULL-01 / R1: tope global de decodificaciones de imagen ocupado → 503 con Retry-After. */
    @ExceptionHandler(ImagenOcupadaException.class)
    public ResponseEntity<Object> handleImagenOcupada(ImagenOcupadaException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error",   "IMAGEN_OCUPADO");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header("Retry-After", String.valueOf(ImagenOcupadaException.RETRY_AFTER_SEGUNDOS))
                .body(body);
    }

    /** Integraciones externas (Claude API, Vision API, Gemini, scraping, BCCR). */
    @ExceptionHandler(IntegracionExternaException.class)
    public ResponseEntity<Object> handleIntegracionExterna(IntegracionExternaException ex) {
        HttpStatus status = ex.getTipo() == IntegracionExternaException.Tipo.TIMEOUT
                ? HttpStatus.GATEWAY_TIMEOUT
                : HttpStatus.BAD_GATEWAY;
        log.error("[integracion-externa] integracion={} tipo={} tenantId={} msg={}",
                ex.getIntegracion(), ex.getTipo(), ex.getTenantId(), ex.getMessage(), ex);
        Sentry.captureException(ex);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error",       "INTEGRACION_EXTERNA_FALLO");
        body.put("integracion", ex.getIntegracion());
        body.put("tipo",        ex.getTipo().name());
        body.put("message",     "No se pudo completar la operación con un servicio externo. Intenta de nuevo en unos minutos.");
        return ResponseEntity.status(status).body(body);
    }

    // ── Validación de entrada ─────────────────────────────────────────────────

    /** Disparado por @Valid en parámetros de controller */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ResponseDTO> handleValidation(MethodArgumentNotValidException ex) {
        String errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(ResponseDTO.error(errors));
    }

    /** Disparado por @Validated en path variables / request params */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ResponseDTO> handleConstraint(ConstraintViolationException ex) {
        String errors = ex.getConstraintViolations().stream()
                .map(cv -> cv.getPropertyPath().toString() + ": " + cv.getMessage())
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(ResponseDTO.error(errors));
    }

    /** Disparado por @Valid en elementos de una lista (p. ej. {@code List<@Valid Dto>} en el bulk) */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ResponseDTO> handleMethodValidation(HandlerMethodValidationException ex) {
        String errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream().map(e -> prefijoElemento(r) + mensajeError(e)))
                .collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(ResponseDTO.error(errors));
    }

    private static String prefijoElemento(ParameterValidationResult r) {
        return r.getContainerIndex() == null ? "" : "[" + r.getContainerIndex() + "] ";
    }

    private static String mensajeError(MessageSourceResolvable e) {
        return e instanceof FieldError fe ? fe.getField() + ": " + fe.getDefaultMessage() : e.getDefaultMessage();
    }

    /** Parámetro de URL o query con tipo inválido ("?limite=abc", "/productos/abc"): 400, no 500 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ResponseDTO> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body(ResponseDTO.error("Parámetro inválido: " + ex.getName()));
    }

    /** Falta un {@code @RequestParam} obligatorio ("/productos/buscar" sin q): 400, no 500 (QA 2026-11-30, B9). */
    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ResponseEntity<ResponseDTO> handleMissingParam(
            org.springframework.web.bind.MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest().body(ResponseDTO.error("Falta el parámetro obligatorio: " + ex.getParameterName()));
    }

    /** JSON malformado o tipo incorrecto en el body */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResponseDTO> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(ResponseDTO.error("Formato de datos inválido"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ResponseDTO> handleIllegalArgument(IllegalArgumentException ex) {
        // Texto de librerías (p. ej. conversión, JDBC) no llega al cliente: ErrorPublico lo filtra.
        return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(ex)));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ResponseDTO> handleIllegalState(IllegalStateException ex) {
        if (ex.getCause() == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(ex)));
        }
        registrarNoManejada("Unhandled state", ex);
        return ResponseEntity.internalServerError()
                .body(ResponseDTO.error("Error interno del servidor"));
    }

    /** Recurso no encontrado (Optional.get() sin valor, etc.) */
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ResponseDTO> handleNotFound(NoSuchElementException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ResponseDTO.error(mensajeNoEncontrado(ex.getMessage())));
    }

    // ── Autenticación ─────────────────────────────────────────────────────────

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ResponseDTO> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error("Acceso denegado"));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ResponseDTO> handleSecurity(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ResponseDTO.error(ex.getMessage()));
    }

    // ── Archivos ──────────────────────────────────────────────────────────────

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ResponseDTO> handleMaxSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ResponseDTO.error("La imagen no puede superar 10 MB"));
    }

    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    public ResponseEntity<ResponseDTO> handleMultipart(org.springframework.web.multipart.MultipartException ex) {
        // QA R-026: solo el exceso de tamaño es 413; una petición sin archivo o sin multipart es un error del cliente (400).
        boolean tamano = ex.getMessage() != null && ex.getMessage().toLowerCase(Locale.ROOT).contains("size");
        if (tamano) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(ResponseDTO.error("La imagen no puede superar 10 MB"));
        }
        return ResponseEntity.badRequest().body(ResponseDTO.error("Falta el archivo o el formato de la solicitud no es válido"));
    }

    // ── Recursos estáticos no encontrados ────────────────────────────────────

    /**
     * favicon.ico, assets inexistentes, etc. → 404 silencioso.
     * Navegación HTML de visitante a una ruta inexistente → 404 con el SPA (pinta el 404 de Figma 45:2198).
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Object> handleNoResource(org.springframework.web.servlet.resource.NoResourceFoundException ex,
                                                   HttpServletRequest request) {
        if (spaIndexHtml != null && request != null && SpaVisitanteFallback.esNavegacionVisitante(request)) {
            var html = spaIndexHtml.paraNoEncontrado();
            if (html.isPresent()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                        .body(html.get());
            }
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ResponseDTO.error("Recurso no encontrado"));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ResponseDTO> handleMethodNotSupported(
            org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ResponseDTO.error("Método no soportado"));
    }

    // ── Fallback ──────────────────────────────────────────────────────────────

    /** Captura cualquier excepción no manejada explícitamente arriba */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseDTO> handleGeneral(Exception ex) {
        registrarNoManejada("Unhandled exception", ex);
        return ResponseEntity.internalServerError()
                .body(ResponseDTO.error("Error interno del servidor"));
    }

    /**
     * Los errores de base traen datos de la fila en el mensaje: de esos solo se registran las clases y el stack.
     * El log.error ya llega a Sentry: no agregar {@code captureException} con la excepción original, porque sale
     * un segundo evento y sin sanear.
     */
    private static void registrarNoManejada(String titulo, Exception ex) {
        String clase = ex.getClass().getSimpleName();
        if (vieneDeLaBase(ex)) {
            log.error("{} [{}]", titulo, clase, TelegramTexto.paraLog(ex));
        } else {
            log.error("{} [{}]: {}", titulo, clase, TelegramTexto.paraLog(ex.getMessage()), TelegramTexto.paraLog(ex));
        }
    }

    private static boolean vieneDeLaBase(Throwable ex) {
        Throwable t = ex;
        for (int i = 0; i < 50 && t != null; i++) {
            if (t instanceof DataAccessException || t instanceof SQLException) return true;
            t = t.getCause();
        }
        return false;
    }

    /** «No value present» de Optional y textos técnicos no se muestran tal cual. */
    static String mensajeNoEncontrado(String msg) {
        if (msg == null || msg.isBlank() || "No value present".equals(msg) || msg.length() > 200
                || msg.toLowerCase(java.util.Locale.ROOT).contains("exception")) {
            return "Recurso no encontrado";
        }
        return msg;
    }
}
