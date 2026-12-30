package com.hotclick.model;

import com.hotclick.utils.Constants;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Una foto o un video que un negocio subió al espacio de contenido. El estado ({@link #veredicto}) se lee de acá y
 * nunca se deduce del bucket donde está el archivo.
 */
@Entity
@Table(name = "hot_click_contenido_subida_tb")
public class ContenidoSubida {

    public static final String IMAGEN = "IMAGEN";
    public static final String VIDEO = "VIDEO";

    public static final String APROBADA = "APROBADA";
    public static final String EN_REVISION = "EN_REVISION";
    public static final String RECHAZADA = "RECHAZADA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "clave", nullable = false, length = 500, unique = true)
    private String clave;

    @Column(name = "tipo", nullable = false, length = 10)
    private String tipo;

    @Column(name = "veredicto", nullable = false, length = 20)
    private String veredicto;

    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "creado_en", nullable = false)
    private LocalDateTime creadoEn = LocalDateTime.now(Constants.ZONA_CR);

    public ContenidoSubida() {}

    public ContenidoSubida(Long empresaId, String clave, String tipo, String veredicto, String sha256) {
        this.empresaId = empresaId;
        this.clave = clave;
        this.tipo = tipo;
        this.veredicto = veredicto;
        this.sha256 = sha256;
    }

    public Long getId() { return id; }
    public Long getEmpresaId() { return empresaId; }
    public String getClave() { return clave; }
    public String getTipo() { return tipo; }
    public String getVeredicto() { return veredicto; }
    public void setVeredicto(String veredicto) { this.veredicto = veredicto; }
    public String getSha256() { return sha256; }
    public LocalDateTime getCreadoEn() { return creadoEn; }
}
