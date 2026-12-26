package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.apariencia.AparienciaTiendaService;
import com.hotclick.service.contenido.ContenidoLimites.FrecuenciaExcedidaException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * Apariencia de la tienda, solo para el dueño del negocio. El negocio sale SIEMPRE de la sesión. Apagado
 * ({@code hotclick.tienda.apariencia.enabled}): el GET devuelve {@code data} vacío y las escrituras responden 404 en
 * {@code AparienciaFlagFilter}, antes de llegar acá.
 */
@RestController
@RequestMapping("/api/empresa/apariencia")
public class EmpresaAparienciaController {

    private final AparienciaTiendaService service;
    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;

    public EmpresaAparienciaController(AparienciaTiendaService service, CompanyScope companyScope,
                                       PropietarioGuard propietarioGuard) {
        this.service = service;
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> obtener() {
        if (!service.habilitada()) return ResponseEntity.ok(ResponseDTO.success("Apariencia de la tienda", Map.of()));
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return sinEmpresa();
        if (!propietarioGuard.puedeLeerDatosDueno(empresaId)) return soloPropietario();
        return ResponseEntity.ok(ResponseDTO.success("Apariencia de la tienda", service.obtener(empresaId)));
    }

    /** Cuerpo: {@code temaId}, {@code fondoUrl} y {@code fondoModo}, todos opcionales; cualquier otra clave se ignora. */
    @PutMapping
    public ResponseEntity<ResponseDTO> actualizar(@RequestBody Map<String, String> body) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return sinEmpresa();
        if (!propietarioGuard.puedeGestionarEmpresa(empresaId)) return soloPropietario();
        return ResponseEntity.ok(ResponseDTO.success("Apariencia guardada", service.actualizar(empresaId, body)));
    }

    /** Solo sube la imagen y devuelve {@code fondoUrl}; la tienda cambia cuando el dueño la guarda con el PUT. */
    @PostMapping("/fondo")
    public ResponseEntity<ResponseDTO> subirFondo(@RequestParam("file") MultipartFile file) throws IOException {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return sinEmpresa();
        if (!propietarioGuard.puedeGestionarEmpresa(empresaId)) return soloPropietario();
        return ResponseEntity.ok(ResponseDTO.success("Fondo subido", service.subirFondo(empresaId, file)));
    }

    @DeleteMapping("/fondo")
    public ResponseEntity<ResponseDTO> quitarFondo() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) return sinEmpresa();
        if (!propietarioGuard.puedeGestionarEmpresa(empresaId)) return soloPropietario();
        return ResponseEntity.ok(ResponseDTO.success("Fondo quitado", service.quitarFondo(empresaId)));
    }

    /** Cuota diaria de subidas del negocio agotada: 429 con Retry-After. */
    @ExceptionHandler(FrecuenciaExcedidaException.class)
    public ResponseEntity<ResponseDTO> demasiadas(FrecuenciaExcedidaException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header("Retry-After", String.valueOf(e.getReintentarSegundos()))
            .body(ResponseDTO.error(e.getMessage(), Map.of("codigo", "DEMASIADAS_SUBIDAS")));
    }

    private static ResponseEntity<ResponseDTO> sinEmpresa() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(ResponseDTO.error("Sin empresa asociada", Map.of("codigo", EmpresaRequeridaException.CODIGO)));
    }

    private static ResponseEntity<ResponseDTO> soloPropietario() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error(PropietarioGuard.MSG));
    }
}
