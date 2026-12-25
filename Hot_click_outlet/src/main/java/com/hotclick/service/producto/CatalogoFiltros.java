package com.hotclick.service.producto;

import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.utils.Constants;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/**
 * Filtros y orden opcionales de {@code GET /api/productos}, resueltos en la base para que el listado pida solo la
 * página que muestra. La visibilidad es la misma de {@code ProductoRepository.findByEstadoAndEmpresaAprobada}
 * (docs/requisitos-producto-visible.md): si cambia allá, tiene que cambiar acá. La cubre CatalogoPaginadoTest.
 *
 * @param categoriaId      solo esa categoría; {@code null} = todas
 * @param marcaId          solo esa marca; {@code null} = todas
 * @param tienda           slug del negocio; {@code null} = todos
 * @param precioMax        precio de venta máximo en colones, inclusive; {@code null} = sin tope
 * @param agruparVariantes un solo producto (el más nuevo) por grupo de variantes de cada negocio
 */
public record CatalogoFiltros(Long categoriaId, Long marcaId, String tienda, Integer precioMax, Orden orden,
                              boolean agruparVariantes) {

    /** Órdenes admitidos. Todos desempatan por id descendente: ninguna fila se repite ni se salta entre páginas. */
    public enum Orden {
        RECIENTES, DISPONIBLES, DESTACADOS, PRECIO_ASC, PRECIO_DESC, NOMBRE;

        /** Valor de {@code ?sort=}; uno desconocido o ausente es el orden de siempre (del más nuevo al más viejo). */
        public static Orden desde(String sort) {
            return switch (sort == null ? "" : sort) {
                case "disponibles" -> DISPONIBLES;
                case "featured" -> DESTACADOS;
                case "price_asc" -> PRECIO_ASC;
                case "price_desc" -> PRECIO_DESC;
                case "name" -> NOMBRE;
                default -> RECIENTES;
            };
        }
    }

    public CatalogoFiltros {
        tienda = tienda == null || tienda.isBlank() ? null : tienda.trim();
        precioMax = precioMax == null || precioMax <= 0 ? null : precioMax;
    }

    /** Sin filtros nuevos (la categoría sola ya tenía su propia consulta): se responde por el camino de siempre. */
    public boolean soloCatalogoBase() {
        return marcaId == null && tienda == null && precioMax == null && orden == Orden.RECIENTES && !agruparVariantes;
    }

    Specification<Producto> especificacion() {
        return (producto, consulta, cb) -> {
            consulta.orderBy(ordenes(producto, cb));
            Predicate filtros = condiciones(producto, cb);
            return agruparVariantes ? cb.and(filtros, representaSuGrupo(producto, consulta, cb)) : filtros;
        };
    }

    private Predicate condiciones(Root<Producto> producto, CriteriaBuilder cb) {
        Join<Producto, Empresa> negocio = producto.join("empresa");
        List<Predicate> y = new ArrayList<>(List.of(
            cb.equal(producto.get("estado"), Constants.ESTADO_ACTIVO),
            cb.isTrue(producto.get("visibleCatalogo")),
            cb.isFalse(producto.get("vendido")),
            cb.equal(negocio.get("estadoEmpresa"), "ACTIVO"),
            cb.isTrue(negocio.get("visibilidadPublica")),
            cb.isFalse(negocio.get("esPrueba")),
            cb.or(cb.isNull(negocio.get("estadoPlan")),
                cb.notEqual(negocio.get("estadoPlan"), Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA))));
        if (categoriaId != null) y.add(cb.equal(producto.get("categoria").get("id"), categoriaId));
        if (marcaId != null) y.add(cb.equal(producto.get("marca").get("id"), marcaId));
        if (tienda != null) y.add(deLaTienda(negocio, cb));
        if (precioMax != null) y.add(cb.lessThanOrEqualTo(producto.<Integer>get("precioVenta"), precioMax));
        return cb.and(y.toArray(Predicate[]::new));
    }

    /** Tope de un slug de tienda: uno más largo no existe y no se manda a la base. */
    static final int TIENDA_MAX = 120;

    /** Un slug con caracteres de control o demasiado largo no existe (y PostgreSQL rechaza el nulo): no llega a la base. */
    private Predicate deLaTienda(Join<Producto, Empresa> negocio, CriteriaBuilder cb) {
        return tienda.length() > TIENDA_MAX || tienda.chars().anyMatch(Character::isISOControl)
            ? cb.disjunction()
            : cb.equal(negocio.get("slug"), tienda);
    }

    /**
     * El más nuevo de su grupo entre los que cumplen los filtros. Se agrupa también por negocio: el id de grupo es
     * texto libre y un negocio no debe poder esconder productos de otro copiándolo.
     */
    private Predicate representaSuGrupo(Root<Producto> producto, CriteriaQuery<?> consulta, CriteriaBuilder cb) {
        Subquery<Long> masNuevos = consulta.subquery(Long.class);
        Root<Producto> otro = masNuevos.from(Producto.class);
        masNuevos.select(cb.max(otro.<Long>get("id")))
            .where(condiciones(otro, cb))
            .groupBy(otro.get("empresa").get("id"), otro.get("grupoVarianteId"));
        return cb.or(
            cb.isNull(producto.get("grupoVarianteId")),
            cb.equal(producto.get("grupoVarianteId"), ""),
            producto.get("id").in(masNuevos));
    }

    private List<Order> ordenes(Root<Producto> producto, CriteriaBuilder cb) {
        Order porId = cb.desc(producto.get("id"));
        return switch (orden) {
            case RECIENTES -> List.of(porId);
            case DISPONIBLES -> List.of(cb.asc(agotadosAlFinal(producto, cb)), porId);
            case DESTACADOS -> List.of(cb.desc(producto.get("destacado")), porId);
            case PRECIO_ASC -> List.of(cb.asc(producto.get("precioVenta")), porId);
            case PRECIO_DESC -> List.of(cb.desc(producto.get("precioVenta")), porId);
            case NOMBRE -> List.of(cb.asc(cb.lower(producto.get("nombreProducto"))), porId);
        };
    }

    private static Expression<Integer> agotadosAlFinal(Root<Producto> producto, CriteriaBuilder cb) {
        return cb.<Integer>selectCase()
            .when(cb.greaterThan(producto.<Integer>get("stockActual"), 0), 0)
            .otherwise(1);
    }
}
