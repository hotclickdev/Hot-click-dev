package com.hotclick.service;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.TenantContext;
import com.hotclick.service.suscripcion.MembresiaPlan;
import com.hotclick.service.tenant.TenantInfoBuilder;
import com.hotclick.service.tenant.TenantLimitChecker;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

@Service
public class TenantService {

    private final EmpresaRepository  empresaRepo;
    private final ProductoRepository productoRepo;
    private final UsuarioRepository  usuarioRepo;
    private final BodegaRepository   bodegaRepo;
    private final FeatureFlagService  flagService;
    private final TenantInfoBuilder   infoBuilder;
    private final TenantLimitChecker  limitChecker;

    public TenantService(EmpresaRepository empresaRepo,
                         ProductoRepository productoRepo,
                         UsuarioRepository usuarioRepo,
                         BodegaRepository bodegaRepo,
                         FeatureFlagService flagService,
                         TenantInfoBuilder infoBuilder,
                         TenantLimitChecker limitChecker) {
        this.empresaRepo  = empresaRepo;
        this.productoRepo = productoRepo;
        this.usuarioRepo  = usuarioRepo;
        this.bodegaRepo   = bodegaRepo;
        this.flagService  = flagService;
        this.infoBuilder  = infoBuilder;
        this.limitChecker = limitChecker;
    }

    // ── Empresa actual ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Empresa getEmpresaActual() {
        Long id = TenantContext.get();
        if (id == null) return null;
        return empresaRepo.findById(id)
            .orElseThrow(() -> RecursoNoEncontradoException.conDetalle("Empresa no encontrada", "empresaId=" + id));
    }

    // ── Info del tenant (cacheada) ────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> getTenantInfo(Long empresaId) {
        return infoBuilder.getTenantInfo(empresaId);
    }

    // ── Uso en tiempo real (sin caché) ────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> getTenantUso(Long empresaId) {
        long productos = productoRepo.countProductosActivosByEmpresaId(empresaId);
        long usuarios  = usuarioRepo.countMiembrosActivosByEmpresaId(empresaId);
        long bodegas   = bodegaRepo.countByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO);

        Map<String, Object> uso = new HashMap<>();
        uso.put("productos", productos);
        uso.put("usuarios",  usuarios);
        uso.put("bodegas",   bodegas);
        return uso;
    }

    // ── Features ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public boolean tieneFeature(String feature) {
        Long empresaId = TenantContext.get();
        if (empresaId == null) return false;

        Empresa empresa = empresaRepo.findById(empresaId).orElse(null);
        if (empresa == null) return false;
        // VENCIDO sigue igual. REQUIERE_MEMBRESIA no tiene funciones de pago hasta que el cobro queda activo.
        if ("VENCIDO".equals(empresa.getEstadoPlan()) || MembresiaPlan.sinConfirmar(empresa.getEstadoPlan())) return false;

        if (flagService.isEnabled(feature, empresaId)) return true;
        if (empresa.getPlan() == null) return false;
        return infoBuilder.planTiene(empresa.getPlan(), feature);
    }

    /** H-37: texto para un negocio que ya tiene el plan pero aún no pagó la membresía. */
    public static final String MSG_ACTIVA_MEMBRESIA =
        "Activa tu membresía para usar esta función. Ve a «Tu plan» para pagarla.";

    /**
     * H-37: mensaje de una función no disponible. Si el negocio actual está sin membresía confirmada
     * (REQUIERE_MEMBRESIA), dice que falta pagar; si no, deja el mensaje del plan que mandó el llamador.
     */
    @Transactional(readOnly = true)
    public String mensajeSinFeature(String mensajePlan) {
        Long empresaId = TenantContext.get();
        if (empresaId == null) return mensajePlan;
        Empresa empresa = empresaRepo.findById(empresaId).orElse(null);
        if (empresa != null && MembresiaPlan.sinConfirmar(empresa.getEstadoPlan())) return MSG_ACTIVA_MEMBRESIA;
        return mensajePlan;
    }

    // ── Verificación de límites (puntos de llamada en controllers) ────────────

    @Transactional(readOnly = true)
    public void verificarLimiteProductos(Long empresaId) {
        long uso = productoRepo.countProductosActivosByEmpresaId(empresaId);
        limitChecker.verificarLimiteProductos(empresaId, uso);
    }

    @Transactional(readOnly = true)
    public void verificarLimiteProductosBulk(Long empresaId, int cantidad) {
        long uso = productoRepo.countProductosActivosByEmpresaId(empresaId);
        limitChecker.verificarLimiteProductosBulk(empresaId, uso, cantidad);
    }

    @Transactional(readOnly = true)
    public void verificarLimiteBodegas(Long empresaId) {
        long uso = bodegaRepo.countByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO);
        limitChecker.verificarLimiteBodegas(empresaId, uso);
    }

    @Transactional(readOnly = true)
    public void verificarLimiteBodegasBulk(Long empresaId, int cantidad) {
        long uso = bodegaRepo.countByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO);
        limitChecker.verificarLimiteBodegasBulk(empresaId, uso, cantidad);
    }

    // ── Tope con candado: el conteo y el alta quedan en la misma transacción ──

    /**
     * Bloquea la fila del negocio (el candado que usan los cupos de equipo) y vuelve a contar. Va dentro de la
     * transacción del alta: el candado dura hasta el commit y dos altas no ven el mismo lugar libre.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void verificarLimiteProductosConCandado(Long empresaId) {
        empresaRepo.findByIdForUpdate(empresaId);
        verificarLimiteProductos(empresaId);
    }

    /** Ver {@link #verificarLimiteProductosConCandado}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void verificarLimiteBodegasConCandado(Long empresaId) {
        empresaRepo.findByIdForUpdate(empresaId);
        verificarLimiteBodegas(empresaId);
    }

    @Transactional
    public Bodega guardarBodegaDentroDelTope(Long empresaId, Bodega bodega) {
        empresaRepo.findByIdForUpdate(empresaId);
        verificarLimiteBodegas(empresaId);
        return bodegaRepo.save(bodega);
    }

    /** Lote: {@code solicitadas} es el tamaño pedido, que puede incluir filas que se omitieron. */
    @Transactional
    public void guardarBodegasDentroDelTope(Long empresaId, Collection<Bodega> bodegas, int solicitadas) {
        empresaRepo.findByIdForUpdate(empresaId);
        verificarLimiteBodegasBulk(empresaId, solicitadas);
        bodegaRepo.saveAll(bodegas);
    }

    @Transactional(readOnly = true)
    public void verificarLimiteUsuariosEquipo(Long empresaId) {
        verificarLimiteUsuariosEquipo(empresaId, 0L);
    }

    /** Cupo con invitaciones pendientes vigentes: cada una ocupa un lugar para no pasarse del plan al aceptar. */
    public void verificarLimiteUsuariosEquipo(Long empresaId, long pendientes) {
        long uso = usuarioRepo.countMiembrosActivosByEmpresaId(empresaId) + pendientes;
        limitChecker.verificarLimiteUsuariosEquipo(empresaId, uso);
    }

    @Transactional(readOnly = true)
    public void verificarLimite(String entidad, long usoActual) {
        limitChecker.verificarLimite(TenantContext.get(), entidad, usoActual);
    }
}
