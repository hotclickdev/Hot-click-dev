package com.hotclick.security.config;

import com.hotclick.utils.Constants;
import jakarta.servlet.DispatcherType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;

import static org.springframework.http.HttpMethod.*;

/**
 * Reglas de autorización HTTP de Spring Security.
 * Extraído bit-idéntico de SecurityConfig — no cambia comportamiento.
 */
final class SecurityAuthorizationRules {

    private static final String API_PRODUCTO_POR_ID = "/api/productos/*";

    private SecurityAuthorizationRules() {}

    static Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> configure() {
        return auth -> auth
            // Despacho ASYNC (cierre de SseEmitter/DeferredResult): la petición original ya pasó estas reglas y el
            // cliente no puede originar un despacho ASYNC. El filtro JWT (OncePerRequestFilter) no corre en ese paso,
            // así que sin esta regla el contexto llega anónimo, se lanza AuthorizationDeniedException al cerrar el
            // stream y el navegador ve ERR_INCOMPLETE_CHUNKED_ENCODING (copiloto, resumen ejecutivo, stock SSE).
            .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
            // Actuator — locked to ADMIN only
            .requestMatchers("/actuator/**").hasRole(Constants.ROL_ADMIN)
            // Auth: 2FA verify y envío de EMAIL OTP durante login son públicos (validan tempToken internamente)
            // Elevar a ADMIN desde la sesión de comprador (cuenta ADMIN/staff sin contraseña): solo el rol de comprador;
            // el handler exige además la marca sesionComprador, la cuenta ADMIN/staff activa y el segundo factor.
            .requestMatchers(POST, "/api/auth/elevar/iniciar", "/api/auth/elevar/verificar", "/api/auth/elevar/codigo-correo",
                "/api/auth/elevar/totp/setup", "/api/auth/elevar/totp/activar")
                .hasRole(com.hotclick.security.JwtUtil.ROL_COMPRADOR)
            .requestMatchers("/api/auth/elevar/**").denyAll()
            .requestMatchers(POST, "/api/auth/2fa/verify").permitAll()
            .requestMatchers(POST, "/api/auth/2fa/email/send").permitAll()
            // Gestión de métodos 2FA requiere sesión activa
            .requestMatchers(POST, "/api/auth/2fa/email/enable").authenticated()
            .requestMatchers(POST, "/api/auth/2fa/email/activate").authenticated()
            .requestMatchers(POST, "/api/auth/2fa/email/disable").authenticated()
            .requestMatchers("/api/auth/2fa/**").authenticated()
            .requestMatchers("/api/auth/verificar-correo-negocio").permitAll()
            .requestMatchers(POST, "/api/auth/reenviar-codigo-negocio").authenticated()
            // Cerrar sesión en todos los dispositivos: solo con sesión; el usuario sale del token, no del body
            .requestMatchers(POST, "/api/auth/cerrar-todas-sesiones").authenticated()
            // Invitación de equipo: el token (en el BODY, nunca en el path) ES la credencial; públicos explícitos
            .requestMatchers(POST, "/api/auth/equipo-invitacion/consultar").permitAll()
            .requestMatchers(POST, "/api/auth/equipo-invitacion/aceptar-cuenta-nueva").permitAll()
            // Aceptar con cuenta existente exige sesión (el servicio además exige que sea el correo invitado)
            .requestMatchers(POST, "/api/equipo-invitaciones/aceptar").authenticated()
            .requestMatchers("/api/auth/**").permitAll()
            .requestMatchers("/api/health").permitAll()
            // Monitoreo externo: solo dice UP/DOWN de la base, sin datos ni detalles del error
            .requestMatchers("/api/health/db").permitAll()
            .requestMatchers("/api/webhooks/**").permitAll()
            // Bitácora de consentimiento — público (también lo usan invitados en checkout)
            .requestMatchers(POST, "/api/consentimiento").permitAll()
            // Self-checkout QR — completamente público (sin JWT)
            .requestMatchers(GET,  "/api/qr/**").permitAll()
            .requestMatchers(POST, "/api/qr/*/pedido").permitAll()
            // POS QR pago — rutas públicas (cliente escanea QR)
            .requestMatchers(GET,  "/api/pos/qr/pago/**").permitAll()
            .requestMatchers(POST, "/api/pos/qr/pago/*/intent").permitAll()
            .requestMatchers(POST, "/api/pos/qr/pago/*/sinpe-onvo").permitAll()
            .requestMatchers(POST, "/api/pos/qr/pago/*/tarjeta-onvo").permitAll()
            .requestMatchers(POST, "/api/pos/qr/pago/*/recibo").permitAll()
            // Retiro por Telegram: canje autenticado (cajero con pos.usar, admin o emprendedor); nunca permitAll
            .requestMatchers(POST, "/api/pos/retiro-telegram/canjear").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, "ROLE_" + Constants.ROL_EMPRENDEDOR, "pos.usar")
            // Compra sin registro (invitados)
            .requestMatchers(POST, "/api/payments/guest-checkout").permitAll()
            .requestMatchers(POST, "/api/payments/guest/cancel/*").permitAll()
            .requestMatchers(GET,  "/api/payments/status/*").permitAll()
            // SINPE — invitados
            .requestMatchers(POST, "/api/sinpe/guest-checkout").permitAll()
            // Catálogo público por slug — tienda propia del emprendedor (sin JWT)
            // Tienda pública por slug — API y SPA (sin JWT)
            .requestMatchers(GET,  "/api/tienda/**").permitAll()
            .requestMatchers(POST, "/api/tienda/*/pedidos").permitAll()
            .requestMatchers("/tienda", "/tienda/**").permitAll()
            // Catálogo público - solo GETs específicos
            // Fondo blanco: estado y cupo solo para quien gestiona productos (el resultado es del negocio)
            .requestMatchers(GET, "/api/productos/fondo-blanco/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET, "/api/productos/admin/todos").hasAnyRole("ADMIN", "EMPRENDEDOR")
            .requestMatchers(GET, "/api/productos/pos/**").authenticated()
            .requestMatchers(GET, "/api/productos").permitAll()
            .requestMatchers(GET, "/api/productos/destacados").permitAll()
            .requestMatchers(GET, "/api/productos/marca/*").permitAll()
            .requestMatchers(GET, "/api/productos/*/recomendaciones").permitAll()
            .requestMatchers(GET, "/api/productos/*/imagenes").permitAll()
            .requestMatchers(GET, "/api/productos/*/variantes").permitAll()
            .requestMatchers(GET, API_PRODUCTO_POR_ID).permitAll()
            // Stock en tiempo real (SSE) — público; el tenant se infiere del producto, no del caller
            .requestMatchers(GET, "/api/marketplace/productos/*/stock-stream").permitAll()
            // QA5-PC-01: búsqueda y detalle del marketplace son de comprador (públicos, solo productos visibles con stock)
            .requestMatchers(GET, "/api/marketplace/buscar").permitAll()
            .requestMatchers(GET, "/api/marketplace/productos/*").permitAll()
            // Avisame cuando vuelva — público, cualquiera (con cuenta o no) puede suscribirse
            .requestMatchers(POST, "/api/productos/*/avisar-reposicion").permitAll()
            // Gestión de productos — roles de empresa + API keys con scope write:productos
            .requestMatchers(POST,   "/api/productos").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,    API_PRODUCTO_POR_ID).hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PATCH,  "/api/productos/*/visibilidad-catalogo").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, API_PRODUCTO_POR_ID).hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST,   "/api/productos/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // IDOR-vendedor: escrituras de varios segmentos (p. ej. /{id}/imagenes/{imgId}) también exigen rol
            .requestMatchers(PUT,    "/api/productos/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PATCH,  "/api/productos/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, "/api/productos/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // IDOR-02 / IDOR-05: ventas y CRM del negocio, nunca para compradores
            .requestMatchers("/api/ventas", "/api/ventas/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, "ROLE_" + Constants.ROL_EMPRENDEDOR, "pos.usar")
            .requestMatchers("/api/crm/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // SEC-02: stock solo ADMIN/EMPRENDEDOR; la empresa se valida en StockController
            .requestMatchers("/api/stock/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Hallazgo 4 (2026-12-01): extracción de precios con IA y scraper solo para ADMIN/EMPRENDEDOR;
            // la empresa del producto se valida en ExtraccionController (otra tienda → 404)
            .requestMatchers("/api/extraccion/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET, "/api/division-territorial").permitAll()
            .requestMatchers(GET, "/api/categorias").permitAll()
            .requestMatchers(GET, "/api/categorias/**").permitAll()
            .requestMatchers(GET, "/api/convenios/publicos").permitAll()
            .requestMatchers(GET, "/api/homepage/publico").permitAll()
            // Identificación del titular que la ley obliga a publicar en /privacidad y /terminos (solo lectura).
            .requestMatchers(GET, "/api/legal/titular").permitAll()
            .requestMatchers(GET, "/api/marcas/publicas").permitAll()
            .requestMatchers(GET, "/api/planes").permitAll()
            .requestMatchers(GET, "/api/billing/planes").permitAll()
            .requestMatchers("/api/billing/**").authenticated()
            // White label branding y chat público — sin auth
            .requestMatchers(GET,  "/api/public/branding").permitAll()
            .requestMatchers(GET,  "/api/public/ocasiones", "/api/public/ocasiones/*/productos", "/api/public/ocasiones/*/negocios").permitAll()
            // A-2: montos de envío, solo lectura (la escritura es /api/admin/configuracion/envio, ADMIN)
            .requestMatchers(GET,  "/api/public/envio/montos").permitAll()
            .requestMatchers(GET,  "/api/public/envio/cotizar").permitAll()
            .requestMatchers(POST, "/api/public/chat").permitAll()
            .requestMatchers(POST, "/api/public/embudo").permitAll()
            .requestMatchers(POST, "/api/public/shopping-assistant/chat").permitAll()
            .requestMatchers(POST, "/api/public/shopping-assistant/search-by-image").permitAll()
            .requestMatchers(POST, "/api/public/shopping-assistant/feedback").permitAll()
            .requestMatchers(DELETE, "/api/public/shopping-assistant/session/**").permitAll()
            .requestMatchers(GET, "/api/testimonios/producto/*/resenas").permitAll()
            .requestMatchers(POST, "/api/public/solicitud-especial").permitAll()
            .requestMatchers("/api/admin/branding").authenticated()
            // Marketplace de plugins y API keys
            .requestMatchers("/api/admin/plugins/**").authenticated()
            // Executive dashboard
            .requestMatchers("/api/admin/executive/**").authenticated()
            .requestMatchers("/api/admin/inventario/**").authenticated()
            .requestMatchers("/api/admin/ai/**").authenticated()
            // Asesor del negocio (hotclick.asesor.habilitado; apagado = 404 en AsesorFlagFilter). El rol de equipo
            // (dueño, editor, lector, cajero) lo resuelve el servidor en AsesorAccesoResolver; el comprador no entra.
            .requestMatchers("/api/negocio/asesor", "/api/negocio/asesor/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers("/api/tenant/**").authenticated()
            .requestMatchers(POST, "/api/contacto").permitAll()
            // Servicios HOT — fotos y solicitudes son públicas; gestión requiere ADMIN
            .requestMatchers(POST, "/api/servicios/fotos").permitAll()
            // Foto privada de solicitud: responde solo con firma HMAC vigente (SolicitudServicioFotos).
            .requestMatchers(GET,  "/api/servicios/fotos/*").permitAll()
            .requestMatchers(POST, "/api/servicios").permitAll()
            .requestMatchers(GET,    "/api/servicios").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(PUT,    "/api/servicios/*/estado").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(DELETE, "/api/servicios/*").hasRole(Constants.ROL_ADMIN)
            // Encargo desde la búsqueda por foto: crear es público; la bandeja, solo ADMIN de plataforma
            .requestMatchers(POST, "/api/public/encargos-foto").permitAll()
            .requestMatchers("/api/admin/encargos-foto", "/api/admin/encargos-foto/**").hasRole(Constants.ROL_ADMIN)
            .requestMatchers("/api/admin/ocasiones", "/api/admin/ocasiones/**", "/api/admin/productos/*/ocasiones").hasRole(Constants.ROL_ADMIN)
            // Encargos personalizados — público: subir imagen, crear, ver token, checkout
            .requestMatchers(POST, "/api/public/encargos/imagenes").permitAll()
            .requestMatchers(POST, "/api/public/encargos").permitAll()
            .requestMatchers(GET,  "/api/public/encargos/**").permitAll()
            .requestMatchers(POST, "/api/public/encargos/*/checkout").permitAll()
            .requestMatchers(POST, "/api/public/tienda-rapida/**").permitAll()
            // Seguimiento de pedido sin cuenta — solo lectura por token aleatorio (nunca por id)
            .requestMatchers(GET,  "/api/public/pedidos/seguimiento/*").permitAll()
            .requestMatchers(POST, "/api/public/pedidos/seguimiento/*/confirmar-recibido").permitAll()
            // Estado de retiro por token aleatorio — solo {estado, tienda}
            .requestMatchers(GET,  "/api/public/retiro/*").permitAll()
            // Ruta del repartidor por enlace: el token ES la credencial (RepartidorPublicController)
            .requestMatchers(GET,  "/api/repartidor/*").permitAll()
            .requestMatchers(POST, "/api/repartidor/*/pedidos/*/entregado").permitAll()
            .requestMatchers(POST, "/api/repartidor/*/pedidos/*/no-entregado").permitAll()
            // M-QR: cobro por QR de ONVO de una parada (mismo token; un QR por parada por minuto en el servicio)
            .requestMatchers(POST, "/api/repartidor/*/pedidos/*/cobro-qr").permitAll()
            .requestMatchers(POST, "/api/repartidor/*/pedidos/*/cobro-qr/cancelar").permitAll()
            .requestMatchers(GET,  "/api/encargos").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/encargos/*/aprobar").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/encargos/*/rechazar").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // P4-02: el resto de la gestión de encargos (kpis, eventos, fulfillment) también solo vendedor/admin,
            // en el filtro: si no, el @Valid del body responde 400 al comprador antes del @PreAuthorize.
            .requestMatchers("/api/encargos/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Recolección / entrega GAM — vendedor solicita; admin IT cotiza tarifa
            .requestMatchers(POST, "/api/recolecciones").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,  "/api/recolecciones").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/recolecciones/*/tarifa").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(PUT,  "/api/recolecciones/*/rechazar").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(PUT,  "/api/recolecciones/*/cancelar").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Métodos de cobro del vendedor (cuentas SINPE/IBAN/tarjeta referencia)
            .requestMatchers(GET,  "/api/metodos-cobro").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/metodos-cobro").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,  "/api/metodos-cobro/onvo").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/metodos-cobro/onvo/enlace").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/metodos-cobro/*/predeterminado").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/metodos-cobro/*").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Bot Telegram del negocio: vincular / estado / equipo. Webhook admin IT aparte.
            .requestMatchers("/api/telegram/admin/**").hasRole(Constants.ROL_ADMIN)
            .requestMatchers("/api/telegram/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Garantías — mis-garantias y mis-solicitudes: auth; admin: ADMIN
            .requestMatchers(GET, "/api/garantias/solicitudes/mis-solicitudes").authenticated()
            .requestMatchers(GET, "/api/garantias/solicitudes").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT, "/api/garantias/solicitudes/*/estado").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Testimonios — público: GET aprobados; auth: crear + subir imagen; admin: listar todos + moderar
            .requestMatchers(GET, "/api/testimonios/publicos").permitAll()
            .requestMatchers(GET, "/api/testimonios/producto/*/rating").permitAll()
            // Espacio de contenido de las tiendas (hotclick.contenido.enabled; apagado = 404 antes de llegar al controlador).
            // Vendedor: el negocio sale siempre del token. Admin: cola de revisión. Público: solo PUBLICADO de tiendas visibles.
            .requestMatchers("/api/vendedor/contenido", "/api/vendedor/contenido/**")
                .hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers("/api/admin/contenido", "/api/admin/contenido/**").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(GET, "/api/public/contenido").permitAll()
            .requestMatchers(GET, "/api/public/contenido/*").permitAll()
            .requestMatchers(GET, "/api/tienda/*/contenido").permitAll()
            // Blog — público: listado y detalle de publicaciones publicadas
            .requestMatchers(GET, "/api/blog/publico").permitAll()
            .requestMatchers(GET, "/api/blog/publico/*").permitAll()
            .requestMatchers(GET, "/api/testimonios/admin").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(PUT, "/api/testimonios/*/aprobar").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(PUT, "/api/testimonios/*/rechazar").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/reportes-producto").authenticated()
            .requestMatchers("/api/admin/reportes-producto/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_APPROVALS)
            .requestMatchers("/api/admin/soporte/**").hasRole(Constants.ROL_ADMIN)
            // Filtro de imágenes: cola de revisión, solo ADMIN (decisión D3 del dueño)
            .requestMatchers("/api/admin/imagenes/**").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(GET, "/api/admin/moderacion/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_APPROVALS)
            // Carrito abandonado — público (incluye DELETE; el controller valida sessionId)
            .requestMatchers(POST, "/api/cart/abandoned").permitAll()
            .requestMatchers(GET,  "/api/cart/abandoned/recover/**").permitAll()
            .requestMatchers(GET,  "/api/cart/abandoned/session/**").permitAll()
            .requestMatchers(DELETE, "/api/cart/abandoned/**").permitAll()
            // Cotizaciones — enlace público para cliente (sin auth)
            .requestMatchers(GET, "/api/cotizaciones/publica/**").permitAll()
            // Hacienda — consulta de contribuyente (pública, sin auth)
            .requestMatchers(GET, "/api/hacienda/contribuyente/**").permitAll()
            // Proxy de imágenes — público, sin auth
            .requestMatchers(GET, "/api/img").permitAll()
            // Filtro de imágenes: URL estable de una foto en revisión (modo activo). Público, sin datos.
            .requestMatchers(GET, "/api/public/imagenes/*").permitAll()
            // Feeds y sitemap públicos
            .requestMatchers(GET, "/api/public/**").permitAll()
            .requestMatchers(GET, "/sitemap.xml").permitAll()
            // Perfil de empresa — solo lectura para todos los roles de la empresa; escritura solo EMPRENDEDOR
            .requestMatchers(GET,  "/api/empresa/perfil").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/empresa/perfil").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(PUT,  "/api/empresa/perfil/visibilidad").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(PUT,  "/api/empresa/perfil/fiscal").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            // Situación fiscal y comisión efectiva del negocio (empresa siempre de la sesión; escritura del propietario)
            .requestMatchers(GET,  "/api/empresa/fiscal").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/empresa/fiscal/situacion").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/empresa/fiscal/inscripcion").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            // Fase 2 fiscal: factura del negocio a HotClick (empresa de la sesión; subir el XML solo el propietario)
            .requestMatchers(GET,  "/api/empresa/facturas-hotclick").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/empresa/facturas-hotclick/*/xml").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(GET,  "/api/empresa/factura-pedidos").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/empresa/factura-pedidos/*/xml").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/empresa/perfil/cert-p12").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(PUT, "/api/empresa/perfil/pin-cert").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/empresa/perfil/logo").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/empresa/perfil/portada").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            // Apariencia de la tienda (V308): negocio de la sesión; el controlador exige además ser el propietario
            .requestMatchers(GET,    "/api/empresa/apariencia").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(PUT,    "/api/empresa/apariencia").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(POST,   "/api/empresa/apariencia/fondo").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            .requestMatchers(DELETE, "/api/empresa/apariencia/fondo").hasAnyRole(Constants.ROL_EMPRENDEDOR, Constants.ROL_ADMIN)
            // Gestión de equipo — accesible para EMPRENDEDOR de la misma empresa
            .requestMatchers(GET,    "/api/empresa/equipo").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,    "/api/empresa/equipo/invitaciones").hasRole(Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST,   "/api/empresa/equipo").hasRole(Constants.ROL_EMPRENDEDOR)
            // D216: invitar como soporte (token de soporte en escritura = rol EMPRENDEDOR); el controlador exige admin real, 2FA y motivo
            .requestMatchers(POST,   "/api/empresa/equipo/soporte").hasRole(Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,    "/api/empresa/equipo/*/rol").hasRole(Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, "/api/empresa/equipo/*").hasRole(Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST,   "/api/empresa/equipo/invitaciones/*/reenviar").hasRole(Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, "/api/empresa/equipo/invitaciones/*").hasRole(Constants.ROL_EMPRENDEDOR)
            // Sucursales (Negocio Plus) — ADMIN / EMPRENDEDOR; aislamiento por CompanyScope
            .requestMatchers(GET,  "/api/sucursales").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/sucursales").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,  "/api/sucursales/*").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, "/api/sucursales/*").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Digitalización de inventario (paquetes) — ADMIN only
            .requestMatchers("/api/inventario/**").hasRole(Constants.ROL_ADMIN)
            // Security Center — ADMIN only
            .requestMatchers("/api/security/**").hasRole(Constants.ROL_ADMIN)
            // Observabilidad — ADMIN only
            .requestMatchers("/api/admin/observabilidad/**").hasRole(Constants.ROL_ADMIN)
            // Auditoría admin (solo lectura) — ADMIN only
            .requestMatchers("/api/admin/auditorias/**").hasRole(Constants.ROL_ADMIN)
            // Billing de plataforma — ADMIN only (distinto de /api/billing self-serve)
            .requestMatchers("/api/admin/billing/**").hasRole(Constants.ROL_ADMIN)
            .requestMatchers("/api/admin/consola/**").hasRole(Constants.ROL_ADMIN)
            // Base fiscal: reglas fiscales de la plataforma — ADMIN only
            .requestMatchers("/api/admin/configuracion/fiscal").hasRole(Constants.ROL_ADMIN)
            // Base fiscal: verificación de la inscripción en Hacienda — solo ADMIN (el staff con global.companies no)
            .requestMatchers("/api/admin/empresas/fiscal/pendientes").hasRole(Constants.ROL_ADMIN)
            .requestMatchers("/api/admin/empresas/*/fiscal").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/admin/empresas/*/fiscal/verificar").hasRole(Constants.ROL_ADMIN)
            .requestMatchers(POST, "/api/admin/empresas/*/fiscal/reconsultar").hasRole(Constants.ROL_ADMIN)
            // Fase 2 fiscal: facturas que los negocios le emiten a HotClick — solo ADMIN
            .requestMatchers("/api/admin/facturas-negocio", "/api/admin/facturas-negocio/**").hasRole(Constants.ROL_ADMIN)
            // Fase 5 Contador IA: solo ADMIN de plataforma (el servicio además rechaza la impersonación)
            .requestMatchers("/api/admin/contador/**").hasRole(Constants.ROL_ADMIN)

            // Staff por permiso global.* (ADMIN tiene todos; SUPPORT/FINANCE/TRUST el suyo)
            .requestMatchers("/api/admin/empresas/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_COMPANIES)
            .requestMatchers("/api/admin/solicitudes-aprobacion/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_APPROVALS)
            .requestMatchers("/api/admin/payouts/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_METRICS)
            // QA2-área2: pagos de plataforma, ADMIN o staff global.metrics; EMPRENDEDOR y su equipo, 403.
            .requestMatchers("/api/admin/pagos", "/api/admin/pagos/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_METRICS)
            .requestMatchers(GET, "/api/admin/embudo").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_METRICS)
            .requestMatchers("/api/admin/d105/**").hasAnyAuthority(
                "ROLE_" + Constants.ROL_ADMIN, Constants.PERM_GLOBAL_METRICS)
            .requestMatchers("/api/auth/seleccionar-empresa").permitAll()
            .requestMatchers("/api/auth/mis-negocios").authenticated()
            .requestMatchers("/api/auth/cambiar-negocio").authenticated()
            .requestMatchers("/api/auth/nuevo-negocio").authenticated()
            // P9-01/SEG-3: /api/admin/** es ADMIN por defecto. Lista blanca explícita de lo que un
            // EMPRENDEDOR puede usar, siempre acotado a su empresa en el controlador (CompanyScope).
            // Agregar una ruta acá exige que el controlador filtre por empresa; ver AdminRutasRolTest.
            .requestMatchers(GET,  "/api/admin/dashboard").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers("/api/admin/ads/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,  "/api/admin/configuracion/comision").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,  "/api/admin/configuracion/comision/sugerido").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers("/api/admin/asignar/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,  "/api/admin/finanzas/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/admin/importar/**").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/admin/productos/generar-ia").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/admin/reset-datos").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // seg-altos-2 (c): cómo confirma el borrado (contraseña o código por correo para cuentas SSO)
            .requestMatchers(GET, "/api/admin/reset-confirmacion").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST, "/api/admin/reset-codigo").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Resto de /api/admin/** (plataforma) — solo ADMIN
            // Revisión de confirmaciones manuales de SINPE del POS: ADMIN y EMPRENDEDOR, acotado a su empresa
            .requestMatchers(GET, com.hotclick.controller.AdminPosSinpeController.RUTA)
                .hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers("/api/admin/**").hasRole(Constants.ROL_ADMIN)
            // Pedidos admin — ADMIN, EMPRENDEDOR
            // Pedidos — roles de empresa + API keys con scope read:pedidos o write:pedidos
            .requestMatchers(GET,    "/api/pedidos").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(GET,    "/api/pedidos/pendientes").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST,   "/api/pedidos/manual").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,    "/api/pedidos/*/estado").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,    "/api/pedidos/*/guia").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(PUT,    "/api/pedidos/*/envio").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(DELETE, "/api/pedidos/*").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            .requestMatchers(POST,   "/api/pedidos/*/notificar").hasAnyRole(Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR)
            // Lista de usuarios — solo admin (perfil propio y actualización siguen autenticados)
            .requestMatchers(GET, "/api/usuarios").hasRole(Constants.ROL_ADMIN)
            // Todas las demás rutas /api/** requieren autenticación
            .requestMatchers("/api/**").authenticated()
            // Rutas del SPA React (frontend)
            .requestMatchers("/error", "/error/**").permitAll()
            // Landing estática de demo para negocios (LandingParaNegociosController + static/para-negocios): solo lectura.
            .requestMatchers(GET, "/para-negocios", "/para-negocios/**").permitAll()
            .requestMatchers("/sw.js", "/manifest.webmanifest", "/workbox-*.js",
                "/registerSW.js", "/vite.svg", "/robots.txt", "/llms.txt", "/opensearch.xml").permitAll()
            // Íconos de los correos (EmailLayoutHelper): públicos para Gmail. Antes daban 401, y como el
            // service worker los precacheaba, su instalación fallaba en todas las páginas (QA-PROD-2).
            .requestMatchers(GET, "/email/*.png").permitAll()
            // LAN-5: fotos de public/servicios daban 401. Las de /emprende se retiraron con esa landing.
            .requestMatchers(GET, "/servicios/*").permitAll()
            .requestMatchers("/", "/*.html", "/*.ico", "/*.jpg", "/*.jpeg", "/*.png",
                "/*.svg", "/*.webp", "/favicon.ico", "/pages/**", "/css/**", "/js/**",
                "/images/**", "/assets/**", "/brand/**", "/admin/**",
                "/visitante", "/visitante/**", "/emprendedor", "/emprendedor/**",
                "/pyme", "/pyme/**", "/negocio-plus", "/negocio-plus/**",
                "/prototipo", "/prototipo/**",
                // Páginas del panel de plataforma (solo HTML del SPA): los datos van por /api/admin/**, que sigue ADMIN.
                "/plataforma", "/plataforma/**",
                // Caja registradora (POS) fuera de /admin: /caja, /caja/caja y /caja/historial. Solo el HTML del SPA
                // (QA B-10: abrir o recargar /caja daba 401 y pantalla en blanco); los datos van por /api/pos/**.
                "/caja", "/caja/**",
                // Direcciones viejas de la caja: solo redirigen a /caja (SpaController).
                "/pos", "/pos/", "/pos/caja", "/pos/caja/", "/pos/historial", "/pos/historial/",
                "/nosotros", "/productos", "/productos/**", "/descubri", "/categorias", "/categoria/*", "/marca/*", "/ocasion/*", "/buscar/foto", "/informacion", "/contacto",
                "/carrito", "/login", "/logout", "/recuperar-contrasena", "/equipo/invitacion", "/equipo/invitacion/*", "/registro", "/registro-empresa", "/perfil", "/perfil/**", "/mis-pedidos",
                "/wishlist", "/blog", "/blog/**", "/emprende",
                "/para-emprendedores", "/para-emprendedores/", "/para-pymes", "/negocio-plus-plan", "/planes", "/vender",
                "/emprendimientos", "/emprendimientos/*", "/negocios",
                "/comprar", "/comprar/**",
                "/tiendas", "/tiendas/**",
                "/404",
                "/seleccionar-negocio", "/mode-select", "/registrar-negocio",
                "/sso-callback", "/sso-complete",
                "/checkout", "/pago/exito", "/pago/cancelado",
                "/ayuda", "/registro-empresa/activar-plan",
                "/pos/pago", "/pos/pago/**",
                "/recuperar-carrito", "/recuperar-carrito/**",
                "/seguimiento/*",
                "/servicios", "/servicios/**",
                "/admin/empresas", "/admin/empresas/**",
                "/admin/equipo", "/admin/aprobaciones",
                "/admin/mi-empresa", "/admin/security",
                "/admin/billing", "/admin/billing/**",
                "/admin/offline", "/admin/offline/**",
                "/checkout/qr", "/checkout/qr/**").permitAll()
            // Visitante (aprobado 2-oct-2026): páginas públicas en entrada directa y fallback SPA para el 404.
            // Van después de "/api/**" y de todas las reglas de rol, así que no cambian ninguna.
            .requestMatchers(SpaVisitanteFallback.RUTAS_PUBLICAS_VISITANTE).permitAll()
            .requestMatchers(SpaVisitanteFallback.NAVEGACION_VISITANTE).permitAll()
            .anyRequest().authenticated();
    }
}
