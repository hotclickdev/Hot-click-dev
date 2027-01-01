package com.hotclick.service;

import com.hotclick.controller.crm.CrmAccessGuard;
import com.hotclick.controller.crm.CrmClienteMapper;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.repository.WaMensajeLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

@Service
public class CrmClientesService {

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private WaMensajeLogRepository waLogRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private UsuarioService usuarioService;
    @Autowired private WhatsAppService whatsAppService;
    @Autowired private CrmAccessGuard crmAccessGuard;
    @Autowired private CrmClienteMapper crmClienteMapper;
    @Autowired private ClienteEmpresaFichaService fichas;
    @Autowired private PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(Long empresaId) {
        // tenant-global-ok: CrmController pasa requireEmpresaIdOrAdmin: null solo ADMIN
        List<Usuario> clientes = empresaId != null
            ? usuarioRepository.findClientesByEmpresa(empresaId)
            : usuarioRepository.findClientes();
        return clientes.stream().map(u -> crmClienteMapper.toClienteMap(u, empresaId)).toList();
    }

    @Transactional
    public Map<String, Object> crear(String nombre, String telefono, String correo, Long empresaId) {
        // tenant-global-ok: resuelve la entidad Empresa; null no amplía ningún listado
        Empresa empresa = empresaId != null ? empresaRepository.findById(empresaId).orElse(null) : null;
        Usuario saved = usuarioService.crearClienteRapido(nombre, telefono, correo, empresa);
        if (empresa != null) {
            fichas.registrarManual(empresa.getId(), saved.getId());
        }
        return crmClienteMapper.toClienteMapSimple(saved);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> buscar(String q, Long empresaId) {
        if (q == null || q.trim().length() < 2) return List.of();
        // tenant-global-ok: CrmController pasa requireEmpresaIdOrAdmin: null solo ADMIN
        List<Usuario> clientes = empresaId != null
            ? usuarioRepository.buscarClientesByEmpresa(q.trim(), empresaId)
            : usuarioRepository.buscarClientes(q.trim());
        return clientes.stream().limit(20).map(u -> crmClienteMapper.toClienteMapSimple(u, empresaId)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detalle(Long id, Long empresaId) {
        Usuario u = clienteDeEmpresa(id, empresaId);
        Map<String, Object> data = crmClienteMapper.toClienteMap(u, empresaId);
        // P8-01: el vendedor ve solo los pedidos hechos en su negocio.
        data.put("pedidos", (empresaId == null // tenant-global-ok: null solo ADMIN (requireEmpresaIdOrAdmin en CrmController)
            ? pedidoRepository.findByUsuarioFinalIdOrderByFechaPedidoDesc(id, PageRequest.of(0, 10))
            : pedidoRepository.findByUsuarioFinalIdAndEmpresaIdOrderByFechaPedidoDesc(id, empresaId, PageRequest.of(0, 10)))
            .getContent().stream().map(p -> {
                // Solo lo que usa la ficha: evita serializar la entidad (proxies lazy y datos de más).
                Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("id", p.getId());
                m.put("numeroPedido", p.getNumeroPedido());
                m.put("fechaPedido", p.getFechaPedido());
                m.put("totalPedido", p.getTotalPedido());
                m.put("estadoPedido", p.getEstadoPedido());
                return m;
            }).toList());
        return data;
    }

    @Transactional
    public Map<String, Object> actualizar(Long id, Long empresaId, Map<String, Object> body) {
        Usuario c = clienteDeEmpresa(id, empresaId);
        if (!CrmClienteMapper.esClientePropio(c, empresaId)) {
            // P8-01 (V171): el negocio que no lo registró guarda notas/puntos/segmento en su propia ficha.
            if (body.containsKey("limiteCredito")) throw new TenantAccessDeniedException(MSG_COMPARTIDO);
            com.hotclick.model.ClienteEmpresa f = fichas.obtenerOCrear(empresaId, id);
            if (body.containsKey("segmento")) f.setSegmento((String) body.get("segmento"));
            if (body.containsKey("notasInternas")) f.setNotasInternas((String) body.get("notasInternas"));
            if (body.containsKey("puntosFidelidad")) {
                f.setPuntosFidelidad(Math.max(0, Integer.parseInt(body.get("puntosFidelidad").toString())));
            }
            fichas.guardar(f);
            return crmClienteMapper.toClienteMapSimple(c, empresaId);
        }
        Usuario u = c;
        if (body.containsKey("segmento")) u.setSegmento((String) body.get("segmento"));
        if (body.containsKey("notasInternas")) u.setNotasInternas((String) body.get("notasInternas"));
        if (body.containsKey("limiteCredito")) {
            u.setLimiteCredito(Integer.parseInt(body.get("limiteCredito").toString()));
        }
        if (body.containsKey("puntosFidelidad")) {
            u.setPuntosFidelidad(Integer.parseInt(body.get("puntosFidelidad").toString()));
        }
        usuarioRepository.save(u);
        return crmClienteMapper.toClienteMapSimple(u);
    }

    @Transactional
    public int ajustarPuntos(Long id, Long empresaId, int delta) {
        Usuario c = clienteDeEmpresa(id, empresaId);
        if (!CrmClienteMapper.esClientePropio(c, empresaId)) {
            com.hotclick.model.ClienteEmpresa f = fichas.obtenerOCrear(empresaId, id);
            f.setPuntosFidelidad(Math.max(0, f.getPuntosFidelidad() + delta));
            fichas.guardar(f);
            return f.getPuntosFidelidad();
        }
        Usuario u = c;
        int nuevos = Math.max(0, u.getPuntosFidelidad() + delta);
        u.setPuntosFidelidad(nuevos);
        usuarioRepository.save(u);
        return nuevos;
    }

    /**
     * P8-02: la búsqueda del cliente y su permiso corren en una transacción corta de solo lectura;
     * el envío (Gemini/Meta) ocurre después sin transacción abierta: no retiene la conexión a la base.
     * Resuelto adentro: teléfono y si el cliente es propio (empresaRegistro es lazy). WhatsAppHelpers.segmento
     * solo lee columnas simples, seguras en la entidad separada.
     */
    private record ClienteResuelto(Usuario cliente, String telefono) {}

    public Map<String, String> enviarWhatsApp(Long id, Long empresaId, String escenario, Map<String, String> ctxExtra) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setReadOnly(true);
        ClienteResuelto r = tx.execute(status -> {
            Usuario cliente = clienteDeEmpresa(id, empresaId);
            String tel = CrmClienteMapper.esClientePropio(cliente, empresaId)
                ? (cliente.getTelefono() != null ? cliente.getTelefono() : "")
                : CrmClienteMapper.enmascararTelefono(cliente.getTelefono());
            return new ClienteResuelto(cliente, tel);
        });
        String textoEnviado = whatsAppService.enviarDesdecrm(r.cliente(), empresaId, escenario, ctxExtra);
        return Map.of("texto", textoEnviado, "telefono", r.telefono());
    }

    @Transactional(readOnly = true)
    public Object historialWa(Long id, Long empresaId) {
        // tenant-global-ok: la rama nula exige crmAccessGuard.esAdminGlobal()
        boolean permitido = empresaId == null
            ? crmAccessGuard.esAdminGlobal() // IDOR-05
            : pedidoRepository.existsByUsuarioFinalIdAndEmpresaId(id, empresaId);
        if (!permitido) {
            throw new TenantAccessDeniedException("Cliente no pertenece a esta empresa");
        }
        if (empresaId == null) return waLogRepository.findByUsuarioIdOrderByFechaEnvioDesc(id, PageRequest.of(0, 20));
        // Solo los mensajes de este negocio; el número sale de la cuenta, así que va enmascarado si no es cliente propio.
        List<com.hotclick.model.WaMensajeLog> mensajes =
            waLogRepository.findByUsuarioIdAndEmpresaIdOrderByFechaEnvioDesc(id, empresaId, PageRequest.of(0, 20));
        if (!CrmClienteMapper.esClientePropio(clienteDeEmpresa(id, empresaId), empresaId)) {
            // La transacción es de solo lectura: el cambio no se guarda.
            mensajes.forEach(m -> m.setTelefono(CrmClienteMapper.enmascararTelefono(m.getTelefono())));
        }
        return mensajes;
    }

    static final String MSG_COMPARTIDO =
        "Este cliente lo registró otro negocio: no puedes cambiar su crédito.";

    private Usuario clienteDeEmpresa(Long id, Long empresaId) {
        Usuario u = usuarioRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Cliente no encontrado"));
        if (!crmAccessGuard.clientePerteneceAEmpresa(u, empresaId)) {
            throw new TenantAccessDeniedException("Cliente no pertenece a esta empresa");
        }
        return u;
    }
}
