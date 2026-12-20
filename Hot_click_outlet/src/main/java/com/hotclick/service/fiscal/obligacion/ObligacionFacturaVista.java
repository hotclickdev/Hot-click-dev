package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.EnlacePagoOnvo;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.EnlacePagoOnvoRepository;
import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.fiscal.ConfiguracionFiscalService;
import com.hotclick.utils.Constants;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vistas (mapas listos para JSON) de las obligaciones: lado negocio y lado administrador. Los datos del comprador para
 * emitir la factura (cédula, nombre, correo) solo se entregan al propietario del negocio dueño de la obligación.
 */
@Service
public class ObligacionFacturaVista {

    static final int MAX = 200;

    private final ObligacionFacturaPedidoRepository repo;
    private final PedidoRepository pedidos;
    private final EmpresaRepository empresas;
    private final EnlacePagoOnvoRepository enlaces;
    private final ConfiguracionFiscalService config;
    private final Clock clock;

    public ObligacionFacturaVista(ObligacionFacturaPedidoRepository repo, PedidoRepository pedidos, EmpresaRepository empresas,
                                  EnlacePagoOnvoRepository enlaces, ConfiguracionFiscalService config) {
        this.repo = repo;
        this.pedidos = pedidos;
        this.empresas = empresas;
        this.enlaces = enlaces;
        this.config = config;
        this.clock = Clock.system(Constants.ZONA_CR);
    }

