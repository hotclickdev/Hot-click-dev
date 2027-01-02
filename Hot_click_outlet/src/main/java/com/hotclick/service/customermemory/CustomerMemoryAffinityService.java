package com.hotclick.service.customermemory;

import com.hotclick.dto.GustosAffinityDto;
import com.hotclick.model.Categoria;
import com.hotclick.model.Marca;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Convierte {@code customer_memory} en scores de afinidad compatibles con gustos.ts.
 * Sin ML: resolución por nombre de categoría/marca y banda de presupuesto.
 */
@Service
public class CustomerMemoryAffinityService {

    static final int SCORE_CATEGORIA = 10;
    static final int SCORE_MARCA     = 8;
    static final int SCORE_BANDA     = 5;

    private final CustomerMemoryService memoryService;
    private final CategoriaRepository categoriaRepository;
    private final MarcaRepository marcaRepository;

    public CustomerMemoryAffinityService(CustomerMemoryService memoryService,
                                         CategoriaRepository categoriaRepository,
                                         MarcaRepository marcaRepository) {
        this.memoryService       = memoryService;
        this.categoriaRepository = categoriaRepository;
        this.marcaRepository     = marcaRepository;
    }

    public GustosAffinityDto buildAffinity(String visitorId) {
        if (!CustomerMemoryHelpers.isValidVisitorId(visitorId)) {
            return GustosAffinityDto.empty();
        }

        CustomerMemoryDto memoria = memoryService.getOrCreate(null, visitorId); // tenant-global-ok: Descubrí usa la memoria global de plataforma
        if (!memoria.hasContent()) {
            return GustosAffinityDto.empty();
        }

        List<Categoria> categorias = categoriaRepository.findPublicasByEstado(Constants.ESTADO_ACTIVO);
        List<Marca> marcas = marcaRepository.findPublicasByEstado(Constants.ESTADO_ACTIVO);

        Map<String, Double> scores = new LinkedHashMap<>();
        Set<String> categoryIds = new LinkedHashSet<>();
        Set<String> priceBands = new LinkedHashSet<>();

        for (String interest : memoria.interests()) {
            Long catId = matchCategoria(interest, categorias);
            if (catId == null) continue;
            scores.put("c:" + catId, (double) SCORE_CATEGORIA);
            categoryIds.add(String.valueOf(catId));
        }

        for (String brand : memoria.preferredBrands()) {
            Long marcaId = matchMarca(brand, marcas);
            if (marcaId == null) continue;
            scores.put("m:" + marcaId, (double) SCORE_MARCA);
        }

        if (memoria.estimatedBudget() != null && memoria.estimatedBudget() > 0) {
            String band = priceBand(memoria.estimatedBudget());
            scores.put("b:" + band, (double) SCORE_BANDA);
            priceBands.add(band);
        }

        if (categoryIds.isEmpty() && scores.isEmpty()) {
            return GustosAffinityDto.empty();
        }

        return new GustosAffinityDto(
            Map.copyOf(scores),
            List.copyOf(categoryIds),
            List.copyOf(priceBands),
            true
        );
    }

    static String normalize(String s) {
        if (s == null) return "";
        String lowered = s.toLowerCase(Locale.ROOT);
        String flat = java.text.Normalizer.normalize(lowered, java.text.Normalizer.Form.NFD);
        return flat.replaceAll("\\p{M}+", "").trim();
    }

    private static final Set<String> STOP_WORDS = Set.of("de", "la", "para", "con", "el", "los", "las", "y", "en", "del", "al");

    static List<String> words(String s) {
        String norm = normalize(s);
        if (norm.isEmpty()) return List.of();
        // Sin repetidas: "ropa ropa" no puede contar como igual a "ropa deportiva".
        Set<String> out = new LinkedHashSet<>();
        for (String w : norm.split("[\\s,;/]+")) {
            if (!w.isEmpty() && !STOP_WORDS.contains(w)) out.add(w);
        }
        return List.copyOf(out);
    }

    static boolean wordMatches(String a, String b) {
        if (a.equals(b)) return true;
        for (String cand : pluralVariants(b)) {
            if (pluralVariants(a).contains(cand)) return true;
        }
        return false;
    }

    private static Set<String> pluralVariants(String w) {
        Set<String> v = new LinkedHashSet<>();
        v.add(w);
        if (w.length() > 3 && w.endsWith("s")) v.add(w.substring(0, w.length() - 1));
        if (w.length() > 3 && w.endsWith("es")) v.add(w.substring(0, w.length() - 2));
        return v;
    }

    Long matchCategoriaVisible(String interest, List<Categoria> categorias) {
        return matchCategoria(interest, categorias);
    }

    Long matchMarcaVisible(String brand, List<Marca> marcas) {
        return matchMarca(brand, marcas);
    }

    private Long matchCategoria(String interest, List<Categoria> categorias) {
        return bestMatch(words(interest), categorias, Categoria::getNombreCategoria, Categoria::getId);
    }

    private Long matchMarca(String brand, List<Marca> marcas) {
        return bestMatch(words(brand), marcas, Marca::getNombreMarca, Marca::getId);
    }

    private <T> Long bestMatch(List<String> interestWords, List<T> items,
                               java.util.function.Function<T, String> nameGetter,
                               java.util.function.Function<T, Long> idGetter) {
        if (interestWords.isEmpty()) return null;
        Long bestId = null;
        boolean bestExact = false;
        int bestShared = 0;
        for (T item : items) {
            if (item == null) continue;
            String name = nameGetter.apply(item);
            if (name == null || name.isBlank()) continue;
            List<String> nameWords = words(name);
            if (nameWords.isEmpty()) continue;
            boolean exact = nameWords.size() == interestWords.size();
            int shared = 0;
            for (String iw : interestWords) {
                boolean hit = false;
                for (String nw : nameWords) {
                    if (wordMatches(iw, nw)) { hit = true; break; }
                }
                if (hit) shared++;
                else exact = false;
            }
            if (shared == 0) continue;
            boolean better = bestId == null
                || (exact && !bestExact)
                || (exact == bestExact && shared > bestShared);
            if (better) {
                bestId = idGetter.apply(item);
                bestExact = exact;
                bestShared = shared;
            }
        }
        return bestId;
    }

    /** Mismas bandas que frontend gustos.ts (₡ enteros). */
    static String priceBand(long precio) {
        if (precio < 10_000) return "b1";
        if (precio < 25_000) return "b2";
        if (precio < 50_000) return "b3";
        return "b4";
    }
}
