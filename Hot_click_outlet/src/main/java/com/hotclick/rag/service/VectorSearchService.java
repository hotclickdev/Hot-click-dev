package com.hotclick.rag.service;

import com.hotclick.service.contacto.ContactoPublicoPolicy;
import com.hotclick.service.contacto.ContactoTextoFiltro;
import com.hotclick.service.contacto.ContactoTextoPublico;
import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.rag.repository.ProductoEmbeddingRepository;
import com.hotclick.service.catalogo.CatalogoChatSql;
import com.hotclick.service.catalogo.ChatKeywordRankSql;
import com.hotclick.service.catalogo.ChatPrecioPersonalizado;
import com.hotclick.service.catalogo.ChatProductoMatchSql;
import com.hotclick.service.catalogo.ChatRankingConstants;
import com.hotclick.service.catalogo.ChatSearchTerms;
import com.hotclick.service.publicchat.PublicChatIntentHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Búsqueda de productos para el pipeline RAG.
 *
 * Estrategia:
 *   1. Embedding (pgvector coseno) con umbral {@link ChatRankingConstants#CHAT_DISTANCIA_MAXIMA}.
 *   2. Keyword (tsvector / ILIKE) — mismos términos de usuario que el chat público.
 *   3. Fusión RRF si ambas listas tienen resultados.
 */
@Service
public class VectorSearchService {

    private static final Logger log = LoggerFactory.getLogger(VectorSearchService.class);

    private static final String SELECT_FICHA = """
        SELECT p.id_producto,
               p.nombre_producto,
               p.sku,
               p.precio_venta,
               p.descripcion_corta,
               LEFT(COALESCE(p.descripcion_larga, ''), 400) AS descripcion_larga,
               p.imagen_principal_url,
               (p.stock_actual - COALESCE(p.stock_reservado, 0)) AS stock_disponible,
               p.tags,
               c.nombre_categoria AS nombre_categoria,
               %s,
               %s,
               LEFT(COALESCE(p.especificaciones, ''), 600) AS especificaciones,
               LEFT(COALESCE(p.como_usar, ''), 400) AS como_usar
        """.formatted(ContactoTextoPublico.SQL_PLAN_PRODUCTO, ContactoTextoPublico.SQL_NEGOCIO_PRODUCTO) + ChatPrecioPersonalizado.fragmentoSelectSql();

    private static final String SELECT_ASESOR = """
        SELECT p.id_producto,
               p.nombre_producto,
               p.sku,
               p.precio_venta,
               LEFT(COALESCE(p.descripcion_corta, ''), 400) AS descripcion_corta,
               LEFT(COALESCE(p.descripcion_larga, ''), 800) AS descripcion_larga,
               p.imagen_principal_url,
               (p.stock_actual - COALESCE(p.stock_reservado, 0)) AS stock_disponible,
               p.tags,
               c.nombre_categoria AS nombre_categoria,
               %s,
               %s,
               LEFT(COALESCE(p.especificaciones, ''), 1500) AS especificaciones,
               LEFT(COALESCE(p.como_usar, ''), 800) AS como_usar
        """.formatted(ContactoTextoPublico.SQL_PLAN_PRODUCTO, ContactoTextoPublico.SQL_NEGOCIO_PRODUCTO) + ChatPrecioPersonalizado.fragmentoSelectSql();

    private final EmbeddingService embeddingService;
    private final JdbcTemplate jdbc;
    private final PublicChatIntentHelper intentHelper;
    private final ProductoEmbeddingRepository embeddingRepo;

    public VectorSearchService(EmbeddingService embeddingService, JdbcTemplate jdbc,
                               PublicChatIntentHelper intentHelper,
                               ProductoEmbeddingRepository embeddingRepo) {
        this.embeddingService = embeddingService;
        this.jdbc = jdbc;
        this.intentHelper = intentHelper;
        this.embeddingRepo = embeddingRepo;
    }

    public List<ProductoContexto> buscarSimilares(Long empresaId, String query, int limit) {
        return buscarSimilares(empresaId, query, limit, false);
    }

    public List<ProductoContexto> buscarSimilares(Long empresaId, String query, int limit,
                                                  boolean marketplace) {
        boolean preferirPersonalizado = intentHelper.isPersonalizedIntent(query);
        List<ProductoContexto> semanticos = buscarPorEmbedding(
            empresaId, query, limit, marketplace, preferirPersonalizado);
        List<ProductoContexto> keywords = buscarPorKeywords(
            empresaId, query, limit, marketplace, preferirPersonalizado);
        if (semanticos.isEmpty()) return keywords;
        if (keywords.isEmpty()) return semanticos;
        List<ProductoContexto> fused = fusionRrf(semanticos, keywords, limit);
        if (!preferirPersonalizado) return fused;
        return priorizarPersonalizados(fused, limit);
    }

    /** Distancia máxima para sugerir el negocio de un producto cercano que no alcanza a ser coincidencia. */
    static final double FOTO_DISTANCIA_NEGOCIOS = 0.50;
    private static final int FOTO_CERCANOS = 20;

    /** Producto con su distancia coseno medida; {@code distancia} null si coincidió solo por palabras. */
    public record ProductoPuntuado(ProductoContexto producto, Double distancia) {
        /** Similitud 0-100 medida, o null si no se midió. */
        public Integer similitud() {
            if (distancia == null) return null;
            return (int) Math.round(Math.clamp(1 - distancia, 0.0, 1.0) * 100);
        }
    }

    /** {@code coincidencias}: lo que se muestra, de más a menos parecido. {@code cercanos}: para sugerir negocios. */
    public record ResultadoFoto(List<ProductoPuntuado> coincidencias, List<ProductoContexto> cercanos) {}

    /** Búsqueda por foto: un solo embedding, similitud medida y ordenada, más los vecinos lejanos. */
    public ResultadoFoto buscarParaFoto(Long empresaId, String query, int limit, boolean marketplace) {
        List<ProductoPuntuado> vecinos = consultarEmbedding(
            empresaId, query, FOTO_CERCANOS, marketplace, false, FOTO_DISTANCIA_NEGOCIOS);
        List<ProductoContexto> keywords = buscarPorKeywords(empresaId, query, limit, marketplace, false);
        return combinarFoto(vecinos, keywords, limit);
    }

    static ResultadoFoto combinarFoto(List<ProductoPuntuado> vecinos, List<ProductoContexto> keywords, int limit) {
        Map<Long, ProductoPuntuado> medidos = new LinkedHashMap<>();
        Map<Long, ProductoPuntuado> elegidos = new LinkedHashMap<>();
        for (ProductoPuntuado v : vecinos) {
            medidos.putIfAbsent(v.producto().id(), v);
            if (v.distancia() <= ChatRankingConstants.CHAT_DISTANCIA_MAXIMA) elegidos.putIfAbsent(v.producto().id(), v);
        }
        for (ProductoContexto k : keywords) {
            elegidos.putIfAbsent(k.id(), medidos.getOrDefault(k.id(), new ProductoPuntuado(k, null)));
        }
        List<ProductoPuntuado> coincidencias = elegidos.values().stream()
            .sorted(Comparator.comparing(ProductoPuntuado::distancia, Comparator.nullsLast(Comparator.naturalOrder())))
            .limit(limit)
            .toList();
        return new ResultadoFoto(coincidencias, vecinos.stream().map(ProductoPuntuado::producto).toList());
    }

    private List<ProductoContexto> buscarPorEmbedding(Long empresaId, String query, int limit,
                                                      boolean marketplace,
                                                      boolean preferirPersonalizado) {
        return consultarEmbedding(empresaId, query, limit, marketplace, preferirPersonalizado,
                ChatRankingConstants.CHAT_DISTANCIA_MAXIMA)
            .stream().map(ProductoPuntuado::producto).toList();
    }

    private List<ProductoPuntuado> consultarEmbedding(Long empresaId, String query, int limit,
                                                      boolean marketplace,
                                                      boolean preferirPersonalizado,
                                                      double distanciaMaxima) {
        // Sin la tabla de embeddings (dev sin pgvector) no se llama a Voyage: va directo a keywords.
        if (!embeddingRepo.tablaDisponible()) return List.of();
        try {
            float[] vector = embeddingService.generarEmbeddingConsulta(query);
            String vectorStr = toVectorString(vector);

            List<Object> params = new ArrayList<>();
            CatalogoChatSql.bindEmpresaSiTenant(params, empresaId, marketplace);
            params.add(vectorStr); // SELECT distancia
            params.add(vectorStr); // WHERE distancia
            params.add(distanciaMaxima);
            params.add(vectorStr); // ORDER BY
            params.add(limit);

            String boostPers = ChatPrecioPersonalizado.orderBoostPersonalizado(preferirPersonalizado);
            String sql = SELECT_FICHA
                + ", (emb.embedding <=> ?::vector) AS distancia"
                + " FROM hot_click_producto_embedding_tb emb"
                + " JOIN hot_click_producto_tb p ON p.id_producto = emb.fk_id_producto"
                + CatalogoChatSql.joins(marketplace)
                + " WHERE " + CatalogoChatSql.whereVisible(marketplace, true)
                + " AND (emb.embedding <=> ?::vector) <= ?"
                + " ORDER BY "
                + boostPers
                + "emb.embedding <=> ?::vector, "
                + "CASE WHEN p.imagen_principal_url IS NOT NULL AND TRIM(p.imagen_principal_url) <> '' THEN 0 ELSE 1 END"
                + " LIMIT ?";

            List<ProductoPuntuado> resultados = jdbc.query(sql,
                (rs, rowNum) -> new ProductoPuntuado(mapProducto(rs), rs.getDouble("distancia")), params.toArray());
            if (!resultados.isEmpty()) return resultados;
            log.debug("[vector-search] Embedding OK pero sin filas bajo umbral — fallback keyword");
        } catch (Exception e) {
            log.warn("[vector-search] Embedding falló empresa={}: {} — usando fallback por palabras clave",
                empresaId, e.getMessage());
        }
        return List.of();
    }

    private List<ProductoContexto> buscarPorKeywords(Long empresaId, String query, int limit,
                                                     boolean marketplace,
                                                     boolean preferirPersonalizado) {
        try {
            List<String> userTerms = intentHelper.userTerms(query);
            if (userTerms.isEmpty()) return Collections.emptyList();
            List<String> synonymBoost = intentHelper.expandSynonyms(userTerms);

            List<ProductoContexto> porTs = buscarPorTsvector(
                empresaId, marketplace, ChatSearchTerms.websearchQuery(userTerms), limit,
                synonymBoost, preferirPersonalizado);
            if (!porTs.isEmpty()) return porTs;

            List<String> likeTerms = ChatSearchTerms.unionIlike(userTerms, synonymBoost);
            List<Object> params = new ArrayList<>();
            CatalogoChatSql.bindEmpresaSiTenant(params, empresaId, marketplace);
            for (String term : likeTerms) {
                ChatProductoMatchSql.bindTermino(params, term);
            }
            ChatKeywordRankSql.bindScoreTerminos(params, userTerms);
            ChatKeywordRankSql.bindScoreTerminos(params, synonymBoost);
            params.add(limit);

            String boostPers = ChatPrecioPersonalizado.orderBoostPersonalizado(preferirPersonalizado);
            String order = preferirPersonalizado
                ? " ORDER BY " + boostPers
                    + "CASE WHEN p.imagen_principal_url IS NOT NULL AND TRIM(p.imagen_principal_url) <> '' "
                    + "THEN 0 ELSE 1 END, "
                    + ChatKeywordRankSql.scoreExpr(userTerms.size(), 4, 3, 3, 1) + " DESC, "
                    + (synonymBoost.isEmpty() ? "" : ChatKeywordRankSql.scoreExpr(synonymBoost.size(), 1, 1, 1, 0) + " DESC, ")
                    + "p.id_producto DESC"
                : ChatKeywordRankSql.orderByRelevancia(userTerms.size(), synonymBoost.size());

            String sql = SELECT_FICHA
                + " FROM hot_click_producto_tb p"
                + CatalogoChatSql.joins(marketplace)
                + " WHERE " + CatalogoChatSql.whereVisible(marketplace, true)
                + " AND (" + ChatProductoMatchSql.orDeTerminos(likeTerms.size()) + ")"
                + order
                + " LIMIT ?";

            List<ProductoContexto> resultados = jdbc.query(sql, (rs, rowNum) -> mapProducto(rs), params.toArray());
            log.debug("[vector-search] Fallback keyword empresa={} marketplace={} query='{}' → {} resultados",
                empresaId, marketplace, query, resultados.size());
            return resultados;
        } catch (Exception ex) {
            log.warn("[vector-search] Fallback keyword también falló empresa={}: {}", empresaId, ex.getMessage());
            return Collections.emptyList();
        }
    }

    private List<ProductoContexto> buscarPorTsvector(Long empresaId, boolean marketplace,
                                                     String webQuery, int limit,
                                                     List<String> synonymBoost,
                                                     boolean preferirPersonalizado) {
        if (webQuery == null || webQuery.isBlank()) return List.of();
        try {
            List<Object> params = new ArrayList<>();
            params.add(webQuery);
            CatalogoChatSql.bindEmpresaSiTenant(params, empresaId, marketplace);
            params.add(webQuery);
            ChatKeywordRankSql.bindScoreTerminos(params, synonymBoost);
            params.add(limit);
            int synCount = synonymBoost == null ? 0 : synonymBoost.size();
            String boostPers = ChatPrecioPersonalizado.orderBoostPersonalizado(preferirPersonalizado);
            String sql = SELECT_FICHA
                + ", ts_rank(p.search_vector, websearch_to_tsquery('spanish', ?)) AS rank"
                + " FROM hot_click_producto_tb p"
                + CatalogoChatSql.joins(marketplace)
                + " WHERE " + CatalogoChatSql.whereVisible(marketplace, true)
                + " AND p.search_vector @@ websearch_to_tsquery('spanish', ?)"
                + " ORDER BY "
                + boostPers
                + "rank DESC, "
                + "CASE WHEN p.imagen_principal_url IS NOT NULL AND TRIM(p.imagen_principal_url) <> '' THEN 0 ELSE 1 END"
                + (synCount > 0 ? ", " + ChatKeywordRankSql.scoreExpr(synCount, 1, 1, 1, 0) + " DESC" : "")
                + ", p.id_producto DESC"
                + " LIMIT ?";
            return jdbc.query(sql, (rs, rowNum) -> mapProducto(rs), params.toArray());
        } catch (Exception e) {
            log.debug("[vector-search] tsvector falló: {}", e.getMessage());
            return List.of();
        }
    }

    /** Reciprocal Rank Fusion de dos listas ordenadas. */
    static List<ProductoContexto> fusionRrf(List<ProductoContexto> a, List<ProductoContexto> b, int limit) {
        Map<Long, Double> scores = new LinkedHashMap<>();
        Map<Long, ProductoContexto> byId = new LinkedHashMap<>();
        addRrfScores(a, scores, byId);
        addRrfScores(b, scores, byId);
        return scores.entrySet().stream()
            .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
            .limit(limit)
            .map(e -> byId.get(e.getKey()))
            .toList();
    }

    private static void addRrfScores(List<ProductoContexto> list,
                                     Map<Long, Double> scores,
                                     Map<Long, ProductoContexto> byId) {
        int k = ChatRankingConstants.RRF_K;
        for (int i = 0; i < list.size(); i++) {
            ProductoContexto p = list.get(i);
            if (p.id() == null) continue;
            byId.putIfAbsent(p.id(), p);
            scores.merge(p.id(), 1.0 / (k + i + 1), Double::sum);
        }
    }

    public List<ProductoContexto> buscarPorId(Long empresaId, Long productoId, boolean marketplace) {
        if (productoId == null || productoId <= 0) return List.of();
        List<Object> params = new ArrayList<>();
        CatalogoChatSql.bindEmpresaSiTenant(params, empresaId, marketplace);
        params.add(productoId);
        String sql = SELECT_ASESOR
            + " FROM hot_click_producto_tb p"
            + CatalogoChatSql.joins(marketplace)
            + " WHERE " + CatalogoChatSql.whereFichaAsesor(marketplace)
            + " AND p.id_producto = ?";
        return jdbc.query(sql, (rs, rowNum) -> mapProducto(rs), params.toArray());
    }

    private static ProductoContexto mapProducto(java.sql.ResultSet rs) throws java.sql.SQLException {
        boolean personalizado = rs.getBoolean("es_personalizado");
        String modo = rs.getString("modo_precio_personalizado");
        Integer precioVenta = (Integer) rs.getObject("precio_venta");
        Integer min = (Integer) rs.getObject("precio_personalizado_min");
        Integer max = (Integer) rs.getObject("precio_personalizado_max");
        // Plan sin contacto directo (EMPRENDEDOR, sin plan): texto libre enmascarado para el chat público.
        boolean oculta = !ContactoPublicoPolicy.permiteContacto(columnaOpcional(rs, "plan_empresa"));
        String instrucciones = t(oculta, rs.getString("instrucciones_personalizacion"));
        Integer precioNum = ChatPrecioPersonalizado.precioNumerico(
            personalizado, ChatPrecioPersonalizado.modo(modo), precioVenta, null, min);
        String etiqueta = ChatPrecioPersonalizado.etiqueta(
            personalizado, ChatPrecioPersonalizado.modo(modo), precioVenta, null, min, max);
        return new ProductoContexto(
            rs.getLong("id_producto"),
            t(oculta, rs.getString("nombre_producto")),
            rs.getString("sku"),
            precioNum,
            t(oculta, rs.getString("descripcion_corta")),
            rs.getString("imagen_principal_url"),
            rs.getInt("stock_disponible"),
            t(oculta, rs.getString("tags")),
            rs.getString("nombre_categoria"),
            t(oculta, rs.getString("especificaciones")),
            t(oculta, rs.getString("como_usar")),
            personalizado,
            ChatPrecioPersonalizado.modo(modo),
            min,
            max,
            instrucciones == null || instrucciones.isBlank() ? null : instrucciones,
            etiqueta,
            t(oculta, columnaOpcional(rs, "descripcion_larga")),
            columnaOpcional(rs, "empresa_nombre"),
            columnaOpcional(rs, "empresa_slug")
        );
    }

    private static String t(boolean oculta, String texto) {
        return oculta ? ContactoTextoFiltro.ocultar(texto) : texto;
    }

    private static String columnaOpcional(java.sql.ResultSet rs, String columna) {
        try {
            String v = rs.getString(columna);
            return v == null || v.isBlank() ? null : v;
        } catch (java.sql.SQLException e) {
            return null;
        }
    }

    private static List<ProductoContexto> priorizarPersonalizados(List<ProductoContexto> lista, int limit) {
        List<ProductoContexto> personalizados = lista.stream()
            .filter(p -> Boolean.TRUE.equals(p.esPersonalizado()))
            .toList();
        if (personalizados.isEmpty()) return lista.stream().limit(limit).toList();
        List<ProductoContexto> out = new ArrayList<>(personalizados);
        for (ProductoContexto p : lista) {
            if (out.size() >= limit) break;
            if (!Boolean.TRUE.equals(p.esPersonalizado())) out.add(p);
        }
        return out.stream().limit(limit).toList();
    }

    static String toVectorString(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format(Locale.ROOT, "%.8f", vector[i]));
        }
        return sb.append(']').toString();
    }
}
