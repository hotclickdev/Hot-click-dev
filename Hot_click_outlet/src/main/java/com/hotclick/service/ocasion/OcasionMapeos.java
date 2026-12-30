package com.hotclick.service.ocasion;

import com.hotclick.dto.OcasionAdminDTO;
import com.hotclick.dto.OcasionDTO;
import com.hotclick.dto.OcasionNegocioDTO;
import com.hotclick.dto.OcasionProductoDTO;
import com.hotclick.model.Ocasion;
import com.hotclick.model.ProductoOcasion;
import com.hotclick.repository.OcasionNegocioFila;
import com.hotclick.repository.OcasionProductoFila;
import org.springframework.data.domain.Page;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Conversiones y validaciones en memoria de ocasiones. No toca la base de datos. */
final class OcasionMapeos {

    private OcasionMapeos() {}

    static String normalizar(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    /** Slugs pedidos por el administrador: sin vacíos ni repetidos y como mucho {@code max}. */
    static Set<String> slugsEstrictos(List<String> pedidos, int max) {
        Set<String> slugs = new LinkedHashSet<>();
        for (String s : pedidos == null ? List.<String>of() : pedidos) {
            String n = normalizar(s);
            if (n.isEmpty() || !slugs.add(n)) throw new IllegalArgumentException("Ocasión repetida o vacía");
        }
        if (slugs.size() > max) throw new IllegalArgumentException("Máximo " + max + " ocasiones por producto");
        return slugs;
    }

    /** Sugerencias de la IA: se ignoran vacíos y repetidos. */
    static Set<String> slugsTolerantes(List<String> sugeridos) {
        Set<String> slugs = new LinkedHashSet<>();
        for (String s : sugeridos) {
            String n = normalizar(s);
            if (!n.isEmpty()) slugs.add(n);
        }
        return slugs;
    }

    static List<OcasionDTO> publicas(List<Ocasion> lista) {
        return lista.stream()
            .map(o -> new OcasionDTO(o.getSlug(), o.getNombreEs(), o.getNombreEn(), o.getNombrePt(), o.getIcono()))
            .toList();
    }

    static List<OcasionAdminDTO> admin(List<Ocasion> lista) {
        return lista.stream().map(OcasionMapeos::admin).toList();
    }

    static OcasionAdminDTO admin(Ocasion o) {
        return new OcasionAdminDTO(o.getId(), o.getSlug(), o.getNombreEs(), o.getNombreEn(), o.getNombrePt(),
            o.getIcono(), o.getOrden(), o.getActivo());
    }

    static Page<OcasionProductoDTO> productos(Page<OcasionProductoFila> filas) {
        return filas.map(f -> new OcasionProductoDTO(f.getId(), f.getNombre(), f.getPrecio(), f.getPrecioAnterior(),
            Boolean.TRUE.equals(f.getCotizar()), f.getImagenUrl(), f.getNegocioSlug(), f.getNegocioNombre()));
    }

    static Page<OcasionNegocioDTO> negocios(Page<OcasionNegocioFila> filas) {
        return filas.map(f -> new OcasionNegocioDTO(f.getSlug(), f.getNombre(), f.getLogoUrl(), f.getCategoria(),
            f.getProductos() == null ? 0 : f.getProductos()));
    }

    static List<ProductoOcasion> relaciones(Long productoId, List<Ocasion> ocasiones, String origen) {
        return ocasiones.stream().map(o -> new ProductoOcasion(productoId, o.getId(), origen)).toList();
    }

    /** Ocasiones activas sugeridas, en el orden pedido, que aún no están asignadas, hasta llenar el cupo. */
    static List<Ocasion> nuevasParaIa(Set<String> slugs, List<Ocasion> activas, Set<Long> yaAsignadas, int cupo) {
        return slugs.stream()
            .flatMap(sl -> activas.stream().filter(o -> o.getSlug().equals(sl)))
            .filter(o -> !yaAsignadas.contains(o.getId()))
            .limit(cupo)
            .toList();
    }

    static Set<Long> idsOcasion(List<ProductoOcasion> relaciones) {
        return relaciones.stream().map(ProductoOcasion::getOcasionId).collect(java.util.stream.Collectors.toSet());
    }
}
