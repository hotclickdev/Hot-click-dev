package com.hotclick.service.payment;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.StorefrontPedidoDTO;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.service.TurnstileFormGuard;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Defensas del checkout de invitado (SEG-F / P6-01 y PAG-4 / QA-CONC-2), fuera de la transacción:
 * <ol>
 *   <li><b>Turnstile</b> opcional: solo si {@code hotclick.checkout.turnstile.habilitado=true}; sin claves
 *       {@link TurnstileFormGuard} deja pasar (fail-open del proyecto).</li>
 *   <li><b>Idempotencia</b>: header {@code Idempotency-Key} o, si falta, huella de IP + correo + carrito.
 *       Dos POST iguales dentro de {@code ventana-idempotencia-seg} devuelven la misma respuesta y crean un solo pedido.</li>
 *   <li><b>Cupo de reservas</b>: por IP y por correo, unidades en pedidos todavía pendientes de pago dentro de
 *       {@code ventana-minutos}; y tope de unidades por producto en un solo checkout. Excedido → 429.</li>
 * </ol>
 * Estado en memoria por instancia (hoy una sola en Lightsail), igual que {@link ReservaAntiBotService}.
 * La compra con cuenta usa solo la idempotencia ({@link #ejecutarConCuenta}).
 */
@Service
public class GuestCheckoutGuard {

    public static final String MSG_CUPO = "Llegaste al máximo de unidades reservadas sin pagar. Pagá o cancelá un pedido pendiente e intentá de nuevo.";
    public static final String MSG_YA_NO_PENDIENTE = "Ese pedido ya no está pendiente de pago. Revisá tu correo o empezá una compra nueva.";
    public static final String MSG_TOPE_PRODUCTO = "Como invitado podés reservar hasta %d unidades de un mismo producto. Iniciá sesión para comprar más.";
    private static final Set<String> PENDIENTES = Set.of(
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PENDIENTE_APROBACION);
    private static final int MAX_CLAVES = 100_000;

    private final TurnstileFormGuard turnstile;
    private final ClientIpResolver ipResolver;
    private final PedidoRepository pedidoRepository;

    @Value("${hotclick.checkout.turnstile.habilitado:false}")
    private boolean turnstileHabilitado = false;
    @Value("${hotclick.checkout.invitado.max-unidades-por-producto:3}")
    private int maxPorProducto = 3;
    @Value("${hotclick.checkout.invitado.max-unidades-pendientes:6}")
    private int maxPendientes = 6;
    @Value("${hotclick.checkout.invitado.ventana-minutos:30}")
    private int ventanaMinutos = 30;
    @Value("${hotclick.checkout.invitado.ventana-idempotencia-seg:120}")
    private int ventanaIdemSeg = 120;

    private volatile Clock clock = Clock.systemUTC();

    record Reserva(Instant cuando, Long pedidoId, int unidades) {}
    record Resultado(ResponseEntity<ResponseDTO> respuesta, Long pedidoId) {}
    record EnCurso(Instant cuando, CompletableFuture<Resultado> resultado) {}

    private final Map<String, Deque<Reserva>> reservas = new ConcurrentHashMap<>();
    private final Map<String, EnCurso> idempotencia = new ConcurrentHashMap<>();

    /** Tope por producto para invitados (solo lectura, lo publica /api/public/checkout-config). */
    public int getMaxPorProducto() { return maxPorProducto; }

    public GuestCheckoutGuard(TurnstileFormGuard turnstile, ClientIpResolver ipResolver, PedidoRepository pedidoRepository) {
        this.turnstile = turnstile;
        this.ipResolver = ipResolver;
        this.pedidoRepository = pedidoRepository;
    }

    /** Solo tests. */
    void setClock(Clock clock) { this.clock = Objects.requireNonNull(clock); }
    /** Solo tests. */
    void setTurnstileHabilitado(boolean v) { this.turnstileHabilitado = v; }

    public ResponseEntity<ResponseDTO> ejecutar(PaymentCheckoutRequest req, HttpServletRequest http,
                                                Supplier<ResponseEntity<ResponseDTO>> checkout) {
        if (turnstileHabilitado && !turnstile.verificado(req.getTurnstileToken(), http)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(TurnstileFormGuard.MSG_ANTI_BOT));
        }
        String ip = http != null ? ipResolver.resolve(http) : null;
        String correo = req.getGuestEmail() != null ? req.getGuestEmail().trim().toLowerCase(Locale.ROOT) : "";
        String clave = claveIdempotencia(http, ip, correo, req);
        Map<Long, Integer> porProducto = new java.util.HashMap<>();
        for (PaymentCheckoutRequest.ItemDTO i : req.getItems() != null ? req.getItems() : List.<PaymentCheckoutRequest.ItemDTO>of()) {
            int c = i.getCantidad() != null ? i.getCantidad() : 0;
            if (i.getProductoId() != null) porProducto.merge(i.getProductoId(), c, Integer::sum);
        }
        return idempotente(clave, () -> conCupo(porProducto, ip, correo, checkout, GuestCheckoutGuard::pedidoIdPago));
    }

    /**
     * Compra con cuenta: un intento de compra = una clave (header {@code X-Idempotency-Key}). La clave vale solo para
     * esa cuenta y esa ruta. Sin Turnstile ni topes de invitado; sin clave válida se compra como siempre.
     */
    public ResponseEntity<ResponseDTO> ejecutarConCuenta(String cuenta, String ruta, String claveIntento,
                                                         Supplier<ResponseEntity<ResponseDTO>> checkout) {
        if (claveIntento == null || claveIntento.isBlank() || claveIntento.length() > 128) return checkout.get();
        String clave = "c:" + sha(cuenta + '\n' + ruta + '\n' + claveIntento.trim());
        return idempotente(clave, () -> {
            ResponseEntity<ResponseDTO> r = checkout.get();
            return new Resultado(r, pedidoIdPago(r));
        });
    }

    /**
     * H1 (S1-56): pedido de invitado de la tienda propia (POST /api/tienda/{slug}/pedidos). Mismos topes
     * (unidades por producto, unidades pendientes por IP y por correo en la ventana) e idempotencia que el
     * checkout del marketplace; sin Turnstile porque ese formulario no lo envía.
     */
    public ResponseEntity<ResponseDTO> ejecutarTienda(Long empresaId, StorefrontPedidoDTO dto, HttpServletRequest http,
                                                      Supplier<ResponseEntity<ResponseDTO>> checkout,
                                                      Supplier<Long> pedidoCreado) {
        String ip = http != null ? ipResolver.resolve(http) : null;
        String correo = dto.getCorreoCliente() != null ? dto.getCorreoCliente().trim().toLowerCase(Locale.ROOT) : "";
        Map<Long, Integer> porProducto = new java.util.HashMap<>();
        if (dto.getItems() != null) {
            for (StorefrontPedidoDTO.ItemDTO i : dto.getItems()) {
                if (i != null && i.productoId() != null) porProducto.merge(i.productoId(), i.cantidad(), Integer::sum);
            }
        }
        String header = http != null ? http.getHeader("Idempotency-Key") : null;
        String clave;
        if (header != null && !header.isBlank() && header.length() <= 128) {
            clave = "t:" + empresaId + ":k:" + header.trim();
        } else {
            StringBuilder sb = new StringBuilder("tienda|").append(empresaId).append('|').append(ip).append('|')
                .append(correo).append('|').append(dto.getMetodoPago()).append('|').append(dto.getMetodoEnvio()).append('|');
            new java.util.TreeMap<>(porProducto).forEach((k, v) -> sb.append(k).append('x').append(v).append(';'));
            clave = "t:" + sha(sb.toString());
        }
        return idempotente(clave, () -> conCupo(porProducto, ip, correo, checkout,
            r -> r.getStatusCode().is2xxSuccessful() ? pedidoCreado.get() : null));
    }

    private ResponseEntity<ResponseDTO> idempotente(String clave, Supplier<Resultado> compra) {
        Instant ahora = clock.instant();
        purgarIdempotencia(ahora);
        CompletableFuture<Resultado> mio = new CompletableFuture<>();
        EnCurso nuevo = new EnCurso(ahora, mio);
        EnCurso previo = idempotencia.putIfAbsent(clave, nuevo);
        if (previo != null) return reusar(clave, previo);

        Resultado resultado;
        try {
            resultado = compra.get();
        } catch (RuntimeException e) {
            idempotencia.remove(clave, nuevo);
            mio.completeExceptionally(e);
            throw e;
        }
        if (!resultado.respuesta().getStatusCode().is2xxSuccessful()) idempotencia.remove(clave, nuevo);
        mio.complete(resultado);
        return resultado.respuesta();
    }

    /**
     * Fail-closed: la respuesta guardada solo se repite si el pedido que creó sigue pendiente de pago. Si ya se
     * pagó, se canceló o no se puede confirmar su estado, se descarta la entrada y se responde 409: nunca se
     * devuelve una sesión de pago vieja sobre un pedido cerrado, ni se crea un pedido nuevo en este mismo POST.
     */
    private ResponseEntity<ResponseDTO> reusar(String clave, EnCurso previo) {
        Resultado r;
        try {
            r = previo.resultado().join();
        } catch (CompletionException e) {
            // El envío repetido recibe el mismo error que el primero, no uno envuelto.
            if (e.getCause() instanceof RuntimeException causa) throw causa;
            throw e;
        }
        if (!r.respuesta().getStatusCode().is2xxSuccessful()) return r.respuesta();
        if (r.pedidoId() != null && sigueEnPendiente(r.pedidoId())) return r.respuesta();
        idempotencia.remove(clave, previo);
        return ResponseEntity.status(409).body(ResponseDTO.error(MSG_YA_NO_PENDIENTE));
    }

    private boolean sigueEnPendiente(Long pedidoId) {
        for (Pedido p : pedidoRepository.findAllById(List.of(pedidoId))) {
            if (pedidoId.equals(p.getId())) return PENDIENTES.contains(p.getEstadoPedido());
        }
        return false;
    }

    private Resultado conCupo(Map<Long, Integer> porProducto, String ip, String correo,
                                                Supplier<ResponseEntity<ResponseDTO>> checkout,
                                                Function<ResponseEntity<ResponseDTO>, Long> pedidoIdDe) {
        int unidades = porProducto.values().stream().mapToInt(Integer::intValue).sum();
        if (porProducto.values().stream().anyMatch(c -> c > maxPorProducto)) {
            return new Resultado(ResponseEntity.status(429).body(ResponseDTO.error(String.format(MSG_TOPE_PRODUCTO, maxPorProducto))), null);
        }
        List<String> claves = new ArrayList<>(2);
        if (ip != null && !ip.isBlank()) claves.add("ip:" + com.hotclick.security.IpParaLlave.reducir(ip)); // /64 en IPv6 (B2)
        if (!correo.isBlank()) claves.add("mail:" + correo);
        for (String k : claves) {
            if (unidadesPendientes(k) + unidades > maxPendientes) {
                return new Resultado(ResponseEntity.status(429).body(ResponseDTO.error(MSG_CUPO)), null);
            }
        }
        ResponseEntity<ResponseDTO> r = checkout.get();
        Long pedidoId = pedidoIdDe.apply(r);
        if (pedidoId != null) {
            Reserva nueva = new Reserva(clock.instant(), pedidoId, unidades);
            for (String k : claves) {
                Deque<Reserva> cola = reservas.computeIfAbsent(k, x -> new ArrayDeque<>());
                synchronized (cola) { cola.addLast(nueva); }
            }
        }
        return new Resultado(r, pedidoId);
    }

    private static Long pedidoIdPago(ResponseEntity<ResponseDTO> r) {
        return r.getStatusCode().is2xxSuccessful() && r.getBody() != null
            && r.getBody().getData() instanceof PaymentCheckoutResponse pc ? pc.getPedidoId() : null;
    }

    private int unidadesPendientes(String clave) {
        Deque<Reserva> cola = reservas.get(clave);
        if (cola == null) return 0;
        Instant desde = clock.instant().minusSeconds(ventanaMinutos * 60L);
        List<Reserva> vigentes;
        synchronized (cola) {
            while (!cola.isEmpty() && cola.peekFirst().cuando().isBefore(desde)) cola.pollFirst();
            vigentes = new ArrayList<>(cola);
        }
        if (vigentes.isEmpty()) {
            if (reservas.size() > MAX_CLAVES) reservas.remove(clave);
            return 0;
        }
        List<Long> ids = vigentes.stream().map(Reserva::pedidoId).distinct().toList();
        Set<Long> pendientes = new java.util.HashSet<>();
        for (Pedido p : pedidoRepository.findAllById(ids)) {
            if (PENDIENTES.contains(p.getEstadoPedido())) pendientes.add(p.getId());
        }
        return vigentes.stream().filter(v -> pendientes.contains(v.pedidoId())).mapToInt(Reserva::unidades).sum();
    }

    private void purgarIdempotencia(Instant ahora) {
        Instant limite = ahora.minusSeconds(ventanaIdemSeg);
        idempotencia.entrySet().removeIf(e -> e.getValue().cuando().isBefore(limite) && e.getValue().resultado().isDone());
    }

    static String claveIdempotencia(HttpServletRequest http, String ip, String correo, PaymentCheckoutRequest req) {
        String header = http != null ? http.getHeader("Idempotency-Key") : null;
        if (header != null && !header.isBlank() && header.length() <= 128) return "k:" + header.trim();
        StringBuilder sb = new StringBuilder().append(ip).append('|').append(correo).append('|')
            .append(req.getBodegaId()).append('|').append(req.getMetodoEnvio()).append('|')
            .append(req.getProvider()).append('|');
        if (req.getItems() != null) {
            req.getItems().stream()
                .sorted(java.util.Comparator.comparing(i -> String.valueOf(i.getProductoId())))
                .forEach(i -> sb.append(i.getProductoId()).append('x').append(i.getCantidad()).append(';'));
        }
        return "h:" + sha(sb.toString());
    }

    private static String sha(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
