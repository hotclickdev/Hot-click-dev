package com.hotclick.service.encargofoto;

import com.hotclick.dto.NegocioPublicoDTO;
import com.hotclick.rag.dto.ProductoContexto;
import com.hotclick.service.negocio.DirectorioNegociosService;
import com.hotclick.service.publicchat.PublicChatIntentHelper;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Negocios que podrían ofrecer lo que se ve en la foto. Solo salen del directorio público (activos, visibles, con
 * productos y sin negocios de prueba) y con sus datos de vitrina: nunca contacto.
 *
 * <p>Puntaje: los productos cercanos por embedding mandan (el primero vale más) y suman las palabras que coinciden
 * con la categoría o el nombre del negocio.
 */
@Service
public class EncargoFotoSugerencias {

    static final int MAX_SUGERIDOS = 6;
    private static final int PUNTOS_CATEGORIA = 10;
    private static final int PUNTOS_NOMBRE = 6;
    private static final int PUNTOS_PRODUCTO = 20;
    private static final int LARGO_MINIMO_PALABRA = 4;

    private final EncargoFotoConfig config;
    private final DirectorioNegociosService directorio;
    private final PublicChatIntentHelper intentHelper;

    public EncargoFotoSugerencias(EncargoFotoConfig config, DirectorioNegociosService directorio,
                                  PublicChatIntentHelper intentHelper) {
        this.config = config;
        this.directorio = directorio;
        this.intentHelper = intentHelper;
    }

    public boolean habilitadas() {
        return config.habilitado();
    }

    /** Bloque {@code encargos} de la respuesta de la búsqueda por foto. */
    public Map<String, Object> para(String consulta, List<ProductoContexto> cercanos) {
        Map<String, Object> bloque = new LinkedHashMap<>();
        bloque.put("avisarNegocios", config.avisarNegocios());
        bloque.put("maxNegocios", EncargoFotoConfig.MAX_NEGOCIOS);
        bloque.put("negocios", negocios(consulta, cercanos));
        return bloque;
    }

    List<NegocioPublicoDTO> negocios(String consulta, List<ProductoContexto> cercanos) {
        Set<String> palabras = palabrasDe(consulta);
        Map<String, Integer> porProducto = puntosPorProducto(cercanos);
        if (palabras.isEmpty() && porProducto.isEmpty()) return List.of();

        Map<String, Integer> puntos = new HashMap<>();
        List<NegocioPublicoDTO> publicos = directorio.publicos();
        for (NegocioPublicoDTO n : publicos) {
            int total = porProducto.getOrDefault(n.slug(), 0);
            if (coincide(n.categoria(), palabras)) total += PUNTOS_CATEGORIA;
            if (coincide(n.nombre(), palabras)) total += PUNTOS_NOMBRE;
            puntos.put(n.slug(), total);
        }
        return publicos.stream()
            .filter(n -> puntos.get(n.slug()) > 0)
            .sorted(Comparator.comparingInt((NegocioPublicoDTO n) -> puntos.get(n.slug())).reversed()
                .thenComparing(NegocioPublicoDTO::nombre))
            .limit(MAX_SUGERIDOS)
            .toList();
    }

    /** Solo cuenta el producto más cercano de cada negocio: tener muchos productos no sube en la lista. */
    private static Map<String, Integer> puntosPorProducto(List<ProductoContexto> cercanos) {
        Map<String, Integer> puntos = new HashMap<>();
        for (int i = 0; i < cercanos.size(); i++) {
            String slug = cercanos.get(i).empresaSlug();
            if (slug != null) puntos.putIfAbsent(slug, Math.max(1, PUNTOS_PRODUCTO - i));
        }
        return puntos;
    }

    private Set<String> palabrasDe(String consulta) {
        List<String> terminos = intentHelper.userTerms(consulta);
        Set<String> palabras = new HashSet<>();
        terminos.forEach(t -> palabras.addAll(separar(t)));
        intentHelper.expandSynonyms(terminos).forEach(t -> palabras.addAll(separar(t)));
        return palabras;
    }

    private static boolean coincide(String texto, Set<String> palabras) {
        return separar(texto).stream().anyMatch(palabras::contains);
    }

    /** Palabras sin tildes, en minúscula y en singular simple («joyas» y «joya» coinciden). */
    private static List<String> separar(String texto) {
        return Arrays.stream(DirectorioNegociosService.normalizar(texto).split("[^a-z0-9]+"))
            .filter(p -> p.length() >= LARGO_MINIMO_PALABRA)
            .map(p -> p.endsWith("s") ? p.substring(0, p.length() - 1) : p)
            .toList();
    }
}