    /** Lo que ve el negocio: sus obligaciones, el aviso de suspensión y el enlace de pago si lo hay. */
    @Transactional(readOnly = true)
    public Map<String, Object> delNegocio(Long empresaId, boolean propietario) {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean activo = config.facturaRecargoActivo();
        m.put("activo", activo);
        Empresa e = empresas.findById(empresaId).orElse(null);
        m.put("suspendido", e != null && e.isSuspendidoFactura());
        List<Map<String, Object>> lista = new ArrayList<>();
        LocalDateTime ahora = LocalDateTime.now(clock);
        for (ObligacionFacturaPedido o : repo.findByEmpresaIdOrderBySolicitadaEnDesc(empresaId, PageRequest.of(0, 100))) {
            if (ObligacionFacturaPedido.ANULADA.equals(o.getEstado())) continue;
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("id", o.getId());
            f.put("numeroPedido", pedidos.findById(o.getPedidoId()).map(p -> p.getNumeroPedido()).orElse(null));
            f.put("estado", o.getEstado());
            f.put("modalidad", o.getModalidad());
            f.put("solicitadaEn", o.getSolicitadaEn());
            f.put("fechaLimite", o.getFechaLimite());
            f.put("diasRestantes", Math.max(0L, ObligacionFacturaCalculo.dias(ahora, o.getFechaLimite())));
            f.put("recargoCrc", o.getRecargoCrc());
            f.put("puedeSubirXml", o.getXmlPath() == null && Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA,
                ObligacionFacturaPedido.SUSPENDIDA).contains(o.getEstado()));
            f.put("tieneXml", o.getXmlPath() != null);
            if (propietario && ObligacionFacturaPedido.MOD_NEGOCIO.equals(o.getModalidad()) && o.getXmlPath() == null
                && Set.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.VENCIDA, ObligacionFacturaPedido.SUSPENDIDA).contains(o.getEstado())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("cedula", o.getReceptorCedula());
                r.put("nombre", o.getReceptorNombre());
                r.put("correo", o.getReceptorCorreo());
                f.put("receptor", r);
            }
            if (o.getEnlacePagoId() != null) {
                enlaces.findById(o.getEnlacePagoId()).filter(EnlacePagoOnvo::abierto)
                    .filter(en -> en.getUrl() != null && en.getUrl().startsWith("https://"))
                    .ifPresent(en -> { f.put("enlaceUrl", en.getUrl()); f.put("enlaceMontoCrc", en.getMontoCrc()); });
            }
            lista.add(f);
        }
        m.put("obligaciones", lista);
        return m;
    }

    /** Listado del administrador con filtro por estado, totales y tablero de lo que quedó atascado. */
    @Transactional(readOnly = true)
    public Map<String, Object> delAdmin(String estado) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activo", config.facturaRecargoActivo());
        Map<String, Long> porEstado = new LinkedHashMap<>();
        for (String s : List.of(ObligacionFacturaPedido.SOLICITADA, ObligacionFacturaPedido.CUMPLIDA, ObligacionFacturaPedido.VENCIDA,
            ObligacionFacturaPedido.RECARGO_PAGADO, ObligacionFacturaPedido.ANULADA, ObligacionFacturaPedido.SUSPENDIDA,
            ObligacionFacturaPedido.PENDIENTE_EMISION_HOTCLICK)) {
            porEstado.put(s, repo.countByEstado(s));
        }
        m.put("conteos", porEstado);
        m.put("recargoPorCobrarCrc", repo.sumarRecargo(ObligacionFacturaPedido.POR_PAGAR));
        m.put("recargoCobradoCrc", repo.sumarRecargo(Set.of(ObligacionFacturaPedido.RECARGO_PAGADO)));
        List<ObligacionFacturaPedido> filas = (estado == null || estado.isBlank())
            ? repo.findAll(PageRequest.of(0, MAX, org.springframework.data.domain.Sort.by("actualizadoEn").descending())).getContent()
            : repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(estado), PageRequest.of(0, MAX));
        List<Map<String, Object>> lista = new ArrayList<>();
        List<Map<String, Object>> atascadas = new ArrayList<>();
        List<Map<String, Object>> suspendidos = new ArrayList<>();
        for (ObligacionFacturaPedido o : filas) lista.add(fila(o));
        for (ObligacionFacturaPedido o : repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(ObligacionFacturaPedido.VENCIDA), PageRequest.of(0, MAX))) {
            if (o.getEnlacePagoId() == null) atascadas.add(fila(o));
        }
        LocalDateTime ahora = LocalDateTime.now(clock);
        for (ObligacionFacturaPedido o : repo.findByEstadoInOrderByActualizadoEnDesc(Set.of(ObligacionFacturaPedido.SUSPENDIDA), PageRequest.of(0, MAX))) {
            Map<String, Object> f = fila(o);
            f.put("diasSuspendido", o.getSuspendidaEn() == null ? 0L : ObligacionFacturaCalculo.dias(o.getSuspendidaEn(), ahora));
            empresas.findById(o.getEmpresaId()).ifPresent(e -> {
                f.put("negocio", e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa());
                f.put("correo", e.getCorreoEmpresa());
                f.put("telefono", e.getTelefonoEmpresa());
            });
            suspendidos.add(f);
        }
        m.put("obligaciones", lista);
        m.put("atascadas", atascadas);
        m.put("suspendidos", suspendidos);
        m.put("aContactar", suspendidos.stream().filter(f -> f.get("aContactarEn") != null && !Boolean.TRUE.equals(f.get("contactado"))).count());
        return m;
    }

    private Map<String, Object> fila(ObligacionFacturaPedido o) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", o.getId());
        f.put("empresaId", o.getEmpresaId());
        f.put("pedidoId", o.getPedidoId());
        f.put("numeroPedido", pedidos.findById(o.getPedidoId()).map(p -> p.getNumeroPedido()).orElse(null));
        f.put("estado", o.getEstado());
        f.put("modalidad", o.getModalidad());
        f.put("solicitadaEn", o.getSolicitadaEn());
        f.put("fechaLimite", o.getFechaLimite());
        f.put("recargoCrc", o.getRecargoCrc());
        f.put("suspendidaEn", o.getSuspendidaEn());
        f.put("aContactarEn", o.getAContactarEn());
        f.put("contactado", o.isContactado());
        f.put("contactoNota", o.getContactoNota());
        f.put("enlaceIntentos", o.getEnlaceIntentos());
        f.put("enlaceUltimoError", o.getEnlaceUltimoError());
        return f;
    }
}
