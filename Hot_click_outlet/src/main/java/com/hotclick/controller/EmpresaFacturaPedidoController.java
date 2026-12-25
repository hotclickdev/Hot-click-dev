package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.fiscal.facturanegocio.XmlSeguro;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaService;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaVista;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * "Mi dinero → Facturas de pedidos". La empresa sale siempre de la sesión (CompanyScope); una obligación de otro
 * negocio responde 404. Lectura para todo el equipo; subir el XML solo el propietario y nunca en soporte.
 */
@RestController
@RequestMapping("/api/empresa/factura-pedidos")
public class EmpresaFacturaPedidoController {

    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final ObligacionFacturaVista vista;
    private final ObligacionFacturaService servicio;

    public EmpresaFacturaPedidoController(CompanyScope companyScope, PropietarioGuard propietarioGuard,
                                          ObligacionFacturaVista vista, ObligacionFacturaService servicio) {
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.vista = vista;
        this.servicio = servicio;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> resumen() {
        Long empresaId = companyScope.requireEmpresaId();
        // Los datos del comprador solo los ve el propietario (nunca el equipo ni soporte).
        boolean propietario = !companyScope.isImpersonating() && propietarioGuard.puedeGestionarEmpresa(empresaId);
        // N-029: el recargo y el enlace de pago son dinero del dueño (también para ADMIN y soporte); el equipo, no.
        boolean verDinero = propietarioGuard.puedeLeerDatosDueno(empresaId);
        return ResponseEntity.ok(ResponseDTO.success("Facturas de pedidos", vista.delNegocio(empresaId, propietario, verDinero)));
    }

    @PostMapping(value = "/{id}/xml", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ResponseDTO> subirXml(@PathVariable Long id, @RequestParam("xml") MultipartFile xml) {
        Long empresaId = companyScope.requireEmpresaId();
        if (companyScope.isImpersonating() || !propietarioGuard.puedeGestionarEmpresa(empresaId)) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Solo el propietario del negocio puede subir la factura."));
        }
        if (xml == null || xml.isEmpty()) return ResponseEntity.badRequest().body(ResponseDTO.error("Subí el XML de la factura."));
        if (xml.getSize() > XmlSeguro.MAX_BYTES) return ResponseEntity.status(413).body(ResponseDTO.error("El archivo puede pesar como máximo 1 MB."));
        try {
            ObligacionFacturaService.ResultadoXml r = servicio.subirXml(empresaId, id, xml.getBytes());
            return ResponseEntity.ok(ResponseDTO.success(r.aceptada() ? "Factura recibida" : "Revisá la factura", r));
        } catch (ObligacionFacturaService.ConflictoObligacionException e) {
            return ResponseEntity.status(409).body(ResponseDTO.error(e.getMessage()));
        } catch (IOException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("No se pudo leer el archivo."));
        }
    }
}
