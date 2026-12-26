package com.hotclick.service.producto;

import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Producto;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.utils.BarcodeNormalizer;
import com.hotclick.utils.InputSanitizer;
import com.hotclick.utils.LimitesProducto;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

@Component
public class ProductoDtoMapper {

    private static final Set<String> MODOS_PERSONALIZADO = Set.of("FIJO", "RANGO", "COTIZACION");

    private final InputSanitizer sanitizer;
    private final MarcaRepository marcaRepository;

    /** Hueco de URLs externas: solo fotos subidas a HotClick. Null en tests unitarios viejos (sin validar). */
    private com.hotclick.service.moderacion.ImagenUrlPermitida urlPermitida;

    public ProductoDtoMapper(InputSanitizer sanitizer, MarcaRepository marcaRepository) {
        this.sanitizer = sanitizer;
        this.marcaRepository = marcaRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProductoDtoMapper(InputSanitizer sanitizer, MarcaRepository marcaRepository,
                             com.hotclick.service.moderacion.ImagenUrlPermitida urlPermitida) {
        this(sanitizer, marcaRepository);
        this.urlPermitida = urlPermitida;
    }

    public void mapDtoToProducto(ProductoRequestDTO dto, Producto p) {
        validarTopes(dto, p);
        if (Boolean.TRUE.equals(dto.getEsPersonalizado())) {
            validarModoPersonalizado(dto, p);
        }
        if (dto.getNombreProducto()     != null) p.setNombreProducto(sanitizer.cleanWithLimit(dto.getNombreProducto(), 200));
        if (dto.getDescripcionCorta()   != null) p.setDescripcionCorta(sanitizer.cleanWithLimit(dto.getDescripcionCorta(), 255));
        if (dto.getTituloProducto()     != null) p.setTituloProducto(sanitizer.cleanWithLimit(dto.getTituloProducto(), 255));
        if (dto.getMarcaTexto()         != null) p.setMarcaTexto(sanitizer.cleanWithLimit(dto.getMarcaTexto(), 100));
        if (dto.getLinkAmazon()         != null) p.setLinkAmazon(sanitizer.cleanWithLimit(dto.getLinkAmazon(), 500));
        if (dto.getImagenPrincipalUrl() != null) {
            String img = urlPermitida == null ? dto.getImagenPrincipalUrl()
                : urlPermitida.validar(dto.getImagenPrincipalUrl(), p.getImagenPrincipalUrl());
            p.setImagenPrincipalUrl(sanitizer.cleanWithLimit(img, 500));
        }
        if (dto.getCondicion()          != null) p.setCondicion(dto.getCondicion());
        if (dto.getPrecioCompra()       != null) p.setPrecioCompra(dto.getPrecioCompra());
        if (dto.getPrecioVenta()        != null) p.setPrecioVenta(dto.getPrecioVenta());
        // A3: el stock de un producto YA existente solo cambia por kardex (venta, entrada, ajuste a conteo).
        // El formulario de edicion trae el stock con el que se abrio y pisaria ventas confirmadas despues.
        // Solo el alta (producto nuevo, sin id) toma el stock inicial del DTO; lleva movimiento de apertura.
        if (dto.getStockActual()        != null && p.getId() == null) p.setStockActual(dto.getStockActual());
        if (dto.getStockMinimo()        != null) p.setStockMinimo(dto.getStockMinimo());
        if (dto.getVisibleCatalogo()    != null) p.setVisibleCatalogo(dto.getVisibleCatalogo());
        if (dto.getDestacado()          != null) p.setDestacado(dto.getDestacado());
        // Rich text: permite negrita/lista pero bloquea scripts
        if (dto.getEspecificaciones()   != null) p.setEspecificaciones(sanitizer.cleanRichText(dto.getEspecificaciones()));
        if (dto.getComoUsar()           != null) p.setComoUsar(sanitizer.cleanRichText(dto.getComoUsar()));
        if (dto.getDescripcionLarga()   != null) p.setDescripcionLarga(sanitizer.cleanRichText(dto.getDescripcionLarga()));
        if (dto.getMetaTitle()          != null) p.setMetaTitle(sanitizer.cleanWithLimit(dto.getMetaTitle(), 70));
        if (dto.getMetaDescription()    != null) p.setMetaDescription(sanitizer.cleanWithLimit(dto.getMetaDescription(), 160));
        if (dto.getMetaKeywords()       != null) p.setMetaKeywords(sanitizer.cleanWithLimit(dto.getMetaKeywords(), 255));
        if (dto.getMetaTitleEn()        != null) p.setMetaTitleEn(sanitizer.cleanWithLimit(dto.getMetaTitleEn(), 70));
        if (dto.getMetaTitlePt()        != null) p.setMetaTitlePt(sanitizer.cleanWithLimit(dto.getMetaTitlePt(), 70));
        if (dto.getMetaTitleFr()        != null) p.setMetaTitleFr(sanitizer.cleanWithLimit(dto.getMetaTitleFr(), 70));
        if (dto.getMetaDescriptionEn()  != null) p.setMetaDescriptionEn(sanitizer.cleanWithLimit(dto.getMetaDescriptionEn(), 160));
        if (dto.getMetaDescriptionPt()  != null) p.setMetaDescriptionPt(sanitizer.cleanWithLimit(dto.getMetaDescriptionPt(), 160));
        if (dto.getMetaDescriptionFr()  != null) p.setMetaDescriptionFr(sanitizer.cleanWithLimit(dto.getMetaDescriptionFr(), 160));
        if (dto.getVideoUrl()           != null) com.hotclick.utils.VideoUrlPermitida.exigir(dto.getVideoUrl());
        if (dto.getVideoUrl()           != null) p.setVideoUrl(sanitizer.cleanWithLimit(dto.getVideoUrl(), 500));
        if (dto.getTalla()              != null) p.setTalla(sanitizer.cleanWithLimit(dto.getTalla(), 20));
        if (dto.getGrupoVarianteId()    != null) p.setGrupoVarianteId(sanitizer.cleanWithLimit(dto.getGrupoVarianteId(), 64));
        if (dto.getColorVariante()      != null) p.setColorVariante(sanitizer.cleanWithLimit(dto.getColorVariante(), 50));
        if (dto.getTags()               != null) p.setTags(sanitizer.cleanWithLimit(dto.getTags().toLowerCase(Locale.ROOT), 500));
        if (dto.getSku()                != null) p.setSku(sanitizer.cleanWithLimit(dto.getSku(), 50));
        aplicarBarcode(dto, p);
        aplicarCabys(dto, p);
        if (dto.getGarantiaDias()       != null) p.setGarantiaDias(dto.getGarantiaDias());
        // LOW #456: un personalizado no usa reservas; al pasar a personalizado se limpian las que quedaron.
        if (Boolean.TRUE.equals(dto.getEsPersonalizado()) && !Boolean.TRUE.equals(p.getEsPersonalizado())) {
            p.setStockReservado(0);
        }
        if (dto.getEsPersonalizado()    != null) p.setEsPersonalizado(dto.getEsPersonalizado());
        if (Boolean.TRUE.equals(dto.getEsPersonalizado())) {
            if (dto.getModoPrecioPersonalizado() != null) {
                p.setModoPrecioPersonalizado(dto.getModoPrecioPersonalizado());
            }
            p.setPrecioPersonalizadoMin(dto.getPrecioPersonalizadoMin());
            p.setPrecioPersonalizadoMax(dto.getPrecioPersonalizadoMax());
            if (dto.getInstruccionesPersonalizacion() != null) {
                p.setInstruccionesPersonalizacion(
                    sanitizer.cleanWithLimit(dto.getInstruccionesPersonalizacion(), 3000));
            }
        } else if (Boolean.FALSE.equals(dto.getEsPersonalizado())) {
            p.setModoPrecioPersonalizado(null);
            p.setPrecioPersonalizadoMin(null);
            p.setPrecioPersonalizadoMax(null);
            p.setInstruccionesPersonalizacion(null);
        }
        Long mid = dto.getMarcaId();
        if (mid != null) {
            p.setMarca(marcaRepository.findById(mid)
                .orElseThrow(() -> new RecursoNoEncontradoException("Marca", mid)));
        }
    }

    /**
     * N-031: aquí y no solo en el DTO porque Telegram, el import y los paquetes crean sin pasar por {@code @Valid}.
     * El stock de una edición es un ajuste relativo y lo acota {@code StockAjusteOperations.ajustarPorDelta}.
     */
    private static void validarTopes(ProductoRequestDTO dto, Producto p) {
        if (dto.tieneValorConDecimales()) {
            throw new IllegalArgumentException(LimitesProducto.MSG_SIN_DECIMALES);
        }
        LimitesProducto.exigirPrecio("precio de compra", dto.getPrecioCompra(), p.getPrecioCompra());
        LimitesProducto.exigirPrecio("precio de venta", dto.getPrecioVenta(), p.getPrecioVenta());
        LimitesProducto.exigirPrecio("precio mínimo", dto.getPrecioPersonalizadoMin(), p.getPrecioPersonalizadoMin());
        LimitesProducto.exigirPrecio("precio máximo", dto.getPrecioPersonalizadoMax(), p.getPrecioPersonalizadoMax());
        if (p.getId() == null && dto.getStockActual() != null) {
            LimitesProducto.exigirStock(dto.getStockActual());
        }
    }

    /** Vacío borra el CAByS; omitido (null) no cambia el valor guardado. */
    private void aplicarCabys(ProductoRequestDTO dto, Producto p) {
        if (dto.getCodigoCabys() == null) return;
        String cabys = dto.getCodigoCabys().trim();
        if (cabys.isEmpty()) {
            p.setCodigoCabys(null);
            return;
        }
        if (!cabys.matches("\\d{13}")) {
            throw new IllegalArgumentException("El código CAByS debe tener 13 dígitos");
        }
        p.setCodigoCabys(cabys);
    }

    /** Vacío borra el código; omitido (null) no cambia el valor guardado. */
    private void aplicarBarcode(ProductoRequestDTO dto, Producto p) {
        if (dto.getBarcode() == null) return;
        p.setBarcode(BarcodeNormalizer.paraGuardar(dto.getBarcode()));
    }

    private void validarModoPersonalizado(ProductoRequestDTO dto, Producto p) {
        String modo = dto.getModoPrecioPersonalizado();
        if (modo == null || modo.isBlank()) {
            modo = p.getModoPrecioPersonalizado();
        }
        if (modo == null || modo.isBlank()) {
            throw new IllegalArgumentException("Indicá el modo de precio del producto personalizado");
        }
        if (!MODOS_PERSONALIZADO.contains(modo)) {
            throw new IllegalArgumentException("Modo de precio personalizado inválido");
        }
        if ("RANGO".equals(modo)) {
            Integer min = dto.getPrecioPersonalizadoMin() != null
                ? dto.getPrecioPersonalizadoMin() : p.getPrecioPersonalizadoMin();
            Integer max = dto.getPrecioPersonalizadoMax() != null
                ? dto.getPrecioPersonalizadoMax() : p.getPrecioPersonalizadoMax();
            if (min == null || max == null || min < 1 || max < min) {
                throw new IllegalArgumentException("Indicá un rango de precio válido (mínimo y máximo)");
            }
        }
    }
}
