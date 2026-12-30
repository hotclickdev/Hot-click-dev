package com.hotclick.service.encargofoto;

import com.hotclick.catalogo.CatalogoPublicoGate;
import com.hotclick.dto.EncargoFotoAdminDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.EncargoFotoAviso;
import com.hotclick.model.SolicitudServicio;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.utils.EmpresaNombre;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Negocios de un encargo: resolver los que eligió el comprador, mostrarlos en la bandeja y avisarles. */
@Service
public class EncargoFotoNegocios {

    static final String LLAVE_TOPE = "encargo-foto:avisos-negocios";
    private static final int UN_DIA = 86_400;

    /** Cuántos avisos salieron y cuántos quedaron pendientes (tope diario, correo caído o negocio ya no público). */
    public record Envio(int enviados, int pendientes) {}

    private final EmpresaRepository empresas;
    private final EncargoFotoAlmacen almacen;
    private final EncargoFotoCorreo correo;
    private final EncargoFotoConfig config;
    private final RateLimiter limiter;

    public EncargoFotoNegocios(EmpresaRepository empresas, EncargoFotoAlmacen almacen, EncargoFotoCorreo correo,
                               EncargoFotoConfig config, RateLimiter limiter) {
        this.empresas = empresas;
        this.almacen = almacen;
        this.correo = correo;
        this.config = config;
        this.limiter = limiter;
    }

    /** Ids de los negocios elegidos. Uno que no exista o no sea público se ignora sin decir por qué. */
    public List<Long> resolver(Collection<String> slugs) {
        if (!config.avisarNegocios()) return List.of();
        return slugs.stream().map(empresas::findBySlug).flatMap(Optional::stream)
            .filter(EncargoFotoNegocios::esPublico).map(Empresa::getId).distinct().toList();
    }

    /** Lo dispara el administrador. Cada aviso se reclama antes de enviarse, así un doble clic no lo repite. */
    public Envio avisar(SolicitudServicio encargo) {
        List<EncargoFotoAviso> pendientes = almacen.avisosDe(List.of(encargo.getId())).stream()
            .filter(a -> EncargoFotoAviso.AUTORIZADO.equals(a.getEstado()))
            .limit(EncargoFotoConfig.MAX_NEGOCIOS)
            .toList();
        Map<Long, Empresa> porId = porId(pendientes);
        int enviados = 0;
        for (EncargoFotoAviso aviso : pendientes) {
            if (enviarUno(encargo, aviso, porId.get(aviso.getEmpresaId()))) enviados++;
        }
        return new Envio(enviados, pendientes.size() - enviados);
    }

    private boolean enviarUno(SolicitudServicio encargo, EncargoFotoAviso aviso, Empresa empresa) {
        if (empresa == null || !esPublico(empresa) || !almacen.reclamarEnvio(aviso.getId())) return false;
        // Falla cerrado: si no se puede contar, no se envía.
        boolean salio = limiter.tryAcquireEstricto(LLAVE_TOPE, config.topeDiarioAvisos(), UN_DIA)
            && correo.avisarNegocio(empresa.getCorreoEmpresa(), encargo);
        if (!salio) almacen.liberarEnvio(aviso.getId());
        return salio;
    }

    /** Negocios de varios encargos en dos consultas (avisos y empresas), agrupados por encargo. */
    public Map<Long, List<EncargoFotoAdminDTO.Negocio>> porEncargo(List<Long> encargoIds) {
        List<EncargoFotoAviso> avisos = almacen.avisosDe(encargoIds);
        Map<Long, Empresa> porId = porId(avisos);
        Map<Long, List<EncargoFotoAdminDTO.Negocio>> salida = new HashMap<>();
        for (EncargoFotoAviso a : avisos) {
            Empresa e = porId.get(a.getEmpresaId());
            if (e == null) continue;
            salida.computeIfAbsent(a.getSolicitudId(), k -> new java.util.ArrayList<>())
                .add(new EncargoFotoAdminDTO.Negocio(e.getSlug(), EmpresaNombre.mostrar(e, e.getSlug()), a.getEstado()));
        }
        return salida;
    }

    private Map<Long, Empresa> porId(List<EncargoFotoAviso> avisos) {
        List<Long> ids = avisos.stream().map(EncargoFotoAviso::getEmpresaId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Empresa> mapa = new HashMap<>();
        if (!ids.isEmpty()) empresas.findAllById(ids).forEach(e -> mapa.put(e.getId(), e));
        return mapa;
    }

    /** Misma regla del catálogo público: aprobado (ACTIVO), visible, con membresía y que no sea de prueba. */
    static boolean esPublico(Empresa e) {
        return "ACTIVO".equals(e.getEstadoEmpresa()) && Boolean.TRUE.equals(e.getVisibilidadPublica())
            && !e.isEsPrueba() && CatalogoPublicoGate.membresiaConfirmada(e.getEstadoPlan());
    }
}
