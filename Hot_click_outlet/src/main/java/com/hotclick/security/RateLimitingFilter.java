package com.hotclick.security;

import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TokenRevocadoService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.dao.DataAccessException;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Distributed IP-level rate limiter (fixed-window, per POST / GET / HEAD).
 * Clave: IP del cliente (ClientIpResolver, solo cree X-Forwarded-For de proxies de confianza)
 * + path exacto, o + prefijo/sufijo para PREFIX_LIMITS (todas las rutas con id comparten bucket).
 * State is stored in hot_click_rate_limit_tb — safe for multi-pod.
 *
 * Fail-open: if DB fails the request passes. Auth endpoints have account
 * lockout as a second layer (UsuarioService.incrementarIntentosFallidos).
 *
 * Limits (POST, per IP):
 *   Auth
 *   ────────────────────────────────────────────
 *   /api/auth/login              → 10 / 60s
 *   /api/auth/forgot-password    →  5 / 60s
 *   /api/auth/2fa/verify         →  5 / 60s
 *   /api/auth/2fa/email/send     →  3 / 300s
 *   /api/auth/verify-code        →  5 / 60s
 *   /api/auth/reset-password     →  5 / 60s
 *   /api/auth/registro-empresa   →  5 / 60s
 *   /api/auth/nuevo-negocio      →  5 / 60s
 *   /api/auth/register           →  5 / 3600s
 *   /api/auth/send-verification  →  5 / 60s
 *   /api/auth/reenviar-verificacion → 3 / 300s
 *   /api/auth/refresh            → 30 / 60s
 *   /api/auth/change-password    →  5 / 300s
 *   /api/auth/verificar-correo-negocio → 5 / 60s
 *   /api/auth/verify-registration      → 5 / 60s
 *   /api/auth/clerk-sync               → 10 / 60s
 *   DELETE /api/public/shopping-assistant/session/** → 20 / 60s (un bucket por IP + prefijo)
 *   DELETE /api/cart/abandoned/**                    → 20 / 60s (por id o por token, mismo bucket)
 *   /api/empresa/equipo          →  5 / 60s   (invitar al equipo, incluye CAJERO: cada POST puede mandar un correo;
 *                                              sin tope se bombardea una dirección)
 *   /api/auth/equipo-invitacion/** → 10 / 60s (consultar + aceptar-cuenta-nueva comparten UN bucket por IP + prefijo:
 *                                              cambiar el token o el body no abre otro cupo)
 *   /api/equipo-invitaciones/**  → 10 / 60s   (aceptar con sesión; un bucket por IP + prefijo)
 *
 *   General
 *   ────────────────────────────────────────────
 *   /api/contacto                →  5 / 60s
 *   /api/pedidos                 → 15 / 60s
 *   /api/payments/checkout       →  3 / 60s   (y /api/payments/guest-checkout)
 *   /api/sinpe/checkout          →  3 / 60s   (y /api/sinpe/guest-checkout)
 *   /api/consentimiento          → 10 / 60s
 *   /api/payments/guest/cancel/** → 10 / 60s (cancelar pago invitado; un bucket por IP + prefijo:
 *                                             cambiar el numeroPedido no abre otro cupo)
 *
 *   AI (IP-level; per-empresa burst in AiCopilotController)
 *   ────────────────────────────────────────────
 *   /api/public/chat                      → 10 / 60s
 *   /api/public/shopping-assistant/chat   → 10 / 60s
 *   /api/admin/ai/chat                    → 20 / 60s
 *
 * Limits (GET y HEAD, per IP — endpoints públicos sin auth; HEAD comparte el bucket de GET porque
 * Spring MVC lo enruta al handler de GET. OPTIONS no ejecuta handler y PUT/PATCH no están limitados aquí;
 * DELETE solo en las rutas públicas de DELETE_PREFIX_LIMITS):
 *   /api/hacienda/contribuyente/** →  10 / 60s  (proxy a API externa de CR)
 *   /api/convenios/publicos        →  60 / 60s
 *   /api/marcas/publicas           →  60 / 60s
 *   /api/categorias/**             →  60 / 60s
 *   /api/blog/publico/**           →  60 / 60s
 *   /api/public/pedidos/seguimiento/** → 20 / 60s
 *   /api/public/tienda-rapida/**   →  20 / 60s
 *   /api/auth/equipo-invitacion/** →  20 / 60s  (no hay GET hoy; por si alguien lo agrega o prueba el path viejo)
 *   /api/equipo-invitaciones/**    →  20 / 60s
 *   config pública de solo lectura (branding, checkout-config, envio/montos|cotizar, seo/**) → 600 / 60s (bucket propio)
 *   /api/payments/status           →  30 / 60s
 *   /api/cart/abandoned            →  30 / 60s
 *   /api/qr                        →  60 / 60s
 *   /api/testimonios               →  60 / 60s
 *   /api/homepage                  →  60 / 60s
 *   /api/planes                    → 300 / 60s
 *   /api/billing/planes            → 300 / 60s
 *   /api/cotizaciones/publica      →  30 / 60s
 *   /api/servicios/fotos           →  30 / 60s
 *   /api/public/**                 →  60 / 60s
 *   /api/tienda/**                 → 120 / 60s
 *   /api/productos/**              → 120 / 60s
 *
 * Además, tope por DÍA (hotclick.ratelimit.catalogo-dia.max; 0 = apagado, el valor por defecto) para las
 * lecturas PÚBLICAS del catálogo SIN sesión (RUTAS_CATALOGO): un solo bucket por IP. Con un token de sesión
 * propio vigente no aplica; los temporales (2FA, selección de empresa) cuentan como sin sesión. Agotado el
 * tope, un token propio vencido recibe 401 (para que el navegador lo renueve) en vez de 429.
 * No cubre el feed de Google, el sitemap ni el HTML de las fichas: son públicos a propósito.
 */
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitingFilter.class);

    @Autowired private SecurityAuditService auditService;
    @Autowired private RateLimiter          rateLimiter;
    @Autowired private ClientIpResolver     clientIpResolver;
    @Autowired(required = false) private JwtUtil jwtUtil;
    @Autowired(required = false) private TokenRevocadoService tokenRevocadoService;

    // Tope por día y por IP del catálogo sin sesión. 0 = apagado: se enciende con RL_CATALOGO_DIA_MAX.
    @Value("${hotclick.ratelimit.catalogo-dia.max:0}") private int catalogoDiaMax;
    private static final int CATALOGO_DIA_VENTANA = 86_400;
    // Solo lecturas públicas: las rutas protegidas bajo /api/productos no cuentan (su 401 debe llegar intacto)
    // y el stream de stock, que se reconecta solo, tampoco.
    private static final List<Pattern> RUTAS_CATALOGO = List.of(
        Pattern.compile("/api/productos(/(destacados|carrusel|en-oferta|buscar))?"),
        Pattern.compile("/api/productos/marca/\\d+"),
        Pattern.compile("/api/productos/\\d+(/(recomendaciones|imagenes|variantes))?"),
        Pattern.compile("/api/tienda/.+"),
        Pattern.compile("/api/marketplace/(buscar|productos/\\d+)"),
        Pattern.compile("/api/public/ocasiones/[^/]+/productos"));
    // Un registro de auditoría por IP y hora para el tope diario: agotado el día, cada petición se rechaza.
    private final com.github.benmanes.caffeine.cache.Cache<String, Boolean> avisoTopeDiario =
        com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .expireAfterWrite(java.time.Duration.ofHours(1))
            .maximumSize(10_000)
            .build();

    // Topes de /2fa/setup|activate|disable por IP. Configurables en application.properties
    // (hotclick.ratelimit.2fa-*); el valor del inicializador aplica si el filtro se crea sin Spring.
    @Value("${hotclick.ratelimit.2fa-setup.max:5}")        private int tfaSetupMax = 5;
    @Value("${hotclick.ratelimit.2fa-setup.window:300}")   private int tfaSetupWindow = 300;
    @Value("${hotclick.ratelimit.2fa-activate.max:10}")    private int tfaActivateMax = 10;
    @Value("${hotclick.ratelimit.2fa-activate.window:300}") private int tfaActivateWindow = 300;
    @Value("${hotclick.ratelimit.2fa-disable.max:5}")      private int tfaDisableMax = 5;
    @Value("${hotclick.ratelimit.2fa-disable.window:300}") private int tfaDisableWindow = 300;

    private Limit limite2fa(String path) {
        return switch (path) {
            case "/api/auth/2fa/setup"    -> new Limit(tfaSetupMax, tfaSetupWindow);
            case "/api/auth/2fa/activate" -> new Limit(tfaActivateMax, tfaActivateWindow);
            case "/api/auth/2fa/disable"  -> new Limit(tfaDisableMax, tfaDisableWindow);
            default -> null;
        };
    }

    private record Limit(int maxRequests, int windowSeconds) {}
    /**
     * {@code sufijo} null = cualquier ruta bajo el prefijo.
     * {@code porRecurso} true = bucket por IP + path completo (un cupo por pedido/pago);
     * false = bucket por IP + prefijo (PUB-08: cambiar token/id no abre otro cupo).
     */
    private record PrefixLimit(String prefix, String sufijo, int maxRequests, int windowSeconds, boolean porRecurso) {
        PrefixLimit(String prefix, String sufijo, int maxRequests, int windowSeconds) {
            this(prefix, sufijo, maxRequests, windowSeconds, false);
        }
        boolean aplica(String path) {
            return path.startsWith(prefix) && (sufijo == null || path.endsWith(sufijo));
        }
        String bucket(String path) {
            if (porRecurso) return path;
            return sufijo == null ? prefix : prefix + "*" + sufijo;
        }
    }
    private record GetLimit(String prefix, int maxRequests, int windowSeconds) {}

    // B1: tope de rutas inválidas (400) por IP y ventana; el log de ese rechazo se muestrea con la misma ventana.
    private static final int RUTA_INVALIDA_MAX = 20;
    private static final int RUTA_INVALIDA_VENTANA = 60;
    private static final int RUTA_INVALIDA_LOG_MAX_IPS = 10_000;

    /** IPs ya logueadas por ruta inválida en la ventana actual; vence sola y tiene tope de entradas. */
    private final com.github.benmanes.caffeine.cache.Cache<String, Boolean> logRutaInvalida =
        com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .expireAfterWrite(java.time.Duration.ofSeconds(RUTA_INVALIDA_VENTANA))
            .maximumSize(RUTA_INVALIDA_LOG_MAX_IPS)
            .build();

    // Exact-path limits (POST only)
    private static final Map<String, Limit> LIMITS = Map.ofEntries(
        // Auth
        Map.entry("/api/auth/login",              new Limit(10,   60)),
        Map.entry("/api/auth/forgot-password",    new Limit(5,    60)),
        Map.entry("/api/auth/2fa/verify",         new Limit(5,    60)),
        Map.entry("/api/auth/2fa/email/send",     new Limit(3,   300)),
        // Entrar como administrador desde la sesión de comprador: mismos topes que el 2FA de login
        Map.entry("/api/auth/elevar/verificar",     new Limit(5,    60)),
        Map.entry("/api/auth/elevar/codigo-correo", new Limit(3,   300)),
        Map.entry("/api/auth/elevar/totp/setup",    new Limit(5,   300)),
        Map.entry("/api/auth/elevar/totp/activar",  new Limit(10,  300)),
        // Llave de seguridad (passkey) en el login: públicas; start guarda un reto y consulta credenciales en BD
        // (además hay tope por correo en el controlador). Mismo tope que el login.
        Map.entry("/api/auth/webauthn/login/start",  new Limit(10,  60)),
        Map.entry("/api/auth/webauthn/login/finish", new Limit(10,  60)),
        Map.entry("/api/auth/verify-code",        new Limit(5,    60)),
        Map.entry("/api/auth/reset-password",     new Limit(5,    60)),
        Map.entry("/api/auth/registro-empresa",   new Limit(5,    60)),
        // Riesgo 15-nov: alta de otro negocio (autenticado); mismo tope que registro-empresa
        Map.entry("/api/auth/nuevo-negocio",      new Limit(5,    60)),
        Map.entry("/api/auth/register",           new Limit(5,  3600)),
        Map.entry("/api/auth/send-verification",  new Limit(5,    60)),
        Map.entry("/api/auth/reenviar-codigo-negocio", new Limit(3, 300)),
        // QA4-004: reenvío público de verificación desde /login (además tope por correo en el servicio)
        Map.entry("/api/auth/reenviar-verificacion", new Limit(3, 300)),
        Map.entry("/api/auth/refresh",            new Limit(30,   60)),
        Map.entry("/api/auth/change-password",    new Limit(5,   300)),
        // Códigos de verificación de correo, elección de empresa y sync de Clerk: públicas
        Map.entry("/api/auth/verificar-correo-negocio", new Limit(5,  60)),
        Map.entry("/api/auth/verify-registration",      new Limit(5,  60)),
        Map.entry("/api/auth/seleccionar-empresa",      new Limit(10, 60)),
        Map.entry("/api/auth/clerk-sync",               new Limit(10, 60)),
        // Invitar al equipo (envía un correo con enlace): frena el bombardeo de una dirección, como forgot-password
        Map.entry("/api/empresa/equipo",          new Limit(5,    60)),
        // D216: invitar como soporte (también manda correos y prueba códigos 2FA): tope más bajo
        Map.entry("/api/empresa/equipo/soporte",  new Limit(3,    60)),
        // General
        Map.entry("/api/contacto",                new Limit(5,    60)),
        Map.entry("/api/telegram/vincular",       new Limit(5,    60)),
        Map.entry("/api/pedidos",                 new Limit(15,   60)),
        Map.entry("/api/payments/checkout",       new Limit(3,    60)),
        Map.entry("/api/payments/guest-checkout", new Limit(3,    60)),
        // Checkout SINPE con sesión e invitado: mismo tope que el de tarjeta (cada uno con su cupo)
        Map.entry("/api/sinpe/checkout",          new Limit(3,    60)),
        Map.entry("/api/sinpe/guest-checkout",    new Limit(3,    60)),
        Map.entry("/api/public/embudo",           new Limit(60,   60)),
        Map.entry("/api/cart/abandoned",          new Limit(10,   60)),
        Map.entry("/api/consentimiento",          new Limit(10,   60)),
        // Uploads públicos — limitar para evitar abuso de almacenamiento y costos S3
        Map.entry("/api/servicios/fotos",                             new Limit(10,  60)),
        // Crear la solicitud también es público. Sin tope, un clic repetido llena la tabla.
        Map.entry("/api/servicios",                                   new Limit(5,   60)),
        // Encargo desde la búsqueda por foto (además hay tope diario por usuario o IP en el servicio)
        Map.entry("/api/public/encargos-foto",                        new Limit(5,   60)),
        Map.entry("/api/public/encargos/imagenes",                    new Limit(10,  60)),
        Map.entry("/api/public/encargos",                             new Limit(5,   60)),
        Map.entry("/api/recolecciones",                               new Limit(10,  60)),
        // AI — IP level (per-empresa burst handled in controller)
        Map.entry("/api/public/chat",                                 new Limit(10,  60)),
        Map.entry("/api/public/shopping-assistant/chat",              new Limit(10,  60)),
        Map.entry("/api/public/shopping-assistant/search-by-image",   new Limit(5,   60)),
        Map.entry("/api/public/shopping-assistant/feedback",          new Limit(20,  60)),
        Map.entry("/api/public/solicitud-especial",                   new Limit(5,   60)),
        Map.entry("/api/admin/ai/chat",                               new Limit(20,  60)),
        // Subida de foto de producto (con miniatura opcional): cada una decodifica y analiza imágenes.
        Map.entry("/api/productos/imagen",                            new Limit(30,  60))
    );

    // Prefix-based limits for paths with variables (e.g. /api/pedidos/123/notificar).
    // Matched in order — first prefix wins. Keep this list short.
    private static final List<PrefixLimit> PREFIX_LIMITS = List.of(
        // Prevent admins from accidentally spamming customers with email notifications.
        new PrefixLimit("/api/pedidos/", "/notificar", 5, 60, true),   // 5 notificar calls/min per IP
        // Borrado de datos con contraseña: frena adivinar la contraseña por esta ruta
        new PrefixLimit("/api/admin/reset-", null, 10, 300, true),
        // Recibo por correo del cobro QR: manda un correo a la dirección que escriban. Un bucket por IP, cambiar de
        // token no abre otro cupo (va antes de la regla por pago: gana el primero)
        new PrefixLimit("/api/pos/qr/pago/", "/recibo", 10, 60),
        // QR de pago POS público: cada POST crea un intento de pago en ONVO
        new PrefixLimit("/api/pos/qr/pago/", null, 10, 60, true),
        // MEDIO 3: generar QR del POS reserva stock; frena ráfagas por IP (va después de /pago/: gana el primero)
        new PrefixLimit("/api/pos/qr", null, 30, 60),
        // P-03: comprobante SINPE invitado (sube a S3 y valida pedido): bucket por IP + prefijo,
        // cambiar el número de pedido no abre otro cupo (frena enumeración)
        new PrefixLimit("/api/sinpe/guest/", null, 5, 60),
        // Cancelar un pago de invitado: un bucket por IP + prefijo, cambiar el numeroPedido no abre otro cupo
        new PrefixLimit("/api/payments/guest/cancel", null, 10, 60),
        // Autoservicio de mesa público: evita inundar pedidos PENDIENTE
        new PrefixLimit("/api/qr/", null, 10, 60),
        // "Avisame cuando vuelva" es publico y solo pide un email: sin limite se insertan filas sin fin.
        new PrefixLimit("/api/productos/", "/avisar-reposicion", 5, 60),
        // Pedido de tienda propia (público, crea usuario invitado y pedido)
        new PrefixLimit("/api/tienda/", "/pedidos", 5, 60),
        // Invitación de equipo (token en el body): un bucket por IP + prefijo, cambiar token/body no abre cupo
        new PrefixLimit("/api/auth/equipo-invitacion/", null, 10, 60),
        new PrefixLimit("/api/equipo-invitaciones/", null, 10, 60),
        // Reenviar una invitación manda un correo: mismo tope que invitar; cambiar el id no abre otro cupo
        new PrefixLimit("/api/empresa/equipo/invitaciones/", "/reenviar", 5, 60),
        // Completar la tienda rápida por token
        new PrefixLimit("/api/public/tienda-rapida/", null, 5, 60),
        // El comprador confirma que recibió (envío propio): token en la ruta, un bucket por IP
        new PrefixLimit("/api/public/pedidos/seguimiento/", "/confirmar-recibido", 10, 60),
        // Ruta del repartidor por enlace: marcar entregado / no entregado (un bucket por IP, cambiar token no abre cupo)
        new PrefixLimit("/api/repartidor/", null, 30, 60),
        // P8-02: WhatsApp manual del CRM (sale del número de la plataforma): 20/hora por IP
        new PrefixLimit("/api/crm/clientes/", "/whatsapp", 20, 3600)
    );

    // GET limits for public endpoints vulnerable to scraping or external-API abuse.
    // Matched in order — first prefix wins. Only covers unauthenticated-friendly routes.
    private static final List<GetLimit> GET_LIMITS = List.of(
        new GetLimit("/api/hacienda/contribuyente",      10,  60), // proxy a API Hacienda CR
        // Estado del QR POS consulta ONVO en cada llamada; cajero (3 s) y cliente (2,5 s) suelen compartir IP
        new GetLimit("/api/pos/qr/pago",               120,  60),
        // Una grilla de catálogo pide 20-40 miniaturas (con srcset); los anchos van redondeados y
        // nginx debería cachear /api/img, así que el tope frena abuso sin romper una página normal.
        new GetLimit("/api/img",                        300,  60),
        new GetLimit("/api/convenios/publicos",          60,  60),
        new GetLimit("/api/marcas/publicas",             60,  60),
        new GetLimit("/api/categorias",                  60,  60),
        // Proxy al IGN (ArcGIS): sin tope, cada miss de cache hace hasta 5 llamadas externas.
        new GetLimit("/api/division-territorial",       30,  60),
        new GetLimit("/api/blog/publico",                60,  60),
        // Seguimiento por token: más estricto que el resto de /api/public (dificulta adivinar tokens).
        new GetLimit("/api/public/pedidos/seguimiento",  20,  60),
        // PUB-09: lectura del enlace de tienda rapida por token (un SELECT por request).
        new GetLimit("/api/public/tienda-rapida",        20,  60),
        // Ruta del repartidor por token (el repartidor recarga la lista entre paradas)
        new GetLimit("/api/repartidor",                  30,  60),
        // Invitación de equipo: hoy solo POST; el tope GET cubre cualquier GET futuro o el path viejo con token.
        new GetLimit("/api/auth/equipo-invitacion",      20,  60),
        new GetLimit("/api/equipo-invitaciones",         20,  60),
        // BAJO: búsqueda pública del marketplace (full-text + Buy Box por request): scraping barato sin tope.
        new GetLimit("/api/marketplace/buscar",          60,  60),
        new GetLimit("/api/marketplace/productos",      120,  60),
        // Rutas públicas fuera de /api/public (estado de pago, carrito abandonado, QR de mesa,
        // testimonios, homepage, planes y cotización pública, fotos de servicios)
        new GetLimit("/api/payments/status",            30,  60),
        new GetLimit("/api/cart/abandoned",             30,  60),
        new GetLimit("/api/qr",                         60,  60),
        new GetLimit("/api/testimonios",                60,  60),
        new GetLimit("/api/homepage",                   60,  60),
        new GetLimit("/api/planes",                    300,  60),
        new GetLimit("/api/billing/planes",            300,  60),
        new GetLimit("/api/cotizaciones/publica",       30,  60),
        new GetLimit("/api/servicios/fotos",            30,  60),
        new GetLimit("/api/public",                      60,  60),
        new GetLimit("/api/tienda",                     120,  60),
        new GetLimit("/api/productos",                  120,  60)
    );

    // Borrado público: un bucket por IP + prefijo (cambiar el token o el id no abre otro cupo)
    private static final List<PrefixLimit> DELETE_PREFIX_LIMITS = List.of(
        new PrefixLimit("/api/public/shopping-assistant/session/", null, 20, 60),
        new PrefixLimit("/api/cart/abandoned/", null, 20, 60)
    );

    private static final String MSG_INTENTOS =
        "Demasiados intentos. Esperá un momento antes de volver a intentar.";
    private static final String MSG_SOLICITUDES =
        "Demasiadas solicitudes. Esperá un momento antes de volver a intentar.";
    private static final String MSG_TOPE_DIARIO =
        "Llegaste al límite de consultas del día. Volvé a intentar más tarde o iniciá sesión.";
    private static final String MSG_SESION_VENCIDA = "La sesión venció. Volvé a iniciar sesión.";

    // Configuración pública de solo lectura (igual para todos, sin datos de usuario): el checkout y cada página
    // las piden, y una IP compartida (CGNAT móvil) agotaba el tope de /api/public. Bucket propio y generoso;
    // además se sirven con Cache-Control + ETag. Login, registro, escritura, IA y subidas no entran aquí.
    private static final java.util.Set<String> CONFIG_PUBLICA_EXACTA = java.util.Set.of(
        "/api/public/branding", "/api/public/checkout-config",
        "/api/public/envio/montos", "/api/public/envio/cotizar");
    private static final String CONFIG_PUBLICA_PREFIJO_SEO = "/api/public/seo/";
    private static final String CONFIG_PUBLICA_BUCKET = "/api/public/config-lectura";
    private static final int CONFIG_PUBLICA_MAX = 600;
    private static final int CONFIG_PUBLICA_VENTANA = 60;

    static boolean esConfigPublicaLectura(String path) {
        return CONFIG_PUBLICA_EXACTA.contains(path) || path.startsWith(CONFIG_PUBLICA_PREFIJO_SEO);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        // El tope se decide sobre la ruta canónica (RutaCanonica): sin decodificar, ";x", "//" ni "/./" la
        // petición llegaba al controlador (Spring MVC la decodifica) sin tocar el cupo. getServletPath()
        // no sirve: devuelve "" en MockMvc y ya viene decodificado según el contenedor.
        String path = RutaCanonica.de(request.getRequestURI(), request.getContextPath());
        if (path == null) {
            // Ruta inválida (porcentaje roto, UTF-8 inválido, control o encoding de más de 3 niveles): fail-closed.
            // B1: el rechazo cuenta contra un cupo por IP (así no es una vía gratis para inundar) y el log se
            // muestrea, uno por IP y ventana, para que repetirla no llene el log.
            // B1/B2 (#395): la IP puede llegar null (peer ilegible): comparte la llave "desconocida" en vez de lanzar
            // NPE (500); una IPv6 cuenta por su /64, así rotar direcciones del mismo prefijo no abre cupos nuevos.
            String ipInvalida = IpParaLlave.clave(clientIpResolver.resolve(request));
            boolean dentroDelCupo = rateLimiter.tryAcquire(
                "ip:" + ipInvalida + ":ruta-invalida", RUTA_INVALIDA_MAX, RUTA_INVALIDA_VENTANA);
            // El muestreo del log es local (memoria): no abre una segunda fila por IP en la BD y sigue
            // funcionando si la BD está caída (con tryAcquire fail-open cada request lograba "turno" y logueaba).
            if (logRutaInvalida.asMap().putIfAbsent(ipInvalida, Boolean.TRUE) == null) {
                log.warn("[RATE-LIMIT] ruta no canónica rechazada ip={} (se muestrea: un log por IP cada {}s)",
                    com.hotclick.utils.IpEnmascarada.enmascarar(ipInvalida), RUTA_INVALIDA_VENTANA);
            }
            response.setStatus(dentroDelCupo ? 400 : 429);
            response.setCharacterEncoding("UTF-8");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(dentroDelCupo
                ? "{\"success\":false,\"message\":\"Ruta no válida.\"}"
                : "{\"success\":false,\"message\":\"Demasiados intentos. Esperá un momento antes de volver a intentar.\"}");
            return;
        }
        String method = request.getMethod();

        if ("POST".equalsIgnoreCase(method)) {
            String ip    = clientIpResolver.resolve(request); // IP real: para log y auditoría
            Limit  limit = LIMITS.get(path);
            if (limit == null) limit = limite2fa(path);
            String bucket = path;

            // Exact-path check
            if (limit == null) {
                // Prefix check — paths with ID segments
                for (PrefixLimit pl : PREFIX_LIMITS) {
                    if (pl.aplica(path)) {
                        limit = new Limit(pl.maxRequests(), pl.windowSeconds());
                        // PUB-08: un bucket por IP + prefijo (+ sufijo), salvo reglas porRecurso (por pedido/pago).
                        // Con el path completo cada token/id nuevo abria un bucket y el tope no limitaba nada.
                        bucket = pl.bucket(path);
                        break;
                    }
                }
            }

            if (limit != null) {
                String key = "ip:" + IpParaLlave.clave(ip) + ":" + bucket; // llave por /64 (B2)
                if (!permite(response, key, limit, ip, path, "", MSG_INTENTOS)) return;
            }
        } else if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            // HEAD: Spring MVC lo enruta al handler de GET y ejecuta el mismo código, así que comparte el
            // bucket de GET ("ip:<ip>:GET:<prefijo>"). Sin esto, repetir HEAD evadía todos los GetLimit.
            String ip = clientIpResolver.resolve(request); // IP real: para log y auditoría
            boolean config = esConfigPublicaLectura(path);
            for (GetLimit gl : config
                    ? List.of(new GetLimit(CONFIG_PUBLICA_BUCKET, CONFIG_PUBLICA_MAX, CONFIG_PUBLICA_VENTANA))
                    : GET_LIMITS) {
                if (config || path.startsWith(gl.prefix())) {
                    String key = "ip:" + IpParaLlave.clave(ip) + ":GET:" + gl.prefix(); // llave por /64 (B2)
                    Limit limite = new Limit(gl.maxRequests(), gl.windowSeconds());
                    if (!permite(response, key, limite, ip, path, "GET ", MSG_SOLICITUDES)) return;
                    break; // first prefix wins
                }
            }
            // Después del tope por minuto: lo ya rechazado no gasta el cupo del día.
            if (!permiteCatalogoDelDia(request, response, path, ip)) return;
        } else if ("DELETE".equalsIgnoreCase(method)) {
            String ip = clientIpResolver.resolve(request);
            for (PrefixLimit pl : DELETE_PREFIX_LIMITS) {
                if (pl.aplica(path)) {
                    String key = "ip:" + IpParaLlave.clave(ip) + ":DELETE:" + pl.bucket(path);
                    Limit limite = new Limit(pl.maxRequests(), pl.windowSeconds());
                    if (!permite(response, key, limite, ip, path, "DELETE ", MSG_INTENTOS)) return;
                    break;
                }
            }
        }

        chain.doFilter(request, response);
    }

    private boolean permiteCatalogoDelDia(HttpServletRequest request, HttpServletResponse response,
                                          String path, String ip) throws IOException {
        if (catalogoDiaMax <= 0 || !esRutaCatalogo(path)) return true;
        Sesion sesion = sesionDe(request);
        if (sesion == Sesion.VIGENTE) return true;
        String llaveIp = IpParaLlave.clave(ip);
        String key = "ip:" + llaveIp + ":GET:dia:catalogo";
        if (rateLimiter.tryAcquire(key, catalogoDiaMax, CATALOGO_DIA_VENTANA)) return true;
        if (sesion == Sesion.VENCIDA) {
            escribirRechazo(response, 401, MSG_SESION_VENCIDA);
            return false;
        }
        if (avisoTopeDiario.asMap().putIfAbsent(llaveIp, Boolean.TRUE) == null) {
            auditarRechazo(ip, path, "GET dia ");
        }
        response.setHeader("Retry-After",
            String.valueOf(rateLimiter.segundosParaReinicio(key, CATALOGO_DIA_VENTANA)));
        escribirRechazo(response, 429, MSG_TOPE_DIARIO);
        return false;
    }

    private static boolean esRutaCatalogo(String path) {
        return RUTAS_CATALOGO.stream().anyMatch(p -> p.matcher(path).matches());
    }

    private enum Sesion { VIGENTE, VENCIDA, NINGUNA }

    /** Firma, vigencia y revocación del token propio; este filtro corre antes que JwtRequestFilter. */
    private Sesion sesionDe(HttpServletRequest request) {
        String cabecera = request.getHeader("Authorization");
        if (jwtUtil == null || cabecera == null || !cabecera.startsWith("Bearer ")) return Sesion.NINGUNA;
        String token = cabecera.substring(7);
        try {
            boolean completo = jwtUtil.extractUsername(token) != null
                && !jwtUtil.isTempToken(token) && !jwtUtil.isEmpresaSelectionToken(token);
            if (!completo) return Sesion.NINGUNA;
            // Revocado (cierre de sesión): deja de eximir y, sin cupo, recibe 401 igual que un vencido.
            return estaRevocado(token) ? Sesion.VENCIDA : Sesion.VIGENTE;
        } catch (ExpiredJwtException e) {
            return Sesion.VENCIDA; // la firma ya se comprobó: es un token propio
        } catch (JwtException | IllegalArgumentException e) {
            return Sesion.NINGUNA;
        }
    }

    /** Si la base no responde no se castiga a una sesión con firma válida; JwtRequestFilter decide el acceso. */
    private boolean estaRevocado(String token) {
        if (tokenRevocadoService == null) return false;
        try {
            return tokenRevocadoService.estaRevocado(jwtUtil.extractJti(token));
        } catch (DataAccessException e) {
            log.warn("[RATE-LIMIT] no se pudo consultar la revocación: {}", e.getClass().getName());
            return false;
        }
    }

    /** True si la petición cabe en el tope; si no, deja escrita la respuesta 429 y la auditoría. */
    private boolean permite(HttpServletResponse response, String key, Limit limit,
                            String ip, String path, String metodo, String mensaje) throws IOException {
        if (rateLimiter.tryAcquire(key, limit.maxRequests(), limit.windowSeconds())) return true;
        auditarRechazo(ip, path, metodo);
        escribirRechazo(response, 429, mensaje);
        return false;
    }

    private void auditarRechazo(String ip, String path, String metodo) {
        String ruta = RutaLogSegura.enmascarar(path);
        log.warn("[RATE-LIMIT] {}ip={} path={}", metodo, com.hotclick.utils.IpEnmascarada.enmascarar(ip), ruta);
        try { auditService.logRateLimitTriggered(ip, ruta); } catch (Exception e) { log.warn("audit error: {}", e.getMessage()); }
    }

    private static void escribirRechazo(HttpServletResponse response, int estado, String mensaje) throws IOException {
        response.setStatus(estado);
        response.setCharacterEncoding("UTF-8"); // ESC-8: sin mojibake en «Esperá»
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"success\":false,\"message\":\"" + mensaje + "\"}");
    }
}
