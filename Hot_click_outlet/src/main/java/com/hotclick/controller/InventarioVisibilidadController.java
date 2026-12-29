package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.security.VisibilidadEmpleado;
import com.hotclick.security.VisibilidadEmpleado.Dato;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Qué ve el equipo de inventario: lo configura el dueño en PyME y Negocio Plus. */
@RestController
@RequestMapping("/api/empresa/inventario-visibilidad")
@PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
public class InventarioVisibilidadController {

    static final String SIN_PLAN = "Esta opción está en los planes PyME y Negocio Plus.";

    public record Cambio(@NotNull Boolean bodega, @NotNull Boolean existencias, @NotNull Boolean costos) {}

    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final EmpresaRepository empresas;
    private final VisibilidadEmpleado visibilidad;

    public InventarioVisibilidadController(CompanyScope companyScope, PropietarioGuard propietarioGuard,
                                           EmpresaRepository empresas, VisibilidadEmpleado visibilidad) {
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.empresas = empresas;
        this.visibilidad = visibilidad;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> ver() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return ResponseEntity.badRequest().body(ResponseDTO.error("Empresa requerida"));
        Empresa empresa = empresas.findByIdWithPlan(empresaId).orElse(null);
        if (empresa == null) return ResponseEntity.badRequest().body(ResponseDTO.error("Empresa requerida"));
        return ResponseEntity.ok(ResponseDTO.success("OK", respuesta(empresa)));
    }

    @PutMapping
    public ResponseEntity<ResponseDTO> guardar(@Valid @RequestBody Cambio cambio) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return ResponseEntity.badRequest().body(ResponseDTO.error("Empresa requerida"));
        if (!propietarioGuard.puedeEditarNegocio(empresaId)) return denegado(PropietarioGuard.MSG);
        Empresa empresa = empresas.findByIdWithPlan(empresaId).orElse(null);
        if (empresa == null || !VisibilidadEmpleado.planConFuncion(empresa)) return denegado(SIN_PLAN);
        empresa.setEmpleadoVeBodega(cambio.bodega());
        empresa.setEmpleadoVeExistencias(cambio.existencias());
        empresa.setEmpleadoVeCostos(cambio.costos());
        empresas.save(empresa);
        return ResponseEntity.ok(ResponseDTO.success("Guardado", respuesta(empresa)));
    }

    private Map<String, Object> respuesta(Empresa empresa) {
        boolean disponible = VisibilidadEmpleado.planConFuncion(empresa);
        Set<Dato> ocultos = visibilidad.ocultos(empresa.getId());
        Map<String, Object> mapa = new LinkedHashMap<>();
        mapa.put("disponible", disponible);
        mapa.put("puedeConfigurar", disponible && propietarioGuard.puedeEditarNegocio(empresa.getId()));
        mapa.put("ve", Map.of("bodega", !ocultos.contains(Dato.BODEGA),
            "existencias", !ocultos.contains(Dato.EXISTENCIAS), "costos", !ocultos.contains(Dato.COSTOS)));
        // La configuración del negocio solo la lee quien ve los datos del dueño.
        if (propietarioGuard.puedeLeerDatosDueno(empresa.getId())) {
            mapa.put("empleado", Map.of("bodega", empresa.isEmpleadoVeBodega(),
                "existencias", empresa.isEmpleadoVeExistencias(), "costos", empresa.isEmpleadoVeCostos()));
        }
        return mapa;
    }

    private static ResponseEntity<ResponseDTO> denegado(String mensaje) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(mensaje));
    }
}
