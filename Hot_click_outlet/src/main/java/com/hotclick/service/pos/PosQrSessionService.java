package com.hotclick.service.pos;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class PosQrSessionService {

    /** Minutos que dura un cobro por QR. El texto «vencido» del comprador lo recibe en {@code vigenciaMinutos}. */
    public static final int VIGENCIA_MINUTOS = 30;

    private static final Logger log = LoggerFactory.getLogger(PosQrSessionService.class);

    @Autowired private PosQrSesionRepository posQrRepo;
    @Autowired private UsuarioRepository     usuarioRepo;
    @Autowired private EmpresaRepository     empresaRepo;
    @Autowired private ProductoRepository    productoRepo;
    @Autowired private TurnoCajaRepository   turnoCajaRepo;
    @Autowired private BodegaRepository      bodegaRepo;
    @Autowired(required = false) private PosSinpeOnvoService sinpeOnvo;
    @Autowired private PosQrStockReserva stockReserva;
    @Autowired private com.hotclick.controller.crm.CrmAccessGuard crmAccessGuard;

    void setSinpeOnvoParaTest(PosSinpeOnvoService s) { this.sinpeOnvo = s; }
    @Autowired(required = false) private PosTarjetaOnvoService tarjetaOnvo;
    void setTarjetaOnvoParaTest(PosTarjetaOnvoService t) { this.tarjetaOnvo = t; }

    private final ObjectMapper mapper = new ObjectMapper();


    @Transactional
    public PosQrSesion crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                            String metodoPago, List<Map<String, Object>> items,
                            String notas, Long clienteId, Long bodegaId) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, null, items, notas, clienteId, bodegaId);
    }

    /**
     * @param metodosPago métodos que la caja deja elegir al cliente (null = solo {@code metodoPago}).
     */
    @Transactional
    @SuppressWarnings("java:S107") // parámetros del cobro POS; un DTO no aporta para un solo llamador
    public PosQrSesion crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                            String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                            String notas, Long clienteId, Long bodegaId) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, metodosPago, items, notas, clienteId, bodegaId, false);
    }

    /** @param facturaElectronica M4: en régimen simplificado el QR cobra precio + IVA. */
    /**
     * Solo un cliente de la cartera del negocio puede ir en la sesión QR. Inexistente y ajeno dan el mismo 404
     * de texto fijo (mismo contrato que la venta directa) para no revelar qué ids existen.
     */
    void exigirClienteDeLaCartera(Long clienteId, Long empresaId) {
        if (clienteId == null || Constants.ID_USUARIO_MOSTRADOR.equals(clienteId)) return;
        Usuario cliente = usuarioRepo.findById(clienteId).orElse(null);
        if (cliente == null || !crmAccessGuard.clientePerteneceAEmpresa(cliente, empresaId)) {
            throw new RecursoNoEncontradoException("Cliente no encontrado");
        }
    }

    /**
     * La venta se registra después de cobrar ({@link PosQrPedidoFactory#resolverBodega}): la bodega se revisa antes,
     * con la misma regla, para no generar un QR cuya venta no se podría guardar.
     */
    private void exigirBodegaParaLaVenta(Long bodegaId, Long empresaId) {
        if (bodegaId != null) {
            PosProductoDeEmpresa.ocultandoExistenciaBodega(
                bodegaRepo.findById(bodegaId).orElse(null), bodegaId, empresaId);
        } else if (bodegaRepo.findByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO).isEmpty()) {
            throw new IllegalStateException("No hay bodega configurada");
        }
    }

    @Transactional
    @SuppressWarnings("java:S107")
    public PosQrSesion crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                            String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                            String notas, Long clienteId, Long bodegaId, boolean facturaElectronica) {
        return crearSesion(usuarioId, empresaId, turnoId, metodoPago, metodosPago, items, notas, clienteId, bodegaId,
            facturaElectronica, null);
    }

    /** @param receptor receptor de la factura (ya validado); solo se guarda si {@code facturaElectronica}. */
    @Transactional
    @SuppressWarnings("java:S107")
    public PosQrSesion crearSesion(Long usuarioId, Long empresaId, Long turnoId,
                            String metodoPago, Object metodosPago, List<Map<String, Object>> items,
                            String notas, Long clienteId, Long bodegaId, boolean facturaElectronica,
                            ReceptorFactura receptor) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("El carrito no puede estar vacío");
        }
        // Tope de líneas ANTES de cualquier lectura de stock o de la base.
        if (items.size() > PaymentCheckoutRequest.MAX_ITEMS) {
            throw new IllegalArgumentException(PosVentaService.MENSAJE_MAX_LINEAS_POS);
        }
        if (!PosQrMetodos.SINPE.equals(metodoPago) && !PosQrMetodos.TARJETA.equals(metodoPago)) {
            throw new IllegalArgumentException("Método de pago debe ser SINPE o TARJETA");
        }
        List<String> habilitados = PosQrMetodos.normalizar(metodosPago, metodoPago);
        // Caja que solo cobra tarjeta: sin ONVO disponible no se genera un QR que el cliente no podría pagar.
        if (habilitados.equals(List.of(PosQrMetodos.TARJETA)) && tarjetaOnvo != null && !tarjetaOnvo.disponible()) {
            throw new IllegalStateException(MSG_TARJETA_NO_DISPONIBLE);
        }
        exigirItemsDelNegocio(empresaId, items);

        Usuario usuario  = usuarioRepo.findById(usuarioId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario", usuarioId));
        Empresa empresa  = empresaRepo.findById(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa", empresaId));
        exigirNegocioAprobado(empresa);
        exigirClienteDeLaCartera(clienteId, empresaId);
        exigirBodegaParaLaVenta(bodegaId, empresaId);

        int total = 0;
        List<com.hotclick.service.hacienda.CalculadoraIva.Linea> lineasIva = new java.util.ArrayList<>();
        for (Map<String, Object> item : items) {
            Long productoId = productoIdDe(item);
            int cantidad = cantidadDe(item);
            var producto = PosProductoDeEmpresa.ocultandoExistencia(
                productoRepo.findById(productoId).orElse(null), productoId, empresaId);
            PosVentaService.exigirVendiblePorPos(producto);
            Integer precioObj = producto.getPrecioEfectivo();
            if (precioObj == null) {
                throw new IllegalStateException("Producto sin precio de venta: " + productoId);
            }
            int precio = precioObj;
            item.put("precioUnitario", precio);
            total = Math.addExact(total, Math.multiplyExact(precio, cantidad));
            lineasIva.add(new com.hotclick.service.hacienda.CalculadoraIva.Linea(precio, cantidad, producto.getPorcentajeIva()));
        }
        int impuesto = com.hotclick.service.hacienda.MontoExacto.aInt(
            com.hotclick.service.hacienda.CalculadoraIva.ivaACobrar(empresa, facturaElectronica, lineasIva, 0));
        total = Math.addExact(total, impuesto);

        PosQrSesion sesion = new PosQrSesion();
        sesion.setToken(UUID.randomUUID().toString().replace("-", ""));
        sesion.setEmpresa(empresa);
        sesion.setUsuario(usuario);
        sesion.setClienteId(clienteId);
        sesion.setBodegaId(bodegaId);
        sesion.setTotal(total);
        sesion.setFacturaElectronica(facturaElectronica);
        if (facturaElectronica && receptor != null) {
            sesion.setReceptorFactura(receptor.tipo(), receptor.identificacion(), receptor.nombre(), receptor.correo());
        }
        sesion.setMontoImpuesto(impuesto);
        sesion.setMetodoPago(metodoPago);
        sesion.setMetodosHabilitados(PosQrMetodos.aCsv(habilitados));
        sesion.setEstado("PENDIENTE");
        sesion.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        sesion.setFechaExpiracion(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(VIGENCIA_MINUTOS));
        sesion.setNotas(notas);

        if (turnoId != null) {
            turnoCajaRepo.findById(turnoId).ifPresent(sesion::setTurno);
        }

        // ALTO 2: el stock queda reservado mientras el cliente paga; sin stock no se genera el QR.
        stockReserva.reservar(sesion, items, LocalDateTime.now(Constants.ZONA_CR));

        try {
            sesion.setItemsJson(mapper.writeValueAsString(items));
        } catch (Exception e) {
            throw new IllegalStateException("Error serializando items", e);
        }

        PosQrSesion saved = posQrRepo.save(sesion);
        // open-in-view=false: respuestaCajero lee empresa LAZY en el mismo request.
        Hibernate.initialize(saved.getEmpresa());
        log.info("[POS-QR] Sesión {} creada por usuario={} empresa={} método={} total={}",
            PosQrVentaService.mascararToken(saved.getToken()), usuarioId, empresaId, metodoPago, total);
        return saved;
    }

    public static final String MSG_NO_APROBADO = com.hotclick.service.payment.CobroNegocioGuard.MSG_NO_APROBADO;

    /** NP-13: delega en el guard neutral de pasarela. */
    static void exigirNegocioAprobado(Empresa empresa) {
        com.hotclick.service.payment.CobroNegocioGuard.exigirNegocioAprobado(empresa);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getInfoPublica(String token) {
        PosQrSesion sesion = findSesionActiva(token);
        Empresa empresa = exigirEmpresa(sesion);

        List<Map<String, Object>> items;
        try {
            items = mapper.readValue(sesion.getItemsJson(), new TypeReference<>() {});
        } catch (Exception e) {
            items = List.of();
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("token",        sesion.getToken());
        r.put("estado",       sesion.getEstado());
        r.put("metodoPago",   sesion.getMetodoPago());
        r.put("metodosHabilitados", PosQrMetodos.deSesion(sesion));
        r.put("numeroCobro",  PosQrMetodos.numeroCobro(sesion));
        r.put("caja",         nombreCaja(sesion));
        r.put("total",        sesion.getTotal());
        r.put("items",        items);
        r.put("expiracion",   sesion.getFechaExpiracion().toString());
        r.put("vigenciaMinutos", VIGENCIA_MINUTOS);
        r.put("empresaNombre", empresa.getNombreComercial() != null
            ? empresa.getNombreComercial() : empresa.getNombreEmpresa());
        r.put("logoUrl",      empresa.getLogoUrl());
        r.put("colorPrimario", empresa.getColorPrimario());
        // SINPE por ONVO: destino de config y el monto exacto (total). Sin referencia inventada.
        r.put("sinpeNumero",  destinoSinpe(sesion));
        r.put("tarjetaDisponible", PosQrMetodos.habilitado(sesion, PosQrMetodos.TARJETA)
            && tarjetaOnvo != null && tarjetaOnvo.disponible());
        return r;
    }

    /**
     * Comprobante del cobro ya pagado (Figma `29:1888` "Ver comprobante").
     * Solo existe con estado PAGADO; el token es el mismo secreto del QR.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getComprobante(String token) {
        PosQrSesion sesion = posQrRepo.findByToken(token)
            .orElseThrow(() -> new NoSuchElementException("QR no encontrado"));
        if (!"PAGADO".equals(sesion.getEstado())) {
            throw new IllegalStateException("El cobro todavía no está pagado");
        }
        Empresa empresa = exigirEmpresa(sesion);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("numeroCobro",   PosQrMetodos.numeroCobro(sesion));
        r.put("empresaNombre", empresa.getNombreComercial() != null
            ? empresa.getNombreComercial() : empresa.getNombreEmpresa());
        r.put("logoUrl",       empresa.getLogoUrl());
        r.put("caja",          nombreCaja(sesion));
        r.put("metodoPago",    sesion.getMetodoPago());
        r.put("total",         sesion.getTotal());
        r.put("items",         itemsDe(sesion));
        LocalDateTime fecha = sesion.getFechaPago() != null ? sesion.getFechaPago() : sesion.getFechaCreacion();
        r.put("fechaPago",     fecha != null ? fecha.toString() : null);
        r.put("referencia",    sesion.getToken().substring(0, 8).toUpperCase(Locale.ROOT));
        return r;
    }

    private List<Map<String, Object>> itemsDe(PosQrSesion sesion) {
        try {
            return mapper.readValue(sesion.getItemsJson(), new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Nombre de la caja que cobra: la bodega/sucursal del POS, si la hay. */
    String nombreCaja(PosQrSesion sesion) {
        if (sesion == null || sesion.getBodegaId() == null || bodegaRepo == null) return null;
        Long empresaId = sesion.getEmpresa() != null ? sesion.getEmpresa().getId() : null;
        return bodegaRepo.findById(sesion.getBodegaId())
            .filter(b -> empresaId == null || empresaId.equals(b.getEmpresaId()))
            .map(Bodega::getNombreBodega)
            .filter(PosQrSessionService::tieneTexto)
            .orElse(null);
    }

    public Map<String, Object> respuestaCajero(PosQrSesion sesion) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("token", sesion.getToken());
        r.put("total", sesion.getTotal());
        r.put("metodoPago", sesion.getMetodoPago());
        r.put("metodosHabilitados", PosQrMetodos.deSesion(sesion));
        r.put("expiracion", sesion.getFechaExpiracion().toString());
        exigirEmpresa(sesion);
        r.put("sinpeNumero", destinoSinpe(sesion));
        return r;
    }

    static Empresa exigirEmpresa(PosQrSesion sesion) {
        Empresa empresa = sesion.getEmpresa();
        if (empresa == null) {
            throw new RecursoNoEncontradoException("Empresa de la sesión QR", sesion.getToken());
        }
        return empresa;
    }

    /**
     * Destino SINPE Móvil de ONVO (config {@code onvo.sinpe-destino}) si la sesión acepta SINPE y ONVO puede cobrar.
     * Nunca el teléfono ni el WhatsApp del negocio. "" = SINPE no disponible (fail-closed).
     */
    String destinoSinpe(PosQrSesion sesion) {
        if (!PosQrMetodos.habilitado(sesion, PosQrMetodos.SINPE) || sinpeOnvo == null) return "";
        return sinpeOnvo.destinoDisponible();
    }

    private void exigirItemsDelNegocio(Long empresaId, List<Map<String, Object>> items) {
        for (Map<String, Object> item : items) {
            Long productoId = productoIdDe(item);
            // MEDIO-2 (#428): inexistente y de otro negocio dan el mismo 404 de texto fijo (antes: 404 con id vs 400).
            PosProductoDeEmpresa.ocultandoExistenciaDeDueno(
                productoRepo.findEmpresaIdById(productoId).orElse(null), productoId, empresaId);
        }
    }

    static Long productoIdDe(Map<String, Object> item) {
        Object raw = item.get("productoId");
        if (raw instanceof Number n) return n.longValue();
        if (raw instanceof String texto && !texto.isBlank()) {
            try {
                return Long.parseLong(texto.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Cada ítem necesita productoId");
            }
        }
        throw new IllegalArgumentException("Cada ítem necesita productoId");
    }

    /** Tope por línea: un cero o un negativo restaría del total del QR y sumaría stock al vender. */
    static final int MAX_CANTIDAD_POS = 999;

    static int cantidadDe(Map<String, Object> item) {
        int cantidad = enteroDe(item, "cantidad", 1);
        if (cantidad < 1 || cantidad > MAX_CANTIDAD_POS) {
            throw new IllegalArgumentException("La cantidad debe estar entre 1 y " + MAX_CANTIDAD_POS);
        }
        return cantidad;
    }

    static int enteroDe(Map<String, Object> item, String clave, int defecto) {
        Object raw = item.get(clave);
        if (raw == null) return defecto;
        if (raw instanceof Number n) return n.intValue();
        if (raw instanceof String texto && !texto.isBlank()) {
            try {
                return Integer.parseInt(texto.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Valor inválido en " + clave);
            }
        }
        return defecto;
    }

    public static Long longOpcional(Object raw) {
        if (raw instanceof Number n) return n.longValue();
        if (raw instanceof String texto && !texto.isBlank()) {
            try {
                return Long.parseLong(texto.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private static boolean tieneTexto(String valor) {
        return valor != null && !valor.isBlank();
    }

    @Transactional
    public void cancelar(String token, Long empresaId) {
        PosQrSesion sesion = posQrRepo.findByToken(token)
            .orElseThrow(() -> new NoSuchElementException("Sesión no encontrada"));
        if (!exigirEmpresa(sesion).getId().equals(empresaId)) {
            throw new SecurityException("No autorizado");
        }
        // Ya cerrada sin cobro: nada que cancelar (idempotente para la caja).
        if (cerradaSinCobro(sesion)) return;
        if (!PosQrSesion.ESTADO_PENDIENTE.equals(sesion.getEstado())) {
            // B1: una sesión PAGADO (con venta) o en reembolso no pasa a CANCELADO.
            throw new IllegalStateException(MSG_NO_CANCELABLE);
        }
        if (PosSinpeOnvoService.esIntentOnvo(sesion.getStripeSessionId())
                && (sinpeOnvo == null || !sinpeOnvo.cancelarIntent(sesion))) {
            // Sin cancelar el intent en ONVO la transferencia podría entrar igual: no se da por cancelado.
            throw new IllegalStateException("No se pudo cancelar el cobro SINPE en ONVO; reintentá en unos segundos.");
        }
        if (PosTarjetaOnvoService.esCheckoutOnvo(sesion.getStripeSessionId())
                && (tarjetaOnvo == null || !tarjetaOnvo.cerrar(sesion))) {
            // Sin expirar el checkout en ONVO el cliente podría pagar igual: no se da por cancelado.
            throw new IllegalStateException("No se pudo cancelar el pago con tarjeta en ONVO; reintentá en unos segundos.");
        }
        // Un pago pudo cerrar la sesión después de leerla: el cambio es condicional para no pisarlo.
        if (posQrRepo.cancelarSiPendiente(sesion.getId()) != 1) {
            throw new IllegalStateException(MSG_NO_CANCELABLE);
        }
        sesion.setEstado(PosQrSesion.ESTADO_CANCELADO);
        sesion.limpiarReceptorFactura();
        posQrRepo.save(sesion);
        // N-041: cancelar devuelve el stock reservado ya, una sola vez (la marca atómica evita doble liberación con el barrido).
        if (sesion.isStockReservado() && stockReserva != null) {
            stockReserva.liberar(sesion, PosQrStockReserva.itemsDe(sesion));
        }
    }

    /** Cerrada sin cobro: cancelada por la caja o vencida. */
    private static boolean cerradaSinCobro(PosQrSesion sesion) {
        return PosQrSesion.ESTADO_CANCELADO.equals(sesion.getEstado())
            || PosQrSesion.ESTADO_EXPIRADO.equals(sesion.getEstado());
    }

    public PosQrSesion findSesionActiva(String token) {
        PosQrSesion sesion = posQrRepo.findByToken(token)
            .orElseThrow(() -> new NoSuchElementException("QR no encontrado"));
        if (cerradaSinCobro(sesion)) {
            throw new NoSuchElementException("El QR ha expirado o fue cancelado");
        }
        if (LocalDateTime.now(Constants.ZONA_CR).isAfter(sesion.getFechaExpiracion())
                && PosQrSesion.ESTADO_PENDIENTE.equals(sesion.getEstado())) {
            if (PosSinpeOnvoService.esIntentOnvo(sesion.getStripeSessionId())
                    || PosTarjetaOnvoService.esCheckoutOnvo(sesion.getStripeSessionId())) {
                // El intent ONVO sigue abierto hasta que se cancele: lo expira el barrido/estado tras cancelarlo.
                throw new NoSuchElementException("El QR ha expirado");
            }
            sesion.setEstado(PosQrSesion.ESTADO_EXPIRADO);
            sesion.limpiarReceptorFactura();
            posQrRepo.save(sesion);
            throw new NoSuchElementException("El QR ha expirado");
        }
        return sesion;
    }

    public static final String MSG_TARJETA_NO_DISPONIBLE = PosTarjetaOnvoService.MSG_NO_DISPONIBLE;
    static final String MSG_NO_CANCELABLE = "Este cobro ya no está pendiente; no se puede cancelar.";

    public ObjectMapper getMapper() {
        return mapper;
    }
}
