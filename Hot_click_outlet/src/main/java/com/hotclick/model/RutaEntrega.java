package com.hotclick.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Ruta de reparto (V276): el admin de plataforma le manda al repartidor un enlace con un token aleatorio.
 * En la base solo se guarda el SHA-256 del token; el token en claro se devuelve una sola vez al crear.
 */
@Entity
@Table(name = "hot_click_ruta_entrega")
public class RutaEntrega {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "nombre_repartidor", nullable = false, length = 100)
    private String nombreRepartidor;

    @Column(name = "telefono_whatsapp", nullable = false, length = 20)
    private String telefonoWhatsapp;

    @Column(name = "creada_por_usuario_id")
    private Long creadaPorUsuarioId;

    @Column(name = "creada_en", nullable = false)
    private LocalDateTime creadaEn;

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "revocada", nullable = false)
    private boolean revocada = false;

    @OneToMany(mappedBy = "ruta", cascade = CascadeType.ALL)
    @OrderBy("orden ASC")
    private List<RutaEntregaPedido> paradas = new ArrayList<>();

    /** Vigente: no revocada y sin vencer a la hora dada. */
    public boolean activaEn(LocalDateTime ahora) {
        return !revocada && expiraEn != null && ahora.isBefore(expiraEn);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }

    public String getNombreRepartidor() { return nombreRepartidor; }
    public void setNombreRepartidor(String nombreRepartidor) { this.nombreRepartidor = nombreRepartidor; }

    public String getTelefonoWhatsapp() { return telefonoWhatsapp; }
    public void setTelefonoWhatsapp(String telefonoWhatsapp) { this.telefonoWhatsapp = telefonoWhatsapp; }

    public Long getCreadaPorUsuarioId() { return creadaPorUsuarioId; }
    public void setCreadaPorUsuarioId(Long creadaPorUsuarioId) { this.creadaPorUsuarioId = creadaPorUsuarioId; }

    public LocalDateTime getCreadaEn() { return creadaEn; }
    public void setCreadaEn(LocalDateTime creadaEn) { this.creadaEn = creadaEn; }

    public LocalDateTime getExpiraEn() { return expiraEn; }
    public void setExpiraEn(LocalDateTime expiraEn) { this.expiraEn = expiraEn; }

    public boolean isRevocada() { return revocada; }
    public void setRevocada(boolean revocada) { this.revocada = revocada; }

    public List<RutaEntregaPedido> getParadas() { return paradas; }
    public void setParadas(List<RutaEntregaPedido> paradas) { this.paradas = paradas; }
}
