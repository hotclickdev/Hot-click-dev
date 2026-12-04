package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModeracionEvento;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.Producto;
import com.hotclick.model.ProductoOcultoFoto;
import com.hotclick.repository.ImagenModeracionEventoRepository;
import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.repository.ProductoImagenRepository;
import com.hotclick.repository.ProductoOcultoFotoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.ModeracionAdminAvisoService;
import com.hotclick.service.ModeracionAvisoService;
import com.hotclick.service.producto.ProductoCacheEvictor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Decisión del dueño (4-dic-2026): si el filtro rechaza una foto de un producto YA publicado, el producto se
 * oculta solo y se avisa.
 *
 * <ul>
 *   <li>Modo {@code activo}: cada producto visible que usa la foto pasa a {@code visible_catalogo=false}. Se
 *       guarda el motivo en {@link ProductoOcultoFoto} (no se borra nada) y se avisa al vendedor y al admin,
 *       SIN la foto ni su URL. Nunca se envía la imagen a nadie.</li>
 *   <li>Modo {@code sombra}: no se oculta nada; solo se registra en la bitácora lo que habría pasado.</li>
 *   <li>El producto vuelve a mostrarse solo si este flujo lo ocultó (o sea, estaba visible) y: el admin aprueba la
 *       foto, o el vendedor la quita del producto. Mientras siga la foto rechazada no se puede volver a publicar.</li>
 * </ul>
 * No hay flujo propio de "Pedir revisión" para fotos: el vendedor escribe a soporte y el admin aprueba la foto en
 * la pestaña Imágenes.
 */
@Service
public class ProductoOcultoPorFoto {

    private static final Logger log = LoggerFactory.getLogger(ProductoOcultoPorFoto.class);

    public static final String TEXTO_VENDEDOR =
        "Ocultamos tu producto porque una foto no pasó la revisión. Cambiá la foto o pedí revisión.";
    public static final String TEXTO_BLOQUEO =
        "Este producto está oculto porque una foto no pasó la revisión. Cambiá la foto o pedí revisión.";
    static final String ACCION_OCULTADO = "PRODUCTO_OCULTADO";
    static final String ACCION_HABRIA = "HABRIA_OCULTADO";
    static final String ACTOR_VENDEDOR = "vendedor:foto-cambiada";

    /** Resultado de revisar las fotos actuales de un producto contra sus ocultamientos vigentes. */
    public enum Estado {
        /** No hay ocultamiento vigente: nada que hacer. */
        SIN_OCULTAMIENTO,
        /** Todavía usa una foto rechazada: tiene que seguir oculto. */
        SIGUE_OCULTO,
        /** Ya no usa ninguna foto rechazada: puede volver a mostrarse. */
        PUEDE_MOSTRARSE
    }

    private final ProductoOcultoFotoRepository ocultos;
    private final ProductoRepository productos;
    private final ProductoImagenRepository galeria;
    private final ImagenModeradaRepository imagenes;
    private final ImagenModeracionEventoRepository eventos;
    private final AvisosProductoOculto avisos;
    private final ProductoCacheEvictor cache;

    public ProductoOcultoPorFoto(ProductoOcultoFotoRepository ocultos, ProductoRepository productos,
                                 ProductoImagenRepository galeria, ImagenModeradaRepository imagenes,
                                 ImagenModeracionEventoRepository eventos, AvisosProductoOculto avisos,
                                 ProductoCacheEvictor cache) {
        this.ocultos = ocultos;
        this.productos = productos;
        this.galeria = galeria;
        this.imagenes = imagenes;
        this.eventos = eventos;
        this.avisos = avisos;
        this.cache = cache;
    }

    /** Avisos al vendedor y al admin: agrupados para no pasar de 7 dependencias. */
    @org.springframework.stereotype.Component
    public static class AvisosProductoOculto {
        private final ModeracionAvisoService vendedor;
        private final ModeracionAdminAvisoService admin;

