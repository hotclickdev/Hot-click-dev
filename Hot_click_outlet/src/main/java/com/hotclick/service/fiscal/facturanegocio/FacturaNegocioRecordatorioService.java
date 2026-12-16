package com.hotclick.service.fiscal.facturanegocio;

import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.FacturaNegocio;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.FacturaNegocioRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.contador.ContadorAvisosService;
import com.hotclick.service.email.NotificacionNegocioEmailSender;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo.Periodo;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioRecordatorioCalculo.Resumen;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Recordatorios de la factura que cada negocio le debe a HotClick por quincena (sin multas):
 * <ul>
 *   <li>Al negocio: correo (y Telegram si lo vinculó) cuando pasó el plazo de la regla fiscal «días para enviar
 *   factura» sin que haya subido el XML; se repite cada {@link FacturaNegocioRecordatorioCalculo#INTERVALO_DIAS} días
 *   hasta {@link FacturaNegocioRecordatorioCalculo#MAX_RECORDATORIOS} veces. El aviso dentro de la app ya existe
 *   (AvisoFacturaHotclick en el panel) y se muestra mientras la factura siga adeudada.</li>
 *   <li>Al ADMIN: un aviso semanal en la bandeja del Contador y la lista "Facturas pendientes" por negocio.</li>
 *   <li>Antes del cierre del trimestre: cuántas facturas faltan y cuánto IVA queda sin respaldar (estimado).</li>
 * </ul>
 * Idempotente: cada recordatorio se reserva en la base con una sola sentencia condicional antes de enviarse.
 */
@Service
public class FacturaNegocioRecordatorioService {

    private static final Logger log = LoggerFactory.getLogger(FacturaNegocioRecordatorioService.class);

    static final int MAX_POR_CORRIDA = 500;
    static final int MAX_NEGOCIOS_LISTA = 200;

    record Contacto(String correo, String nombre) {}

    private final FacturaNegocioRepository repo;
    private final EmpresaRepository empresas;
    private final UsuarioRepository usuarios;
    private final NotificacionNegocioEmailSender correo;
    private final TelegramNotificacionClienteService telegram;
    private final ContadorAvisosService avisosAdmin;
    private final CompanyScope companyScope;

    public FacturaNegocioRecordatorioService(FacturaNegocioRepository repo, EmpresaRepository empresas,
                                             UsuarioRepository usuarios, NotificacionNegocioEmailSender correo,
                                             TelegramNotificacionClienteService telegram,
                                             ContadorAvisosService avisosAdmin, CompanyScope companyScope) {
        this.repo = repo;
        this.empresas = empresas;
        this.usuarios = usuarios;
        this.correo = correo;
        this.telegram = telegram;
        this.avisosAdmin = avisosAdmin;
        this.companyScope = companyScope;
    }

    /**
     * Envía los recordatorios que tocan hoy. Devuelve cuántos negocios-factura se avisaron. Una segunda corrida dentro
     * del intervalo no envía nada: la reserva ya movió {@code ultimoRecordatorio}.
     */
    public int recordarVencidas(LocalDateTime ahoraReloj) {
        // Milisegundos: el mismo valor vuelve igual de la base y sirve para saber qué filas reservó esta corrida.
        LocalDateTime ahora = ahoraReloj.truncatedTo(ChronoUnit.MILLIS);
        LocalDate hoy = ahora.toLocalDate();
        LocalDateTime corte = FacturaNegocioRecordatorioCalculo.corte(ahora);
        int tope = FacturaNegocioRecordatorioCalculo.MAX_RECORDATORIOS;
        List<FacturaNegocio> candidatas = repo.candidatasRecordatorio(hoy, tope, corte, PageRequest.of(0, MAX_POR_CORRIDA));
        if (candidatas.isEmpty()) return 0;
        Map<Long, Empresa> negocios = porId(empresas.findAllById(empresaIds(candidatas)));
        List<FacturaNegocio> aptas = aptas(candidatas, negocios, ahora);
        if (aptas.isEmpty()) return 0;
        List<Long> ids = aptas.stream().map(FacturaNegocio::getId).toList();
        repo.reservarRecordatorio(ids, ahora, hoy, tope, corte);
        Set<Long> reservadas = new HashSet<>(repo.idsReservados(ids, ahora));
        Map<Long, Contacto> contactos = contactos(usuarios.contactosEmprendedor(empresaIds(aptas)));
        int enviados = 0;
        for (FacturaNegocio f : aptas) {
            if (!reservadas.contains(f.getId())) continue;
            avisarNegocio(f, negocios.get(f.getEmpresaId()), contactos.get(f.getEmpresaId()), hoy);
            enviados++;
        }
        if (enviados > 0) avisarAdminPendientes(enviados, hoy);
        log.info("[factura-negocio] recordatorios candidatas={} enviados={}", candidatas.size(), enviados);
        return enviados;
    }

    /** Solo las que todavía toca avisar y de negocios a los que les sigue correspondiendo facturar. */
    static List<FacturaNegocio> aptas(List<FacturaNegocio> candidatas, Map<Long, Empresa> negocios, LocalDateTime ahora) {
        List<FacturaNegocio> out = new ArrayList<>();
        for (FacturaNegocio f : candidatas) {
            Empresa e = negocios.get(f.getEmpresaId());
            if (e == null || !FacturaNegocioCalculo.leCorrespondeFacturar(e.getSituacionFiscal(), e.isFiscalVerificado())) continue;
            if (FacturaNegocioRecordatorioCalculo.toca(f.getEstado(), f.getFechaLimite(), f.getRecordatorios(),
                f.getUltimoRecordatorio(), ahora)) {
                out.add(f);
            }
        }
        return out;
    }

    private void avisarNegocio(FacturaNegocio f, Empresa e, Contacto c, LocalDate hoy) {
        int numero = f.getRecordatorios() + 1;
        String destino = c != null ? c.correo() : e.getCorreoEmpresa();
        if (destino != null && !destino.isBlank()) {
            correo.enviarRecordatorioFacturaHotclick(destino, c != null ? c.nombre() : nombre(e),
                f.getPeriodoDesde() + " al " + f.getPeriodoHasta(), String.valueOf(f.getFechaLimite()),
                (int) Math.min(Integer.MAX_VALUE, f.getMontoCrc()), numero, FacturaNegocioRecordatorioCalculo.MAX_RECORDATORIOS);
        }
        telegram.notificarRecordatorioFacturaHotclick(f.getEmpresaId(), FacturaNegocioCalculo.diasRestantes(hoy, f.getFechaLimite()));
    }

    private void avisarAdminPendientes(int enviados, LocalDate hoy) {
        try {
            avisosAdmin.registrar(FacturaNegocioRecordatorioCalculo.claveSemanal(hoy),
                FacturaNegocioRecordatorioCalculo.TIPO_AVISO_PENDIENTES,
                "Facturas de negocios con el plazo vencido",
                "Se recordó a " + enviados + " negocio(s) que suban su factura de la quincena. "
                    + "Revisá Facturas de negocios, sección Facturas pendientes.",
                hoy);
        } catch (RuntimeException ex) {
            log.warn("[factura-negocio] no se pudo crear el aviso del ADMIN: {}", ex.getClass().getSimpleName());
        }
    }

    /** Totales de lo adeudado de las quincenas del trimestre de {@code hoy} ya generadas. */
    public Resumen totalesTrimestre(LocalDate hoy) {
        Periodo t = FacturaNegocioRecordatorioCalculo.trimestreDe(hoy);
        List<Object[]> filas = repo.totalesAdeudados(t.desde(), t.hasta());
        Object[] fila = filas.isEmpty() ? new Object[] {0L, 0L, 0L} : filas.get(0);
        return FacturaNegocioRecordatorioCalculo.resumen(largo(fila[0]), largo(fila[1]), largo(fila[2]));
    }

    /**
     * En los últimos {@link FacturaNegocioRecordatorioCalculo#DIAS_ANTES_CIERRE_TRIMESTRE} días del trimestre deja un
     * aviso al ADMIN con lo que falta. Uno por trimestre (clave única). Sin faltantes no avisa.
     */
    public boolean avisarCierreTrimestral(LocalDate hoy) {
        if (!FacturaNegocioRecordatorioCalculo.tocaResumenTrimestral(hoy)) return false;
        Periodo t = FacturaNegocioRecordatorioCalculo.trimestreDe(hoy);
        Resumen r = totalesTrimestre(hoy);
        if (r.facturasFaltantes() == 0) return false;
        return avisosAdmin.registrar(FacturaNegocioRecordatorioCalculo.claveTrimestre(t),
            FacturaNegocioRecordatorioCalculo.TIPO_AVISO_TRIMESTRE,
            "Cierre del trimestre: " + r.facturasFaltantes() + " factura(s) de negocios sin subir",
            textoTrimestre(t, r), t.hasta());
    }

    static String textoTrimestre(Periodo t, Resumen r) {
        NumberFormat nf = NumberFormat.getInstance(Locale.forLanguageTag("es-CR"));
        return "Trimestre del " + t.desde() + " al " + t.hasta() + ": faltan " + r.facturasFaltantes()
            + " factura(s) de " + r.negocios() + " negocio(s), ₡" + nf.format(r.montoSinFacturarCrc())
            + " sin facturar y unos ₡" + nf.format(r.ivaSinRespaldarCrc())
            + " de IVA sin respaldar (estimado con la tarifa general del 13 %).";
    }

    /** "Facturas pendientes" por negocio y el resumen del trimestre en curso. Solo ADMIN de plataforma. */
    public Map<String, Object> pendientes() {
        if (!companyScope.isAdminIT() || companyScope.isImpersonating()) {
            throw new TenantAccessDeniedException("Solo un administrador de plataforma ve las facturas pendientes");
        }
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        List<Object[]> filas = repo.pendientesPorNegocio(hoy, PageRequest.of(0, MAX_NEGOCIOS_LISTA));
        Map<Long, Empresa> negocios = porId(empresas.findAllById(idsDeFilas(filas)));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("negocios", filasNegocio(filas, negocios));
        m.put("trimestre", vistaTrimestre(hoy));
        m.put("intervaloDias", FacturaNegocioRecordatorioCalculo.INTERVALO_DIAS);
        m.put("maxRecordatorios", FacturaNegocioRecordatorioCalculo.MAX_RECORDATORIOS);
        return m;
    }

    private Map<String, Object> vistaTrimestre(LocalDate hoy) {
        Periodo t = FacturaNegocioRecordatorioCalculo.trimestreDe(hoy);
        Resumen r = totalesTrimestre(hoy);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("desde", t.desde());
        m.put("hasta", t.hasta());
        m.put("diasParaCierre", ChronoUnit.DAYS.between(hoy, t.hasta()));
        m.put("facturasFaltantes", r.facturasFaltantes());
        m.put("negocios", r.negocios());
        m.put("montoSinFacturarCrc", r.montoSinFacturarCrc());
        m.put("ivaSinRespaldarCrc", r.ivaSinRespaldarCrc());
        return m;
    }

    static List<Map<String, Object>> filasNegocio(List<Object[]> filas, Map<Long, Empresa> negocios) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] f : filas) {
            Long empresaId = (Long) f[0];
            long monto = largo(f[2]);
            Empresa e = negocios.get(empresaId);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("empresaId", empresaId);
            m.put("nombreNegocio", e == null ? null : nombre(e));
            m.put("facturas", largo(f[1]));
            m.put("vencidas", largo(f[3]));
            m.put("montoCrc", monto);
            m.put("ivaEstimadoCrc", FacturaNegocioRecordatorioCalculo.ivaIncluido(monto));
            m.put("limiteMasAntiguo", f[4]);
            m.put("recordatorios", largo(f[5]));
            out.add(m);
        }
        return out;
    }

    /** Primer emprendedor activo de cada negocio (la consulta viene ordenada por id). */
    static Map<Long, Contacto> contactos(List<Object[]> filas) {
        Map<Long, Contacto> out = new HashMap<>();
        for (Object[] f : filas) {
            String c = (String) f[1];
            if (c != null && !c.isBlank()) out.putIfAbsent((Long) f[0], new Contacto(c, (String) f[2]));
        }
        return out;
    }

    private static Set<Long> empresaIds(List<FacturaNegocio> facturas) {
        Set<Long> ids = new LinkedHashSet<>();
        for (FacturaNegocio f : facturas) ids.add(f.getEmpresaId());
        return ids;
    }

    private static Set<Long> idsDeFilas(List<Object[]> filas) {
        Set<Long> ids = new LinkedHashSet<>();
        for (Object[] f : filas) ids.add((Long) f[0]);
        return ids;
    }

    private static Map<Long, Empresa> porId(List<Empresa> lista) {
        Map<Long, Empresa> m = new HashMap<>();
        for (Empresa e : lista) m.put(e.getId(), e);
        return m;
    }

    private static long largo(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static String nombre(Empresa e) {
        return e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa();
    }
}
