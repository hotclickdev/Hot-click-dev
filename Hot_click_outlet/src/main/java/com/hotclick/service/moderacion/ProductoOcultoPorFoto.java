package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import com.hotclick.model.Producto;
import com.hotclick.repository.ImagenModeracionEventoRepository;
import com.hotclick.repository.ProductoImagenRepository;
import com.hotclick.repository.ProductoOcultoFotoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.producto.ProductoCacheEvictor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Decisión del dueño (4-dic-2026): si el filtro rechaza una foto de un producto YA publicado, el producto se
 * oculta solo y se avisa.
 *
 * <ul>
 *   <li>Modo {@code activo}: cada producto visible que usa la foto pasa a {@code visible_catalogo=false}. Se
 *       guarda el motivo en {@code ProductoOcultoFoto} (no se borra nada) y se avisa al vendedor y al admin,
 *       SIN la foto ni su URL. Nunca se envía la imagen a nadie.</li>
 *   <li>Modo {@code sombra}: no se oculta nada; solo se registra en la bitácora lo que habría pasado.</li>
 *   <li>El producto vuelve a mostrarse solo si este flujo lo ocultó (o sea, estaba visible) y: el admin aprueba la
 *       foto, o el vendedor la quita del producto. Mientras siga la foto rechazada no se puede volver a publicar.</li>
 * </ul>
 * Todo va por lote (consultas con IN) y en transacciones cortas; los avisos salen después de confirmar.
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
    static final String SUFIJO_SOMBRA = " (modo prueba: no se ocultó)";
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
    private final ImagenModeracionEventoRepository eventos;
    private final AvisosProductoOculto avisos;
    private final ProductoCacheEvictor cache;
    private final TransactionTemplate tx;

    public ProductoOcultoPorFoto(ProductoOcultoFotoRepository ocultos, ProductoRepository productos,
                                 ProductoImagenRepository galeria, ImagenModeracionEventoRepository eventos,
                                 AvisosProductoOculto avisos, ProductoCacheEvictor cache,
                                 PlatformTransactionManager txManager) {
        this.ocultos = ocultos;
        this.productos = productos;
        this.galeria = galeria;
        this.eventos = eventos;
        this.avisos = avisos;
        this.cache = cache;
        this.tx = new TransactionTemplate(txManager);
    }

    // ── Rechazo ────────────────────────────────────────────────────────────────

    /**
     * Una foto quedó RECHAZADA. En modo activo oculta los productos visibles que la usan; en sombra solo registra.
     * Nunca lanza: un fallo acá no puede romper la decisión del filtro ni la del admin.
     */
    public void alRechazar(ImagenModerada fila, boolean modoActivo) {
        if (fila == null || fila.getId() == null || !ImagenModerada.RECHAZADA.equals(fila.getEstado())) return;
        if (ImageModerationService.esPrivada(fila)) return;
        try {
            List<Long> ids = productosConFoto(fila);
            if (ids.isEmpty()) return;
            if (!modoActivo) {
                tx.executeWithoutResult(s -> eventos.registrarPorProducto(ids, fila.getId(), ACCION_HABRIA, SUFIJO_SOMBRA));
                log.info("[moderacion-imagen] modo prueba: {} producto(s) se habrían ocultado (imagen id={})",
                    ids.size(), fila.getId());
                return;
            }
            List<Producto> ocultados = tx.execute(s -> ocultarLote(ids, fila));
            if (ocultados == null || ocultados.isEmpty()) return; // ya estaban ocultos: no se toca
            cache.evictProductosPublicos();
            log.info("[moderacion-imagen] {} producto(s) oculto(s): su foto (imagen id={}) fue rechazada",
                ocultados.size(), fila.getId());
            avisos.avisarTodos(ocultados, fila.getId());
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudieron ocultar los productos de la imagen id={}: {}", fila.getId(),
                e.getClass().getSimpleName());
        }
    }

    /** Bloquea los que siguen visibles, los oculta y registra motivo y bitácora: consultas por lote. */
    private List<Producto> ocultarLote(List<Long> candidatos, ImagenModerada fila) {
        List<Long> ids = ocultos.bloquearVisibles(candidatos);
        if (ids.isEmpty()) return List.of();
        ocultos.ocultarTodos(ids);
        ocultos.registrarOcultos(ids, fila.getId(), fila.getMotivo());
        eventos.registrarPorProducto(ids, fila.getId(), ACCION_OCULTADO, "");
        return productos.findAllById(ids);
    }

    private List<Long> productosConFoto(ImagenModerada fila) {
        List<String> urls = new ArrayList<>();
        if (fila.getUrlPublica() != null && !fila.getUrlPublica().isBlank()) urls.add(fila.getUrlPublica());
        String ruta = FotosRechazadas.rutaRevision(fila);
        urls.add(ruta); // la lista no puede ir vacía en el IN
        return ocultos.productosVisiblesConFoto(urls, ruta);
    }

    // ── Aprobación del admin ──────────────────────────────────────────────────

    /** El admin aprobó la foto: vuelve a mostrar los productos que ocultó este flujo (si no queda otra foto rechazada). */
    public void alAprobar(ImagenModerada fila, Long adminId) {
        if (fila == null || fila.getId() == null) return;
        Integer mostrados = tx.execute(s -> restaurarTrasAprobar(fila.getId(), "admin:" + adminId));
        if (mostrados == null || mostrados == 0) return;
        cache.evictProductosPublicos();
        log.info("[moderacion-imagen] {} producto(s) visible(s) de nuevo: el admin aprobó la foto (imagen id={})",
            mostrados, fila.getId());
    }

    private int restaurarTrasAprobar(Long imagenId, String actor) {
        List<Long> ids = ocultos.productosOcultosPorFoto(imagenId);
        if (ids.isEmpty()) return 0;
        ocultos.cerrarPorFoto(imagenId, actor, LocalDateTime.now());
        List<Long> siguenOcultos = ocultos.conOcultamientoVigente(ids);
        List<Long> aMostrar = ids.stream().filter(id -> !siguenOcultos.contains(id)).toList();
        return aMostrar.isEmpty() ? 0 : ocultos.mostrarTodos(aMostrar);
    }

    // ── Cambios de foto del vendedor ──────────────────────────────────────────

    /** ¿Las fotos actuales del producto todavía incluyen alguna foto que lo dejó oculto? No escribe nada. */
    public Estado evaluar(Long productoId, Collection<String> urlsActuales) {
        if (productoId == null) return Estado.SIN_OCULTAMIENTO;
        return evaluar(ocultos.fotosQueLoOcultan(productoId), urlsActuales);
    }

    private static Estado evaluar(List<ImagenModerada> fotos, Collection<String> urlsActuales) {
        if (fotos.isEmpty()) return Estado.SIN_OCULTAMIENTO;
        return FotosRechazadas.alguna(fotos, urlsActuales) ? Estado.SIGUE_OCULTO : Estado.PUEDE_MOSTRARSE;
    }

    /** URLs de fotos que tiene hoy el producto (principal + galería). */
    public Set<String> urlsActuales(Long productoId, String principal) {
        Set<String> urls = new LinkedHashSet<>();
        if (principal != null) urls.add(principal);
        urls.addAll(galeria.urlsDeProducto(productoId));
        return urls;
    }

    /** Cierra los ocultamientos cuya foto ya no está en el producto (después de guardar el cambio). */
    public void cerrarResueltos(Long productoId, Collection<String> urlsActuales) {
        if (productoId == null) return;
        tx.executeWithoutResult(s -> cerrarSinUso(productoId, ocultos.fotosQueLoOcultan(productoId), urlsActuales));
    }

    private void cerrarSinUso(Long productoId, List<ImagenModerada> fotos, Collection<String> urlsActuales) {
        List<Long> resueltas = FotosRechazadas.sinUsar(fotos, urlsActuales);
        if (!resueltas.isEmpty()) {
            ocultos.cerrarDeProducto(productoId, resueltas, ACTOR_VENDEDOR, LocalDateTime.now());
        }
    }

    /**
     * Tras cambiar la galería: si el producto ya no usa ninguna foto rechazada vuelve a mostrarse (este flujo lo
     * había ocultado estando visible). Usa la entidad gestionada para no pisar el optimistic lock.
     */
    public void revisarTrasCambioDeFotos(Long productoId) {
        if (productoId == null) return;
        Boolean mostrado = tx.execute(s -> mostrarSiYaNoUsaFotoRechazada(productoId));
        if (!Boolean.TRUE.equals(mostrado)) return;
        cache.evictProductosPublicos();
        log.info("[moderacion-imagen] producto {} visible de nuevo: el vendedor cambió la foto rechazada", productoId);
    }

    private boolean mostrarSiYaNoUsaFotoRechazada(Long productoId) {
        Producto p = productos.findById(productoId).orElse(null);
        if (p == null) return false;
        List<ImagenModerada> fotos = ocultos.fotosQueLoOcultan(productoId);
        Set<String> urls = urlsActuales(productoId, p.getImagenPrincipalUrl());
        if (evaluar(fotos, urls) != Estado.PUEDE_MOSTRARSE) return false;
        cerrarSinUso(productoId, fotos, urls);
        p.setVisibleCatalogo(true);
        productos.save(p);
        return true;
    }

    /** Si el vendedor intenta publicar con la foto rechazada todavía puesta, se frena con un mensaje claro. */
    public void exigirPuedePublicar(Long productoId, String principal) {
        if (productoId == null) return;
        List<ImagenModerada> fotos = ocultos.fotosQueLoOcultan(productoId);
        Set<String> urls = urlsActuales(productoId, principal);
        Estado e = evaluar(fotos, urls);
        if (e == Estado.SIGUE_OCULTO) throw new IllegalStateException(TEXTO_BLOQUEO);
        if (e == Estado.PUEDE_MOSTRARSE) tx.executeWithoutResult(s -> cerrarSinUso(productoId, fotos, urls));
    }
}
