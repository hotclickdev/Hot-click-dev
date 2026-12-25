package com.hotclick.service.producto;

import com.hotclick.dto.CategoriaConProductosDTO;
import com.hotclick.dto.CategoriaPublicaDTO;
import com.hotclick.dto.NegocioCategoriaDTO;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.seo.SeoSlugs;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Página pública de una categoría. Una categoría existe para el visitante si tiene productos en el catálogo público
 * o si es global y está activa (vacía). Las de un negocio sin productos públicos no se revelan: responden 404.
 */
@Service
public class CategoriaPublicaService {

    private final CategoriaCatalogoQueries catalogoQueries;
    private final CategoriaRepository categoriaRepository;

    public CategoriaPublicaService(CategoriaCatalogoQueries catalogoQueries, CategoriaRepository categoriaRepository) {
        this.catalogoQueries = catalogoQueries;
        this.categoriaRepository = categoriaRepository;
    }

    @Transactional(readOnly = true)
    public Optional<CategoriaPublicaDTO> porSlug(String slug) {
        return resumen(slug).map(c -> {
            List<NegocioCategoriaDTO> negocios = c.cantidad() == 0
                ? List.of()
                : catalogoQueries.negociosDeCategoria(c.id());
            return new CategoriaPublicaDTO(c.id(), c.slug(), c.nombre(), c.fotoUrl(), c.cantidad(), c.negocios(), negocios);
        });
    }

    /** Solo los datos de la categoría, sin consultar sus negocios. */
    @Transactional(readOnly = true)
    public Optional<CategoriaConProductosDTO> resumen(String slug) {
        if (!SeoSlugs.esSeguro(slug)) return Optional.empty();
        return catalogoQueries.categoriasConProductos().stream()
            .filter(c -> slug.equals(c.slug()))
            .findFirst()
            .or(() -> categoriaRepository.findBySlug(slug)
                .filter(c -> c.getEmpresa() == null && Integer.valueOf(Constants.ESTADO_ACTIVO).equals(c.getEstado()))
                .map(c -> new CategoriaConProductosDTO(c.getId(), c.getNombreCategoria(), 0, c.getImagenUrl(), slug, 0)));
    }

    /**
     * Slug de la categoría de un enlace viejo ({@code ?cat=7}, {@code ?categoria=7} o {@code ?categoria=Ropa}):
     * por id, slug o nombre sin tildes, entre las que tienen productos.
     */
    @Transactional(readOnly = true)
    public Optional<String> slugDeEnlaceViejo(String valor) {
        if (valor == null || valor.isBlank()) return Optional.empty();
        String limpio = valor.trim();
        String comoSlug = SeoSlugs.desde(limpio);
        return catalogoQueries.categoriasConProductos().stream()
            .filter(c -> limpio.equals(String.valueOf(c.id())) || comoSlug.equals(c.slug())
                || comoSlug.equals(SeoSlugs.desde(c.nombre())))
            .map(CategoriaConProductosDTO::slug)
            .filter(SeoSlugs::esSeguro)
            .findFirst();
    }
}
