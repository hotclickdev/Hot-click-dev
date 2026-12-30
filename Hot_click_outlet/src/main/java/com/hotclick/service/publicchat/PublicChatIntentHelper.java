package com.hotclick.service.publicchat;

import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class PublicChatIntentHelper {

    public boolean isOffTopic(String message) {
        if (message == null || message.isBlank()) return false;
        Set<String> tokens = tokensNormalizados(message);
        for (String trigger : PublicChatIntentLexicon.OFF_TOPIC_TRIGGERS) {
            if (tokens.contains(normalize(trigger))) return true;
        }
        return false;
    }

    public boolean isGreeting(String message) {
        if (message == null || message.isBlank()) return false;
        String n = normalize(message.trim());
        for (String g : PublicChatIntentLexicon.GREETINGS) {
            String gn = normalize(g);
            if (n.equals(gn) || n.startsWith(gn + " ") || n.startsWith(gn + ",")
                || n.startsWith(gn + "!") || n.startsWith(gn + "?")) return true;
        }
        return false;
    }

    private Set<String> tokensNormalizados(String message) {
        String[] words = message.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-záéíóúüñ\\s]", " ")
            .split("\\s+");
        Set<String> tokens = new LinkedHashSet<>();
        for (String w : words) {
            if (w.isBlank()) continue;
            tokens.add(normalize(w));
        }
        return tokens;
    }

    public String normalize(String s) {
        String n = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "");
    }

    public boolean isBusinessInfoQuery(String message) {
        String n = normalize(message);
        boolean mentionsStore = n.contains("hotclick") || n.contains("la tienda") || n.contains("the store");
        boolean asksWhatWho = n.contains("que es") || n.contains("what is") || n.contains("quienes son")
            || n.contains("sobre ustedes") || n.contains("about you") || n.contains("informacion de");
        return mentionsStore && asksWhatWho;
    }

    /** "¿Hacen envíos a Cartago?", "¿Cuánto tarda el envío?": pregunta de logística, no búsqueda de producto. */
    public boolean isShippingQuery(String message) {
        String n = normalize(message);
        return n.matches(".*\\b(envio|envios|enviar|envian|shipping|ship|delivery)\\b.*");
    }

    public boolean isWhatsappContactQuery(String message) {
        return normalize(message).contains("whatsapp");
    }

    public boolean isShowAllOrPopularQuery(String message) {
        String n = normalize(message);
        return n.contains("todos los productos") || n.contains("productos populares")
            || n.contains("lo mas popular") || n.contains("mas popular")
            || n.contains("popular products") || n.contains("all products");
    }

    /**
     * Catálogo a mostrar: “populares / todos”, o el mensaje no dejó categoría
     * (“qué productos tenés”, “qué venden”).
     */
    public boolean isCatalogBrowseQuery(String message) {
        if (isShowAllOrPopularQuery(message)) return true;
        return userTerms(message).isEmpty();
    }

    public boolean isOfferQuery(String message) {
        String n = normalize(message);
        return n.contains("en oferta") || n.contains("ofertas") || n.contains("on sale") || n.contains("descuento");
    }

    public boolean isProductFaqFollowUp(String message) {
        String n = normalize(message);
        return PublicChatIntentLexicon.FAQ_FOLLOWUP_PHRASES.stream().anyMatch(n::contains);
    }

    /** Marcadores de inglés; «a» se excluye porque también es palabra en español. */
    private static final Set<String> ENGLISH_MARKERS = Set.of(
        "the", "an", "is", "are", "what", "how", "where", "i", "need",
        "looking", "want", "show", "find", "buy", "price", "cheap",
        "good", "best", "any", "more"
    );

    public boolean isEnglish(String msg) {
        if (msg == null || msg.isBlank()) return false;
        String[] words = msg.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-záéíóúüñ]+", " ")
            .trim()
            .split("\\s+");
        Set<String> found = new HashSet<>();
        for (String w : words) {
            if (ENGLISH_MARKERS.contains(w) && found.add(w) && found.size() >= 2) return true;
        }
        return false;
    }

    public Long extractMaxBudget(String msg) {
        return PublicChatBudgetExtractor.extractMaxBudget(msg);
    }

    public boolean isPersonalizedIntent(String msg) {
        if (msg == null || msg.isBlank()) return false;
        String n = normalize(msg);
        return PublicChatIntentLexicon.PERSONALIZED_INTENT_PHRASES.stream().anyMatch(n::contains);
    }

    public boolean isGiftIntent(String msg) {
        if (msg == null || msg.isBlank()) return false;
        String n = normalize(msg.trim());
        if (n.matches("(?s).*\\b(presents?|gifts?|bodas?)\\b.*")) return true;
        return n.contains("regalar") || n.contains("regalo") || n.contains("obsequio")
            || n.contains("cumpleanos") || n.contains("aniversario")
            || n.contains("navidad") || n.contains("dia de la madre")
            || n.contains("dia del padre") || n.contains("san valentin")
            || n.contains("quinceanos") || n.contains("dia del nino")
            || n.contains("para mi mama") || n.contains("para mi papa")
            || n.contains("para mi esposa") || n.contains("para mi esposo")
            || n.contains("para mi novio") || n.contains("para mi novia");
    }

    public Set<String> extractNegations(String msg) {
        Set<String> negated = new LinkedHashSet<>();
        if (msg == null || msg.isBlank()) return negated;
        Pattern p = Pattern.compile(
            "(?:\\bsin que sea|\\bno quiero que|\\bno quiero|\\bsin que|\\bno sea|\\bque no|\\bsin)\\s+" +
            "(?:(?:sea|tenga|lleve|traiga)\\s+)?(?:de\\s+)?([a-záéíóúüñ]+)"
        );
        Matcher m = p.matcher(msg.toLowerCase(Locale.ROOT));
        while (m.find()) negated.add(m.group(1));
        return negated;
    }

    public boolean isOutsideBusinessHours() {
        int hour = ZonedDateTime.now(PublicChatIntentLexicon.CR_TZ).getHour();
        return hour < 8 || hour >= 20;
    }

    public String classifyIntent(String msg, boolean isGift, Long budget) {
        if (isPersonalizedIntent(msg)) return "PERSONALIZADO";
        if (isGift) return "REGALO";
        if (budget != null) return "PRESUPUESTO";
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("huele") || lower.contains("feo") || lower.contains("frío")
            || lower.contains("calor") || lower.contains("oscuro") || lower.contains("humedad")
            || lower.contains("sucio") || lower.contains("ruido") || lower.contains("organizar")
            || lower.contains("problema") || lower.contains("solución")) return "PROBLEMA";
        return "GENERAL";
    }

    /**
     * Términos del usuario (sin stopwords ni sinónimos).
     * Los sinónimos solo se usan como boost de rank, no para el match ILIKE.
     */
    public List<String> userTerms(String message) {
        if (message == null || message.isBlank()) return List.of();
        String[] words = message.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-záéíóúüñ\\s]", " ")
            .split("\\s+");
        return Arrays.stream(words)
            .filter(w -> {
                String n = normalize(w);
                return n.length() > 2 && !PublicChatIntentLexicon.STOP.contains(n);
            })
            .distinct()
            .toList();
    }

    /** tsquery OR solo con términos del usuario (sinónimos ya no amplían el match). */
    public String buildTsQuery(String message) {
        List<String> terms = userTerms(message);
        if (terms.isEmpty()) return "";
        return String.join(" | ", terms);
    }

    /** Sinónimos para boost de ranking — no para WHERE ILIKE. */
    public List<String> synonymBoostTerms(String message) {
        return expandSynonyms(userTerms(message));
    }

    public List<String> expandSynonyms(List<String> terms) {
        return PublicChatSynonymExpander.expandSynonyms(terms);
    }
}
