package com.hotclick.service.extraccion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.ExtraccionService;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
class ExtraccionJsonLdDetalleExtractor {

    private static final Logger log = LoggerFactory.getLogger(ExtraccionJsonLdDetalleExtractor.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int PROFUNDIDAD_MAX = 5;
    private static final int NODOS_MAX = 200;

    /** Extrae datos de JSON-LD schema.org (Product, HowTo) del documento HTML. */
    void extraerDeJsonLD(Document doc, ExtraccionService.DetallesProducto d) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            try {
                JsonNode root = JSON.readTree(script.html());
                recorrer(root, 0, new int[]{0}, d);
            } catch (Exception e) { log.debug("json-ld parse error: {}", e.getMessage()); }
        }
    }

    private void recorrer(JsonNode node, int depth, int[] count, ExtraccionService.DetallesProducto d) {
        if (node == null || node.isMissingNode() || depth > PROFUNDIDAD_MAX) return;
        if (count[0]++ >= NODOS_MAX) return;
        if (node.isObject()) {
            if (node.has("@graph")) {
                recorrer(node.get("@graph"), depth + 1, count, d);
                return;
            }
            aplicarSchema(node, d);
        } else if (node.isArray()) {
            for (JsonNode child : node) recorrer(child, depth + 1, count, d);
        }
    }

    void aplicarSchema(JsonNode node, ExtraccionService.DetallesProducto d) {
        String type = leerTipo(node.path("@type"));
        if (type.contains("Product")) {
            if (d.nombre == null || d.nombre.isBlank()) {
                String n = node.path("name").asText("").trim();
                if (!n.isBlank()) d.nombre = n;
            }
            if (d.descripcionCorta == null) {
                String desc = node.path("description").asText("").trim();
                if (desc.length() > 20) d.descripcionCorta = desc;
            }
            if (d.marca == null) {
                String bn = leerMarca(node.path("brand"));
                if (!bn.isBlank()) d.marca = bn.trim();
            }
            if (d.especificaciones == null) {
                JsonNode props = node.path("additionalProperty");
                if (props.isObject()) {
                    com.fasterxml.jackson.databind.node.ArrayNode arr = JSON.createArrayNode();
                    arr.add(props);
                    props = arr;
                }
                if (props.isArray() && props.size() > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (JsonNode p : props) {
                        String k = p.path("name").asText("").trim();
                        String v = p.path("value").asText("").trim();
                        if (!k.isBlank() && !v.isBlank()) sb.append(k).append(": ").append(v).append("\n");
                        if (sb.length() > 450) break;
                    }
                    if (sb.length() > 0) d.especificaciones = sb.toString().trim();
                }
            }
        } else if (type.contains("HowTo")) {
            if (d.comoUsar == null) {
                JsonNode steps = node.path("step");
                if (steps.isObject()) steps = steps.hasNonNull("text") ? steps.path("text") : steps.path("name");
                if (steps.isTextual()) {
                    String t = steps.asText("").trim();
                    if (!t.isBlank()) d.comoUsar = t;
                } else if (steps.isArray()) {
                    List<String> texts = new ArrayList<>();
                    for (JsonNode s : steps) {
                        String t = s.isTextual() ? s.asText("") : s.path("text").asText(s.path("name").asText(""));
                        t = t.trim();
                        if (!t.isBlank()) texts.add(t);
                        if (texts.size() >= 3) break;
                    }
                    if (!texts.isEmpty()) d.comoUsar = String.join(" ", texts);
                }
            }
        }
    }

    private String leerTipo(JsonNode type) {
        if (type.isTextual()) return type.asText("");
        if (type.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode t : type) {
                if (t.isTextual()) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(t.asText());
                }
            }
            return sb.toString();
        }
        return "";
    }

    private String leerMarca(JsonNode brand) {
        if (brand == null || brand.isMissingNode() || brand.isNull()) return "";
        if (brand.isArray()) {
            for (JsonNode b : brand) {
                String n = textoMarca(b);
                if (!n.isBlank()) return n;
            }
            return "";
        }
        return textoMarca(brand);
    }

    private String textoMarca(JsonNode brand) {
        if (brand == null || brand.isMissingNode() || brand.isNull()) return "";
        if (brand.isObject()) return brand.path("name").asText("").trim();
        if (brand.isTextual()) return brand.asText("").trim();
        return "";
    }
}
