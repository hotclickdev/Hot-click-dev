package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.onvo.cuenta.EnlacePagoOnvoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** El negocio ve solo sus enlaces de pago abiertos: la empresa sale de la sesión, nunca del cliente. */
@RestController
@RequestMapping("/api/empresa/enlaces-pago")
public class EmpresaEnlacePagoController {

    public record AvisoEnlace(Long id, int montoCrc, String motivo, String url) {}

    private static final int MAX_LIST_ABIERTOS = 20;

    private final CompanyScope companyScope;
    private final EnlacePagoOnvoService enlaces;
    private final PropietarioGuard propietarioGuard;

    public EmpresaEnlacePagoController(CompanyScope companyScope, EnlacePagoOnvoService enlaces,
                                       PropietarioGuard propietarioGuard) {
        this.companyScope = companyScope;
        this.enlaces = enlaces;
        this.propietarioGuard = propietarioGuard;
    }

    @GetMapping("/abiertos")
    public ResponseEntity<ResponseDTO> abiertos() {
        Long empresaId = companyScope.requireEmpresaId();
        if (!propietarioGuard.puedeLeerDatosDueno(empresaId)) { // N-029: dinero del dueño
            return ResponseEntity.status(403).body(ResponseDTO.error(PropietarioGuard.MSG));
        }
        List<AvisoEnlace> l = enlaces.abiertosDe(empresaId).stream().limit(MAX_LIST_ABIERTOS)
            .map(e -> new AvisoEnlace(e.getId(), e.getMontoCrc(), e.getMotivo(), e.getUrl())).toList();
        return ResponseEntity.ok(ResponseDTO.success("Enlaces de pago abiertos", l));
    }
}
