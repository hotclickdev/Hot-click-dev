package com.hotclick.service.extraccion;

import com.hotclick.service.ExtraccionService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtraccionJsonLdDetalleExtractorTest {

    private final ExtraccionJsonLdDetalleExtractor extractor = new ExtraccionJsonLdDetalleExtractor();

    private ExtraccionService.DetallesProducto extraer(String html) {
        Document doc = Jsoup.parse(html);
        ExtraccionService.DetallesProducto d = new ExtraccionService.DetallesProducto();
        extractor.extraerDeJsonLD(doc, d);
        return d;
    }

    @Test
    void typeEnTexto() {
        String html = "<html><head><script type=\"application/ld+json\">"
            + "{\"@type\":\"Product\",\"name\":\"Cafeta\",\"brand\":{\"name\":\"CafeCo\"},"
            + "\"additionalProperty\":[{\"name\":\"Peso\",\"value\":\"500g\"}]}"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("Cafeta", d.nombre);
        assertEquals("CafeCo", d.marca);
        assertTrue(d.especificaciones.contains("Peso: 500g"));
    }

    @Test
    void typeEnListaConPrefijoSchema() {
        String html = "<html><head><script type=\"application/ld+json\">"
            + "{\"@type\":[\"https://schema.org/Product\",\"Thing\"],\"name\":\"Mesa\",\"brand\":\"Maderas\"}"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("Mesa", d.nombre);
        assertEquals("Maderas", d.marca);
    }

    @Test
    void graphEnRaiz() {
        String html = "<html><head><script type=\"application/ld+json\">"
            + "{\"@context\":\"https://schema.org\",\"@graph\":["
            + "{\"@type\":\"Product\",\"name\":\"Silla\",\"brand\":[{\"name\":\"AsientosCR\"}]}]}"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("Silla", d.nombre);
        assertEquals("AsientosCR", d.marca);
    }

    @Test
    void graphDentroDeLista() {
        String html = "<html><head><script type=\"application/ld+json\">"
            + "[{\"@type\":\"WebPage\"},{\"@graph\":["
            + "{\"@type\":\"Product\",\"name\":\"Lampara\",\"brand\":{\"name\":\"Luces\"}}]}]"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("Lampara", d.nombre);
        assertEquals("Luces", d.marca);
    }

    @Test
    void brandEnTextoObjetoYLista() {
        String texto = "{\"@type\":\"Product\",\"name\":\"A\",\"brand\":\"MarcaA\"}";
        ExtraccionService.DetallesProducto d1 = extraer("<script type=\"application/ld+json\">" + texto + "</script>");
        assertEquals("MarcaA", d1.marca);

        String objeto = "{\"@type\":\"Product\",\"name\":\"B\",\"brand\":{\"name\":\"MarcaB\"}}";
        ExtraccionService.DetallesProducto d2 = extraer("<script type=\"application/ld+json\">" + objeto + "</script>");
        assertEquals("MarcaB", d2.marca);

        String lista = "{\"@type\":\"Product\",\"name\":\"C\",\"brand\":[{\"name\":\"MarcaB\"},{\"name\":\"MarcaC\"}]}";
        ExtraccionService.DetallesProducto d3 = extraer("<script type=\"application/ld+json\">" + lista + "</script>");
        assertEquals("MarcaB", d3.marca);
    }

    @Test
    void unaSolaCaracteristica() {
        String html = "{\"@type\":\"Product\",\"name\":\"D\",\"additionalProperty\":{\"name\":\"Color\",\"value\":\"Rojo\"}}";
        ExtraccionService.DetallesProducto d = extraer("<script type=\"application/ld+json\">" + html + "</script>");
        assertTrue(d.especificaciones.contains("Color: Rojo"));
    }

    @Test
    void howToConUnSoloPasoObjeto() {
        String html = "{\"@type\":\"HowTo\",\"step\":{\"type\":\"HowToStep\",\"text\":\"Lavar antes de usar\"}}";
        ExtraccionService.DetallesProducto d = extraer("<script type=\"application/ld+json\">" + html + "</script>");
        assertEquals("Lavar antes de usar", d.comoUsar);
    }

    @Test
    void howToPasoComoTexto() {
        String html = "{\"@type\":\"HowTo\",\"step\":\"Secar al aire\"}";
        ExtraccionService.DetallesProducto d = extraer("<script type=\"application/ld+json\">" + html + "</script>");
        assertEquals("Secar al aire", d.comoUsar);
    }

    @Test
    void bloqueRotoNoImpideElBueno() {
        String html = "<html><head>"
            + "<script type=\"application/ld+json\">{no valido</script>"
            + "<script type=\"application/ld+json\">"
            + "{\"@type\":\"Product\",\"name\":\"E\",\"brand\":\"MarcaE\"}"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("E", d.nombre);
        assertEquals("MarcaE", d.marca);
    }

    @Test
    void howToPasoObjetoConName() {
        String html = "{\"@type\":\"HowTo\",\"step\":{\"type\":\"HowToStep\",\"name\":\"Hervir el agua\"}}";
        ExtraccionService.DetallesProducto d = extraer("<script type=\"application/ld+json\">" + html + "</script>");
        assertEquals("Hervir el agua", d.comoUsar);
    }

    @Test
    void anidadoMasAllaDelTopeSeIgnora() {
        StringBuilder sb = new StringBuilder("{\"@context\":\"https://schema.org\",\"@graph\":");
        int niveles = 7;
        for (int i = 0; i < niveles; i++) sb.append("{\"@graph\":");
        sb.append("{\"@type\":\"Product\",\"name\":\"Profundo\"}");
        for (int i = 0; i < niveles; i++) sb.append("}");
        sb.append("}");
        String html = "<script type=\"application/ld+json\">" + sb + "</script>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertNull(d.nombre);
    }

    @Test
    void anidadoDentroDelTopeSeLee() {
        StringBuilder sb = new StringBuilder("{\"@context\":\"https://schema.org\",\"@graph\":");
        int niveles = 4;
        for (int i = 0; i < niveles; i++) sb.append("{\"@graph\":");
        sb.append("{\"@type\":\"Product\",\"name\":\"Cerca\"}");
        for (int i = 0; i < niveles; i++) sb.append("}");
        sb.append("}");
        String html = "<script type=\"application/ld+json\">" + sb + "</script>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("Cerca", d.nombre);
    }

    @Test
    void descripcionMinimaYNoPisarDatos() {
        String html = "<html><head>"
            + "<script type=\"application/ld+json\">"
            + "{\"@type\":\"Product\",\"name\":\"F\",\"description\":\"corta\"}"
            + "</script>"
            + "<script type=\"application/ld+json\">"
            + "{\"@type\":\"Product\",\"name\":\"F2\",\"description\":\"Descripcion larga suficiente para ser aceptada\"}"
            + "</script></head></html>";
        ExtraccionService.DetallesProducto d = extraer(html);
        assertEquals("F", d.nombre);
        assertEquals("Descripcion larga suficiente para ser aceptada", d.descripcionCorta);
    }
}