        public AvisosProductoOculto(ModeracionAvisoService vendedor, ModeracionAdminAvisoService admin) {
            this.vendedor = vendedor;
            this.admin = admin;
        }

        void avisar(Producto p, Long imagenId) {
            try {
                vendedor.avisarProductoModerado(p.getEmpresaId(), p.getNombreProducto(), true, TEXTO_VENDEDOR);
            } catch (Exception e) {
                log.warn("[moderacion-imagen] no se pudo avisar al vendedor (producto={}): {}", p.getId(),
                    e.getClass().getSimpleName());
            }
            admin.avisarProductoOcultoPorFoto(p.getId(), p.getNombreProducto(), p.getEmpresaId(), imagenId);
        }
    }

    // ── Rechazo ────────────────────────────────────────────────────────────────

    /**
     * Una foto quedó RECHAZADA. En modo activo oculta los productos visibles que la usan; en sombra solo registra.
     * Nunca lanza: un fallo acá no puede romper la decisión del filtro ni la del admin.
     */
    @Transactional
    public void alRechazar(ImagenModerada fila, boolean modoActivo) {
        if (fila == null || fila.getId() == null || !ImagenModerada.RECHAZADA.equals(fila.getEstado())) return;
        if (ImageModerationService.esPrivada(fila)) return;
        try {
            List<Long> ids = productos(fila);
            for (Long id : ids) {
                if (modoActivo) ocultar(id, fila);
                else registrarSombra(id, fila);
            }
            if (modoActivo && !ids.isEmpty()) cache.evictProductosPublicos();
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudieron ocultar los productos de la imagen id={}: {}", fila.getId(),
                e.getClass().getSimpleName());
        }
    }

    private void ocultar(Long productoId, ImagenModerada fila) {
        if (ocultos.ocultarSiVisible(productoId) != 1) return; // ya estaba oculto: no se toca
        ocultos.save(new ProductoOcultoFoto(productoId, fila.getId(), fila.getMotivo()));
        eventos.save(new ImagenModeracionEvento(fila.getId(), "sistema", ACCION_OCULTADO, "producto #" + productoId,
            null, null));
        log.info("[moderacion-imagen] producto {} oculto: su foto (imagen id={}) fue rechazada", productoId, fila.getId());
        productos.findById(productoId).ifPresent(p -> avisos.avisar(p, fila.getId()));
    }

    private void registrarSombra(Long productoId, ImagenModerada fila) {
        eventos.save(new ImagenModeracionEvento(fila.getId(), "sistema", ACCION_HABRIA,
            "producto #" + productoId + " (modo prueba: no se ocultó)", null, null));
        log.info("[moderacion-imagen] modo prueba: el producto {} se habría ocultado (imagen id={})", productoId, fila.getId());
    }

    private List<Long> productos(ImagenModerada fila) {
        List<String> urls = new ArrayList<>();
        if (fila.getUrlPublica() != null && !fila.getUrlPublica().isBlank()) urls.add(fila.getUrlPublica());
        String ruta = rutaRevision(fila);
        urls.add(ruta); // la lista no puede ir vacía en el IN
        return ocultos.productosVisiblesConFoto(urls, ruta);
    }

    // ── Aprobación del admin ──────────────────────────────────────────────────

    /** El admin aprobó la foto: vuelve a mostrar los productos que ocultó este flujo (si no queda otra foto rechazada). */
    @Transactional
    public void alAprobar(ImagenModerada fila, Long adminId) {
        if (fila == null || fila.getId() == null) return;
        List<ProductoOcultoFoto> vigentes = ocultos.findByImagenIdAndRestauradoEnIsNull(fila.getId());
        if (vigentes.isEmpty()) return;
        String actor = "admin:" + adminId;
        boolean alguno = false;
        for (ProductoOcultoFoto o : vigentes) {
            o.cerrar(actor);
            ocultos.save(o);
            if (!ocultos.existsByProductoIdAndRestauradoEnIsNull(o.getProductoId())
                    && ocultos.mostrar(o.getProductoId()) == 1) {
                alguno = true;
                log.info("[moderacion-imagen] producto {} visible de nuevo: el admin aprobó la foto", o.getProductoId());
            }
        }
        if (alguno) cache.evictProductosPublicos();
    }

    // ── Cambios de foto del vendedor ──────────────────────────────────────────

    /** ¿Las fotos actuales del producto todavía incluyen alguna foto que lo dejó oculto? No escribe nada. */
    @Transactional(readOnly = true)
    public Estado evaluar(Long productoId, Collection<String> urlsActuales) {
        if (productoId == null) return Estado.SIN_OCULTAMIENTO;
        List<ProductoOcultoFoto> vigentes = ocultos.findByProductoIdAndRestauradoEnIsNull(productoId);
        if (vigentes.isEmpty()) return Estado.SIN_OCULTAMIENTO;
        for (ProductoOcultoFoto o : vigentes) {
            if (sigueUsando(o, urlsActuales)) return Estado.SIGUE_OCULTO;
        }
        return Estado.PUEDE_MOSTRARSE;
    }

    /** URLs de fotos que tiene hoy el producto (principal + galería). */
    public Set<String> urlsActuales(Long productoId, String principal) {
        Set<String> urls = new LinkedHashSet<>();
        if (principal != null) urls.add(principal);
        urls.addAll(galeria.urlsDeProducto(productoId));
        return urls;
    }

    /** Cierra los ocultamientos cuya foto ya no está en el producto (después de guardar el cambio). */
    @Transactional
    public void cerrarResueltos(Long productoId, Collection<String> urlsActuales) {
        if (productoId == null) return;
        for (ProductoOcultoFoto o : ocultos.findByProductoIdAndRestauradoEnIsNull(productoId)) {
            if (!sigueUsando(o, urlsActuales)) {
                o.cerrar(ACTOR_VENDEDOR);
                ocultos.save(o);
            }
        }
    }

    /**
     * Tras cambiar la galería: si el producto ya no usa ninguna foto rechazada vuelve a mostrarse (este flujo lo
     * había ocultado estando visible). Usa la entidad gestionada para no pisar el optimistic lock.
     */
    @Transactional
    public void revisarTrasCambioDeFotos(Long productoId) {
        Producto p = productoId == null ? null : productos.findById(productoId).orElse(null);
        if (p == null) return;
        Set<String> urls = urlsActuales(productoId, p.getImagenPrincipalUrl());
        if (evaluar(productoId, urls) != Estado.PUEDE_MOSTRARSE) return;
        cerrarResueltos(productoId, urls);
        p.setVisibleCatalogo(true);
        productos.save(p);
        cache.evictProductosPublicos();
        log.info("[moderacion-imagen] producto {} visible de nuevo: el vendedor cambió la foto rechazada", productoId);
    }

    /** Si el vendedor intenta publicar con la foto rechazada todavía puesta, se frena con un mensaje claro. */
    public void exigirPuedePublicar(Long productoId, String principal) {
        Set<String> urls = urlsActuales(productoId, principal);
        Estado e = evaluar(productoId, urls);
        if (e == Estado.SIGUE_OCULTO) throw new IllegalStateException(TEXTO_BLOQUEO);
        if (e == Estado.PUEDE_MOSTRARSE) cerrarResueltos(productoId, urls);
    }

    private boolean sigueUsando(ProductoOcultoFoto o, Collection<String> urlsActuales) {
        if (urlsActuales == null || urlsActuales.isEmpty()) return false;
        ImagenModerada fila = imagenes.findById(o.getImagenId()).orElse(null);
        if (fila == null) return false;
        String ruta = rutaRevision(fila);
        for (String u : urlsActuales) {
            if (u == null) continue;
            if (Objects.equals(u, fila.getUrlPublica()) || u.endsWith(ruta)) return true;
        }
        return false;
    }

    private static String rutaRevision(ImagenModerada fila) {
        return ImageModerationService.RUTA_PUBLICA + fila.getUuid();
    }
}
