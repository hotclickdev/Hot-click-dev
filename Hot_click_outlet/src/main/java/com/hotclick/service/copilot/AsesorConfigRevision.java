package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Herramienta {@code revisar_configuracion}: SOLO LECTURA. Resume qué falta para empezar a vender (cobro, bodega,
 * datos fiscales, ficha de productos). Devuelve únicamente sí/no y conteos: nunca cédulas, claves ni rutas de
 * certificados.
 */
@Component
class AsesorConfigRevision {

    @Autowired private MetodoCobroRepository metodoCobroRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private AiCopilotContextBuilder contextBuilder;

    String revisar(Long empresaId) {
        Empresa e = empresaRepository.findById(empresaId).orElse(null);
        if (e == null) return "No se pudo revisar la configuración en este momento.";
        long cobros = metodoCobroRepository.countByEmpresa_IdAndActivoTrue(empresaId);
        long bodegas = bodegaRepository.countByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO);
        boolean cedula = hay(e.getCedulaJuridica());
        boolean actividad = hay(e.getActividadEconomica());
        boolean usuarioHacienda = hay(e.getUsuarioHacienda());
        boolean certificado = hay(e.getCertP12Path());

        StringBuilder sb = new StringBuilder();
        sb.append("Método de cobro activo: ").append(cobros > 0 ? "sí (" + cobros + ")" : "NO (pantalla: cobro)").append(".\n");
        sb.append("Bodegas activas: ").append(bodegas > 0 ? String.valueOf(bodegas) : "0 (pantalla: bodegas)").append(".\n");
        sb.append("Datos fiscales — cédula jurídica: ").append(siNo(cedula))
          .append(", actividad económica: ").append(siNo(actividad))
          .append(", usuario de Hacienda: ").append(siNo(usuarioHacienda))
          .append(", certificado: ").append(siNo(certificado)).append(" (pantalla: opciones).\n");
        sb.append(contextBuilder.getPerfilMarca(empresaId));
        return sb.toString();
    }

    private static boolean hay(String v) {
        return v != null && !v.isBlank();
    }

    private static String siNo(boolean v) {
        return v ? "sí" : "FALTA";
    }
}
