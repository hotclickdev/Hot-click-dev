package com.hotclick.service.contenido;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.repository.ContenidoSubidaRepository;
import com.hotclick.repository.EmpresaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Registro de lo que cada negocio sube (fotos y videos). Es la fuente de verdad del estado de una subida: el estado
 * se lee de acá y nunca se deduce de en qué bucket está el archivo. Toda consulta va por {@code empresaId}.
 */
@Service
public class ContenidoSubidaService {

    private final ContenidoSubidaRepository repo;
    private final EmpresaRepository empresaRepository;

    public ContenidoSubidaService(ContenidoSubidaRepository repo, EmpresaRepository empresaRepository) {
        this.repo = repo;
        this.empresaRepository = empresaRepository;
    }

    /** Videos que cuentan para el cupo: todo menos lo rechazado. */
    @Transactional(readOnly = true)
    public long contarVideos(Long empresaId) {
        return repo.countByEmpresaIdAndTipoAndVeredictoNot(empresaId, ContenidoSubida.VIDEO, ContenidoSubida.RECHAZADA);
    }

    /**
     * Registra un video aceptado. Bloquea la fila de la empresa mientras cuenta y guarda, para que dos subidas a la
     * vez no se pasen del cupo del plan.
     */
    @Transactional
    public void registrarVideo(Long empresaId, String clave, String veredicto, String sha256, int cupo) {
        empresaRepository.findByIdForUpdate(empresaId);
        if (contarVideos(empresaId) >= cupo) {
            throw new PlanLimitException("Llegaste al límite de " + cupo + " videos subidos de tu plan. "
                + "Borrá uno o pegá un enlace de YouTube, Instagram o TikTok.", "videos", "Mejorá tu plan en Configuración → Plan.");
        }
        repo.save(new ContenidoSubida(empresaId, clave, ContenidoSubida.VIDEO, veredicto, sha256));
    }

    /** Deja constancia de un video que el filtro rechazó (no se guardó el archivo). */
    @Transactional
    public void registrarVideoRechazado(Long empresaId, String clave, String sha256) {
        repo.save(new ContenidoSubida(empresaId, clave, ContenidoSubida.VIDEO, ContenidoSubida.RECHAZADA, sha256));
    }

    /** True si este negocio ya tuvo rechazado un video con el mismo contenido. */
    public boolean videoRechazado(Long empresaId, String sha256) {
        return repo.existsByEmpresaIdAndSha256AndVeredicto(empresaId, sha256, ContenidoSubida.RECHAZADA);
    }

    @Transactional
    public void registrarImagen(Long empresaId, String url, boolean enRevision) {
        if (url == null || url.length() > 500 || repo.findByClave(url).isPresent()) return;
        repo.save(new ContenidoSubida(empresaId, url, ContenidoSubida.IMAGEN,
            enRevision ? ContenidoSubida.EN_REVISION : ContenidoSubida.APROBADA, null));
    }

    /** Veredicto de una subida de ESTE negocio; vacío si no existe o es de otro negocio. */
    @Transactional(readOnly = true)
    public Optional<String> veredicto(Long empresaId, String clave) {
        if (empresaId == null || clave == null) return Optional.empty();
        Optional<ContenidoSubida> fila = repo.findByEmpresaIdAndClave(empresaId, clave);
        return fila.isPresent() ? Optional.of(fila.get().getVeredicto()) : Optional.empty();
    }

    @Transactional
    public void marcar(String clave, String veredicto) {
        repo.findByClave(clave).ifPresent(s -> {
            s.setVeredicto(veredicto);
            repo.save(s);
        });
    }

    @Transactional
    public void eliminar(String clave) {
        // Lo rechazado se conserva: es lo que impide volver a subir el mismo archivo.
        repo.findByClave(clave).filter(s -> !ContenidoSubida.RECHAZADA.equals(s.getVeredicto())).ifPresent(repo::delete);
    }

    /** Videos subidos antes de {@code limite} que ningún contenido usa (máximo 100 por pasada). */
    @Transactional(readOnly = true)
    public List<ContenidoSubida> huerfanas(LocalDateTime limite) {
        return repo.huerfanasAntesDe(limite, PageRequest.of(0, 100));
    }
}
