package com.hotclick.controller;

import com.hotclick.dto.MetodoCobroCreateRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.MetodoCobroCambioService;
import com.hotclick.service.MetodoCobroService;
import com.hotclick.service.onvo.cuenta.CuentaOnvoService;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/metodos-cobro")
public class MetodoCobroController {

    private final MetodoCobroService metodoCobroService;
    private final MetodoCobroCambioService metodoCobroCambioService;
    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final CuentaOnvoService cuentaOnvoService;

    public MetodoCobroController(
            MetodoCobroService metodoCobroService,
            MetodoCobroCambioService metodoCobroCambioService,
            CompanyScope companyScope,
            PropietarioGuard propietarioGuard,
            CuentaOnvoService cuentaOnvoService) {
        this.cuentaOnvoService = cuentaOnvoService;
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.metodoCobroService = metodoCobroService;
        this.metodoCobroCambioService = metodoCobroCambioService;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> listar() {
        // QA2-área2: datos bancarios. Soporte también lee: MetodoCobroDto solo lleva la máscara, nunca el destino.
        if (!propietarioGuard.puedeLeerDatosDueno(companyScope.getCurrentEmpresaIdOrOwn())) return soloPropietario();
        return ResponseEntity.ok(ResponseDTO.success("Métodos de cobro", metodoCobroService.listar()));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> crear(@Valid @RequestBody MetodoCobroCreateRequest req) {
        if (!puedeGestionar()) return soloPropietario(); // A2
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ResponseDTO.success("Método de cobro guardado", metodoCobroService.crear(req)));
    }

    @PutMapping("/{id}/predeterminado")
    public ResponseEntity<ResponseDTO> marcarPredeterminado(@PathVariable Long id) {
        if (!puedeGestionar()) return soloPropietario(); // A2
        return ResponseEntity.ok(
                ResponseDTO.success("Método predeterminado actualizado", metodoCobroService.marcarPredeterminado(id)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ResponseDTO> solicitarCambio(
            @PathVariable Long id,
            @Valid @RequestBody MetodoCobroCreateRequest req) {
        if (!puedeGestionar()) return soloPropietario(); // A2
        return ResponseEntity.ok(ResponseDTO.success(
                "Cambio enviado a revisión", metodoCobroCambioService.solicitarCambio(id, req)));
    }

    /**
     * Registro del negocio en ONVO (cuenta conectada para el reparto de cobros). El estado lo ve quien gestiona
     * el negocio; el enlace de registro solo el propietario con su propia sesión (nunca en sesión de soporte).
     */
    @GetMapping("/onvo")
    public ResponseEntity<ResponseDTO> estadoOnvo() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (!puedeGestionar()) return soloPropietario();
        var r = new java.util.LinkedHashMap<>(cuentaOnvoService.estadoParaPropietario(empresaId, false));
        boolean esDueno = propietarioGuard.esPropietarioSinSoporte(empresaId);
        if (!esDueno) r.put("enlace", null);
        r.put("puedeCompletar", esDueno);
        return ResponseEntity.ok(ResponseDTO.success("Registro en ONVO", r));
    }

    /** Deja la cuenta ONVO creada y devuelve un enlace de registro vigente (lo renueva si venció). */
    @PostMapping("/onvo/enlace")
    public ResponseEntity<ResponseDTO> enlaceOnvo() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        propietarioGuard.exigirPropietario(empresaId);
        return ResponseEntity.ok(ResponseDTO.success("Registro en ONVO",
            cuentaOnvoService.estadoParaPropietario(empresaId, true)));
    }

    /** A2: LECTOR/EDITOR llevan rol Spring EMPRENDEDOR; cambiar dónde se cobra es solo del PROPIETARIO o ADMIN. */
    private boolean puedeGestionar() {
        return propietarioGuard.puedeGestionarEmpresa(companyScope.getCurrentEmpresaIdOrOwn());
    }

    private static ResponseEntity<ResponseDTO> soloPropietario() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(PropietarioGuard.MSG));
    }
}
