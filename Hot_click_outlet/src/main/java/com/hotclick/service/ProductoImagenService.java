package com.hotclick.service;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Producto;
import com.hotclick.model.ProductoImagen;
import com.hotclick.repository.ProductoImagenRepository;
import com.hotclick.repository.ProductoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductoImagenService {

    @Autowired private ProductoImagenRepository imagenRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired(required = false) private com.hotclick.service.moderacion.ImagenUrlPermitida urlPermitida;
    @Autowired(required = false) private com.hotclick.service.moderacion.ProductoOcultoPorFoto ocultoPorFoto;

    /** Si el producto estaba oculto por una foto rechazada y ya no la tiene, vuelve a mostrarse. */
    private void revisarOcultoPorFoto(Long productoId) {
        if (ocultoPorFoto != null) ocultoPorFoto.revisarTrasCambioDeFotos(productoId);
    }

    /** URLs que el producto ya tiene (se aceptan tal cual al validar). Una sola consulta. */
    private java.util.Set<String> urlsGuardadas(Long productoId, Producto producto) {
        java.util.Set<String> guardadas = new java.util.HashSet<>();
        if (producto.getImagenPrincipalUrl() != null) guardadas.add(producto.getImagenPrincipalUrl());
        guardadas.addAll(imagenRepository.urlsDeProducto(productoId));
        return guardadas;
    }

    /** Solo fotos subidas a HotClick; las que ya tenía el producto se aceptan tal cual. */
    private String validarUrl(String url, java.util.Set<String> guardadas) {
        return urlPermitida == null ? url : urlPermitida.validar(url, guardadas);
    }

    public List<ProductoImagen> listarPorProducto(Long productoId) {
        return imagenRepository.findByProductoIdOrderByPosicionAsc(productoId);
    }

    @Transactional
    public ProductoImagen agregar(Long productoId, String urlImagen, int posicion, boolean esPrincipal) {
        Producto producto = productoRepository.findById(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", productoId));
        urlImagen = validarUrl(urlImagen, urlsGuardadas(productoId, producto));

        ProductoImagen img = new ProductoImagen();
        img.setProducto(producto);
        img.setUrlImagen(urlImagen);
        img.setPosicion(posicion);
        img.setEsPrincipal(esPrincipal);

        if (esPrincipal) {
            producto.setImagenPrincipalUrl(urlImagen);
            productoRepository.save(producto);
            // Solo cambiar la principal puede quitar una foto rechazada; agregar a la galería nunca la quita.
            revisarOcultoPorFoto(productoId);
        }

        return imagenRepository.save(img);
    }

    @Transactional
    public void eliminar(Long imagenId, Long productoId) {
        ProductoImagen img = imagenRepository.findById(imagenId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Imagen", imagenId));
        if (!img.getProducto().getId().equals(productoId)) {
            throw new IllegalArgumentException("La imagen no pertenece a este producto");
        }
        imagenRepository.delete(img);
        imagenRepository.flush();
        revisarOcultoPorFoto(productoId);
    }

    /**
     * Reemplaza todas las imágenes de un producto con la lista recibida.
     * La primera imagen de la lista se marca como principal y sincroniza imagenPrincipalUrl.
     */
    @Transactional
    public List<ProductoImagen> sincronizar(Long productoId, List<String> urls) {
        Producto producto = productoRepository.findById(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto", productoId));
        java.util.Set<String> guardadas = urlsGuardadas(productoId, producto);
        urls = urls.stream().map(u -> validarUrl(u, guardadas)).toList();

        imagenRepository.deleteAll(imagenRepository.findByProductoIdOrderByPosicionAsc(productoId));

        for (int i = 0; i < Math.min(urls.size(), 10); i++) {
            ProductoImagen img = new ProductoImagen();
            img.setProducto(producto);
            img.setUrlImagen(urls.get(i));
            img.setPosicion(i);
            img.setEsPrincipal(i == 0);
            imagenRepository.save(img);
        }

        if (!urls.isEmpty()) {
            producto.setImagenPrincipalUrl(urls.get(0));
            productoRepository.save(producto);
        }

        imagenRepository.flush();
        revisarOcultoPorFoto(productoId);
        return imagenRepository.findByProductoIdOrderByPosicionAsc(productoId);
    }
}
