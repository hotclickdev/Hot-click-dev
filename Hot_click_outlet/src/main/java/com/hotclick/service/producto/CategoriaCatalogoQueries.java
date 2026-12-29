package com.hotclick.service.producto;

import com.hotclick.dto.CategoriaConProductosDTO;
import com.hotclick.dto.NegocioCategoriaDTO;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class CategoriaCatalogoQueries {

    /** Tope de la fila «Negocios de esta categoría»: el total va aparte en la cabecera. */
    static final int MAX_NEGOCIOS_CATEGORIA = 24;

    private final ProductoRepository productoRepository;
    private final EmpresaRepository empresaRepository;

    public CategoriaCatalogoQueries(ProductoRepository productoRepository, EmpresaRepository empresaRepository) {
        this.productoRepository = productoRepository;
        this.empresaRepository = empresaRepository;
    }

    @Cacheable(value = "productos-publicos", key = "'categorias-con-productos'", sync = true)
    @Transactional(readOnly = true)
    public List<CategoriaConProductosDTO> categoriasConProductos() {
        return productoRepository.contarCatalogoPublicoPorCategoria().stream()
            .map(CategoriaConProductosDTO::desdeFila)
            .toList();
    }

    @Cacheable(value = "productos-publicos", key = "'categoria-negocios-' + #categoriaId", sync = true)
    @Transactional(readOnly = true)
    public List<NegocioCategoriaDTO> negociosDeCategoria(Long categoriaId) {
        return empresaRepository.findNegociosDeCategoria(categoriaId, PageRequest.of(0, MAX_NEGOCIOS_CATEGORIA)).stream()
            .map(NegocioCategoriaDTO::desdeFila)
            .toList();
    }
}
