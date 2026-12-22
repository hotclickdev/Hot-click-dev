package com.hotclick.model;

import com.hotclick.utils.Constants;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.util.List;

/** Negocio que el comprador autorizó avisar de su encargo (V303). Nada sale hasta que el administrador lo envía. */
@Entity
@Table(name = "hot_click_encargo_foto_aviso_tb",
    uniqueConstraints = @UniqueConstraint(name = "uq_encargo_foto_aviso", columnNames = {"fk_id_solicitud", "fk_id_empresa"}))
public class EncargoFotoAviso {

    public static final String AUTORIZADO = "AUTORIZADO";
    public static final String ENVIADO = "ENVIADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_aviso")
    private Long id;

    @Column(name = "fk_id_solicitud", nullable = false)
    private Long solicitudId;

    @Column(name = "fk_id_empresa", nullable = false)
    private Long empresaId;

    @Column(name = "estado", nullable = false, length = 12)
    private String estado = AUTORIZADO;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now(Constants.ZONA_CR);

    @Column(name = "enviado_en")
    private LocalDateTime enviadoEn;

    protected EncargoFotoAviso() {}

    public EncargoFotoAviso(Long solicitudId, Long empresaId) {
        this.solicitudId = solicitudId;
        this.empresaId = empresaId;
    }

    /** Un aviso pendiente por cada negocio autorizado. */
    public static List<EncargoFotoAviso> para(Long solicitudId, List<Long> empresas) {
        return empresas.stream().map(empresaId -> new EncargoFotoAviso(solicitudId, empresaId)).toList();
    }

    public Long getId() { return id; }
    public Long getSolicitudId() { return solicitudId; }
    public Long getEmpresaId() { return empresaId; }
    public String getEstado() { return estado; }
    public LocalDateTime getEnviadoEn() { return enviadoEn; }
}
