package com.hotclick.security;

import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.negocio.PlanPublico;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Qué datos de inventario NO se le envían a un miembro del equipo, según lo que marcó el dueño. Marcarlo es de PyME
 * y Negocio Plus; lo ya oculto sigue oculto si el negocio baja de plan.
 * El dueño, el ADMIN de plataforma y la sesión «Ver como el negocio» ven todo.
 */
@Component
public class VisibilidadEmpleado {

    public enum Dato { BODEGA, EXISTENCIAS, COSTOS }

    /** Catálogo público: cualquier visitante sin sesión ya ve ahí la bodega de despacho y el stock. */
    private static final Pattern CATALOGO_PUBLICO = Pattern.compile(
        "/api/productos(/(destacados|carrusel|en-oferta|marca/\\d+|\\d+(/(variantes|recomendaciones))?))?/?|/api/tienda/.*");

    private static final String ATRIBUTO_CACHE = VisibilidadEmpleado.class.getName() + ".";

    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final EmpresaRepository empresas;

    public VisibilidadEmpleado(CompanyScope companyScope, PropietarioGuard propietarioGuard, EmpresaRepository empresas) {
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.empresas = empresas;
    }

    public static boolean planConFuncion(Empresa e) {
        String nombre = e.getPlan() != null ? e.getPlan().getNombre() : e.getPlanSaas();
        return !PlanPublico.EMPRENDEDOR.equals(PlanPublico.de(nombre));
    }

    public boolean oculta(Long empresaId, Dato dato) {
        return ocultos(empresaId).contains(dato);
    }

    /** Como {@link #oculta(Long, Dato)}, sin recortar lo que el catálogo público ya muestra a cualquiera. */
    public boolean oculta(Producto producto, Dato dato) {
        if (!oculta(producto.getEmpresaId(), dato)) return false;
        return dato == Dato.COSTOS || !Boolean.TRUE.equals(producto.getVisibleCatalogo()) || !esCatalogoPublico();
    }

    /** Canales sin sesión web (Telegram): quien llama ya validó la membresía y sabe si es el dueño. */
    public Set<Dato> ocultosPara(Long empresaId, boolean esDueno) {
        return empresaId == null || esDueno ? Set.of() : segunNegocio(empresaId);
    }

    @SuppressWarnings("unchecked")
    public Set<Dato> ocultos(Long empresaId) {
        if (empresaId == null) return Set.of();
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        String clave = ATRIBUTO_CACHE + empresaId;
        if (attrs != null && attrs.getAttribute(clave, RequestAttributes.SCOPE_REQUEST) instanceof Set<?> previo) {
            return (Set<Dato>) previo;
        }
        Set<Dato> resultado = calcular(empresaId);
        if (attrs != null) attrs.setAttribute(clave, resultado, RequestAttributes.SCOPE_REQUEST);
        return resultado;
    }

    private Set<Dato> calcular(Long empresaId) {
        if (companyScope.getCurrentUser() == null || propietarioGuard.puedeLeerDatosDueno(empresaId)) return Set.of();
        try {
            companyScope.assertCanAccessNullable(empresaId);
        } catch (TenantAccessDeniedException e) {
            return Set.of(); // Ajeno al negocio: lo interno ya lo corta VisibilidadCamposInternos.
        }
        return segunNegocio(empresaId);
    }

    private Set<Dato> segunNegocio(Long empresaId) {
        Empresa empresa = empresas.findByIdWithPlan(empresaId).orElse(null);
        if (empresa == null) return Set.of();
        EnumSet<Dato> ocultos = EnumSet.noneOf(Dato.class);
        if (!empresa.isEmpleadoVeBodega()) ocultos.add(Dato.BODEGA);
        if (!empresa.isEmpleadoVeExistencias()) ocultos.add(Dato.EXISTENCIAS);
        if (!empresa.isEmpleadoVeCostos()) ocultos.add(Dato.COSTOS);
        return Collections.unmodifiableSet(ocultos);
    }

    private static boolean esCatalogoPublico() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) return false;
        HttpServletRequest req = attrs.getRequest();
        return "GET".equals(req.getMethod()) && CATALOGO_PUBLICO.matcher(req.getRequestURI()).matches();
    }
}
