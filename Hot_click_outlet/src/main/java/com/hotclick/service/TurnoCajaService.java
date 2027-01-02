package com.hotclick.service;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.utils.Constants;

import com.hotclick.dto.VentaFueraDeCierreDTO;
import com.hotclick.repository.PosQrSesionRepository;
import org.springframework.data.domain.PageRequest;
import com.hotclick.model.Empresa;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.TurnoCajaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.tenant.TenantLimitChecker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class TurnoCajaService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TurnoCajaService.class);

    private static final int MAX_FUERA_DE_CIERRE = 100;

    @Autowired private TurnoCajaRepository turnoCajaRepository;
    @Autowired private PosQrSesionRepository posQrSesionRepository;
    @Autowired private UsuarioRepository   usuarioRepository;
    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private CompanyScope        companyScope;
    @Autowired private TenantLimitChecker  limitChecker;
    @Autowired private com.hotclick.security.PropietarioGuard propietarioGuard;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdmin;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    /**
     * A3: turno bloqueado FOR UPDATE y con valores frescos. Si el turno ya estaba en el contexto de persistencia
     * (p. ej. crearVenta lo leyó con getTurnoActivo), la consulta con bloqueo devolvería la instancia vieja:
     * se refresca bajo PESSIMISTIC_WRITE para no pisar una anulación concurrente.
     * Orden de bloqueos: las ventas (caja y cobro QR) bloquean productos y después el turno. La anulación
     * bloquea venta → turno → productos: al revés que la venta, así que ambas sobre el mismo producto pueden
     * terminar en un interbloqueo que PostgreSQL resuelve abortando una (pendiente aparte).
     */
    private TurnoCaja bloquearTurno(Long turnoId) {
        TurnoCaja turno = turnoCajaRepository.findByIdForUpdate(turnoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Turno no encontrado"));
        if (entityManager != null && entityManager.contains(turno)) {
            entityManager.refresh(turno, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        return turno;
    }

    @Transactional
    public TurnoCaja abrirTurno(Long usuarioId, Long empresaId, Integer montoInicial) {
        // F2-03: defensa en el servicio (no solo en el controlador): fondo entre 0 y el tope.
        montoInicial = com.hotclick.service.pos.PosEntradas.montoInicial(montoInicial);
        // Orden de bloqueo: primero la fila del negocio y DESPUÉS la comprobación del turno del usuario, para que
        // dos aperturas simultáneas del mismo usuario se serialicen y la segunda vea el turno de la primera.
        Empresa empresa = empresaRepository.findByIdForUpdate(empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Empresa", empresaId));
        Optional<TurnoCaja> turnoExistente = buscarTurnoAbierto(usuarioId, empresaId);
        if (turnoExistente.isPresent()) {
            // Idempotente: si ya tiene turno abierto se devuelve ese mismo (no se crea otro ni se cuenta contra el tope).
            return turnoExistente.get();
        }

        Usuario usuario = usuarioRepository.findById(usuarioId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario", usuarioId));
        // H-36: una «caja» del plan es un turno ABIERTO a la vez en el negocio (1 / 2 / sin tope según max_cajas).
        long cajasAbiertas = turnoCajaRepository.countByEmpresa_IdAndEstado(empresaId, "ABIERTO");
        limitChecker.verificarLimite(empresaId, "cajas", cajasAbiertas);

        TurnoCaja turno = new TurnoCaja();
        turno.setUsuario(usuario);
        turno.setEmpresa(empresa);
        turno.setMontoInicial(montoInicial != null ? montoInicial : 0);
        turno.setFechaApertura(LocalDateTime.now(Constants.ZONA_CR));
        turno.setEstado("ABIERTO");
        return turnoCajaRepository.save(turno);
    }

    @Transactional
    public TurnoCaja cerrarTurno(Long turnoId, Integer montoDeclarado, String notas) {
        // A3: FOR UPDATE — una anulación en curso termina (o espera) antes de que se calcule el cierre.
        montoDeclarado = com.hotclick.service.pos.PosEntradas.montoDeclarado(montoDeclarado);
        TurnoCaja turno = bloquearTurno(turnoId);
        boolean cierreDelPropietario = assertPuedeOperarTurno(turno);
        if (!"ABIERTO".equals(turno.getEstado())) {
            throw new IllegalStateException("El turno ya está cerrado");
        }
        if (cierreDelPropietario) {
            notas = registrarCierreAjeno(turno, notas);
        }

        // F2-11: el cuadre es de lo que hay físicamente en la caja: fondo inicial + efectivo. SINPE, tarjeta y
        // transferencia no pasan por la gaveta; quedan guardados aparte (totalSinpe, totalTarjeta, totalTransferencia).
        int montoCalculado = turno.getMontoInicial() + turno.getTotalEfectivo();

        turno.setMontoDeclarado(montoDeclarado != null ? montoDeclarado : 0);
        turno.setMontoCalculado(montoCalculado);
        turno.setDiferencia(turno.getMontoDeclarado() - montoCalculado);
        turno.setNotas(notas);
        turno.setFechaCierre(LocalDateTime.now(Constants.ZONA_CR));
        turno.setEstado("CERRADO");
        return turnoCajaRepository.save(turno);
    }

    @Transactional(readOnly = true)
    public Optional<TurnoCaja> getTurnoActivo(Long usuarioId) {
        return buscarTurnoAbierto(usuarioId, companyScope.getCurrentEmpresaIdOrOwn());
    }

    /** Turno ABIERTO del usuario en un negocio concreto (nunca el de otra empresa). */
    @Transactional(readOnly = true)
    public Optional<TurnoCaja> getTurnoActivo(Long usuarioId, Long empresaId) {
        return buscarTurnoAbierto(usuarioId, empresaId);
    }

    /**
     * El mismo usuario puede tener turnos abiertos en varios negocios (p. ej. un ADMIN que entra en soporte):
     * siempre se busca el del negocio del contexto, nunca el de otro.
     */
    private Optional<TurnoCaja> buscarTurnoAbierto(Long usuarioId, Long empresaId) {
        return turnoCajaRepository.findByUsuario_IdAndEmpresa_IdAndEstado(usuarioId, empresaId, "ABIERTO");
    }

    /**
     * Suma una venta al turno. Sin check de tenant/dueño a propósito: se invoca
     * desde webhooks de pago y desde el polling del cliente en POS QR (sin JWT),
     * y el turnoId ya viene de la sesión POS ligada a la empresa, no del body.
     *
     * @return {@code true} si el turno ya estaba cerrado y por eso no se sumó nada.
     */
    @Transactional
    public boolean actualizarTotales(Long turnoId, String metodoPago, Integer monto) {
        if (metodoPago == null || metodoPago.isBlank() || monto == null || monto <= 0) return false;
        TurnoCaja turno = bloquearTurno(turnoId);
        // A3: una venta tardía (p. ej. QR confirmada después del cierre) no suma a un turno CERRADO.
        if (!"ABIERTO".equals(turno.getEstado())) {
            log.warn("[POS] No se suma a un turno CERRADO: turnoId={}, monto={}", turnoId, monto);
            return true;
        }

        switch (metodoPago.toUpperCase(Locale.ROOT)) {
            case "EFECTIVO"      -> turno.setTotalEfectivo(turno.getTotalEfectivo() + monto);
            case "SINPE"         -> turno.setTotalSinpe(turno.getTotalSinpe() + monto);
            case "TARJETA"       -> turno.setTotalTarjeta(turno.getTotalTarjeta() + monto);
            case "TRANSFERENCIA" -> turno.setTotalTransferencia(turno.getTotalTransferencia() + monto);
        }
        turno.setNumTransacciones(turno.getNumTransacciones() + 1);
        turnoCajaRepository.save(turno);
        return false;
    }

    /** A3: resta una venta anulada de un turno ABIERTO (nunca baja de 0; turnos cerrados no se tocan). */
    @Transactional
    public void revertirTotales(Long turnoId, String metodoPago, Integer monto) {
        if (turnoId == null || metodoPago == null || metodoPago.isBlank() || monto == null || monto <= 0) return;
        TurnoCaja turno = bloquearTurno(turnoId);
        if (!"ABIERTO".equals(turno.getEstado())) return;
        switch (metodoPago.toUpperCase(Locale.ROOT)) {
            case "EFECTIVO"      -> turno.setTotalEfectivo(Math.max(0, turno.getTotalEfectivo() - monto));
            case "SINPE"         -> turno.setTotalSinpe(Math.max(0, turno.getTotalSinpe() - monto));
            case "TARJETA"       -> turno.setTotalTarjeta(Math.max(0, turno.getTotalTarjeta() - monto));
            case "TRANSFERENCIA" -> turno.setTotalTransferencia(Math.max(0, turno.getTotalTransferencia() - monto));
            default -> { return; }
        }
        turno.setNumTransacciones(Math.max(0, turno.getNumTransacciones() - 1));
        turnoCajaRepository.save(turno);
    }

    /**
     * Tenant + quién cierra: el cajero del turno, el propietario del negocio con su propia sesión (p. ej. si el
     * cajero ya no está en el equipo) o ADMIN_IT. Soporte y el resto del equipo no.
     *
     * @return {@code true} si quien opera es el propietario sobre un turno de otra persona.
     */
    private boolean assertPuedeOperarTurno(TurnoCaja turno) {
        Long empresaId = turno.getEmpresa() != null ? turno.getEmpresa().getId() : null;
        companyScope.assertCanAccessNullable(empresaId);
        if (companyScope.isAdminIT()) {
            return false;
        }
        Long uid = companyScope.getCurrentUserId();
        if (uid != null && turno.getUsuario() != null && uid.equals(turno.getUsuario().getId())) {
            return false;
        }
        if (propietarioGuard.esPropietarioSinSoporte(empresaId)) {
            return true;
        }
        throw new SecurityException("Solo el cajero del turno o el propietario del negocio puede operar este turno");
    }

    /**
     * El turno sigue a nombre del cajero: queda constancia de quién contó la caja, en la auditoría (misma
     * transacción que el cierre) y en las notas del turno, que no se purgan.
     */
    private String registrarCierreAjeno(TurnoCaja turno, String notas) {
        Long uid = companyScope.getCurrentUserId();
        Long empresaId = turno.getEmpresa() != null ? turno.getEmpresa().getId() : null;
        String constancia = "Cerrado por el propietario (usuario #" + uid + ")";
        auditoriaAdmin.registrar("TURNO_CERRADO_PROPIETARIO", "TurnoCaja", turno.getId(), empresaId, constancia);
        return notas == null || notas.isBlank() ? constancia : constancia + ". " + notas;
    }

    @Transactional(readOnly = true)
    public List<TurnoCaja> getHistorial(Long empresaId) {
        return turnoCajaRepository.findByEmpresaIdOrderByFechaAperturaDesc(empresaId);
    }

    /** D-738: cobros QR que llegaron con la caja ya cerrada (las 100 más recientes). No modifica nada. */
    @Transactional(readOnly = true)
    public List<VentaFueraDeCierreDTO> getVentasFueraDeCierre(Long empresaId) {
        return posQrSesionRepository.findPagadasFueraDeCierre(empresaId, PageRequest.of(0, MAX_FUERA_DE_CIERRE));
    }
}
