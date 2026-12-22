package com.hotclick.service.encargofoto;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.EncargoFotoAviso;
import com.hotclick.model.SolicitudServicio;
import com.hotclick.repository.EncargoFotoAvisoRepository;
import com.hotclick.repository.SolicitudServicioRepository;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Lecturas y escrituras de los encargos, en transacciones cortas y sin correo ni otra red adentro. */
@Component
public class EncargoFotoAlmacen {

    private final SolicitudServicioRepository solicitudes;
    private final EncargoFotoAvisoRepository avisos;

    public EncargoFotoAlmacen(SolicitudServicioRepository solicitudes, EncargoFotoAvisoRepository avisos) {
        this.solicitudes = solicitudes;
        this.avisos = avisos;
    }

    @Transactional
    public SolicitudServicio crear(SolicitudServicio solicitud, List<Long> empresas) {
        SolicitudServicio guardada = solicitudes.save(solicitud);
        avisos.saveAll(EncargoFotoAviso.para(guardada.getId(), empresas));
        return guardada;
    }

    /** Solo encargos nacidos en la foto: por esta vía no se tocan las solicitudes de Servicios HOT. */
    @Transactional(readOnly = true)
    public SolicitudServicio buscar(Long id) {
        return solicitudes.findByIdAndOrigen(id, SolicitudServicio.ORIGEN_FOTO)
            .orElseThrow(() -> new RecursoNoEncontradoException("Encargo", id));
    }

    @Transactional
    public SolicitudServicio guardar(SolicitudServicio solicitud) {
        return solicitudes.save(solicitud);
    }

    @Transactional(readOnly = true)
    public List<EncargoFotoAviso> avisosDe(List<Long> solicitudIds) {
        return solicitudIds.isEmpty() ? List.of() : avisos.findBySolicitudIdInOrderByIdAsc(solicitudIds);
    }

    @Transactional
    public boolean reclamarEnvio(Long avisoId) {
        return avisos.reclamarEnvio(avisoId, LocalDateTime.now(Constants.ZONA_CR)) == 1;
    }

    @Transactional
    public void liberarEnvio(Long avisoId) {
        avisos.liberarEnvio(avisoId);
    }
}
