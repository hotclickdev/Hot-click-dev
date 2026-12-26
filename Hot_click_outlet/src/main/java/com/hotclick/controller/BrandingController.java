package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.TenantContext;
import com.hotclick.service.FeatureFlagService;
import com.hotclick.service.contacto.ContactoPublicoService;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api")
public class BrandingController {

    @Autowired(required = false) private com.hotclick.service.moderacion.ImagenUrlPermitida urlPermitida;

    private String imagenValida(String url, String actual) {
        return urlPermitida == null ? url : urlPermitida.validar(url, actual);
    }

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private FeatureFlagService flagService;
    @Autowired private ContactoPublicoService contactoPublico;

    /** Branding público por slug: igual para todos, TTL corto; se invalida al guardar el branding. */
    private final com.github.benmanes.caffeine.cache.Cache<String, Map<String, Object>> brandingCache =
        com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .expireAfterWrite(RespuestaPublicaCacheable.TTL)
            .maximumSize(500)
            .build();

    // ── Public — no auth — used by storefront to fetch tenant branding ────────
    /**
     * Branding del negocio de ?slug=. Sin slug responde el de la plataforma, nunca el de un negocio:
     * el sitio principal lo aplica a todas sus páginas (acento, fuente y favicon).
     */
    @GetMapping("/public/branding")
    public ResponseEntity<?> publicBranding(@RequestParam(required = false) String slug,
                                            org.springframework.web.context.request.WebRequest request) {
        String clave = slug == null || slug.isBlank() ? "" : slug;
        Map<String, Object> result = brandingCache.getIfPresent(clave);
        if (result == null) {
            Optional<Empresa> opt = !clave.isEmpty()
                ? empresaRepository.findBySlug(slug)
                : Optional.of(empresaPlataforma());

            if (opt.isEmpty()) return ResponseEntity.notFound().build(); // los 404 no se guardan en cache
            Empresa e = opt.get();
            result = new java.util.LinkedHashMap<>(toBrandingMap(e));
            // Contacto directo del vendedor solo con plan PYME o NEGOCIO_PLUS (ContactoPublicoPolicy).
            boolean contacto = contactoPublico.permiteContacto(e.getId());
            if (!contacto) {
                result.put("whatsapp", null);
                // Texto libre público sin teléfonos, correos, @usuarios ni enlaces externos.
                ContactoTextoPublico.ocultarEnMapa(result, java.util.List.of("tagline", "footerTexto", "descripcion"));
            }
            result.put("contactoDirecto", contacto);
            result.put("chatActivo",    flagService.isEnabled("chat_publico",       e.getId()));
            result.put("copilotActivo", flagService.isEnabled("copilot_emprendedor", e.getId()));
            brandingCache.put(clave, result);
        }
        return RespuestaPublicaCacheable.responder(request, result);
    }

    // ── Admin — get current empresa branding ──────────────────────────────────
    @GetMapping("/admin/branding")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getBranding() {
        Long empresaId = empresaDelContexto();
        return empresaRepository.findById(empresaId)
            .map(e -> ResponseEntity.ok(toBrandingMap(e)))
            .orElse(ResponseEntity.notFound().build());
    }

    // ── Admin — update branding ────────────────────────────────────────────────
    @PutMapping("/admin/branding")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateBranding(@RequestBody Map<String, Object> body) {
        Long empresaId = empresaDelContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
            .orElse(null);
        if (empresa == null) return ResponseEntity.notFound().build();

        apply(empresa, body);
        empresaRepository.save(empresa);
        brandingCache.invalidateAll();
        return ResponseEntity.ok(toBrandingMap(empresa));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Empresa de la plataforma si está activa; si no, una en memoria con los colores por defecto de HotClick. */
    private Empresa empresaPlataforma() {
        return empresaRepository.findById(com.hotclick.utils.Constants.EMPRESA_PLATAFORMA_ID)
            .filter(e -> "ACTIVO".equals(e.getEstadoEmpresa()))
            .orElseGet(BrandingController::marcaHotClick);
    }

    private static Empresa marcaHotClick() {
        Empresa e = new Empresa();
        e.setSlug(com.hotclick.service.catalogo.MarketplaceCatalogo.SLUG);
        e.setNombreComercial("HotClick");
        return e;
    }

    /** Negocio de la sesión; el ADMIN de plataforma sin «ver como el negocio» no tiene: 403 EMPRESA_REQUERIDA, no 500. */
    private static Long empresaDelContexto() {
        Long empresaId = TenantContext.get();
        if (empresaId == null) throw new com.hotclick.exception.EmpresaRequeridaException();
        return empresaId;
    }

    private void apply(Empresa e, Map<String, Object> b) {
        for (String clave : new String[] {"colorPrimario", "colorSecundario", "colorAcento"}) {
            if (b.containsKey(clave)) com.hotclick.utils.ColorMarca.validar(str(b, clave));
        }
        if (b.containsKey("colorPrimario"))   e.setColorPrimario(com.hotclick.utils.ColorMarca.validar(str(b, "colorPrimario")));
        if (b.containsKey("colorSecundario")) e.setColorSecundario(com.hotclick.utils.ColorMarca.validar(str(b, "colorSecundario")));
        if (b.containsKey("colorAcento"))     e.setColorAcento(com.hotclick.utils.ColorMarca.validar(str(b, "colorAcento")));
        if (b.containsKey("tagline"))         e.setTagline(str(b, "tagline"));
        if (b.containsKey("footerTexto"))     e.setFooterTexto(str(b, "footerTexto"));
        if (b.containsKey("fontFamilia"))     e.setFontFamilia(str(b, "fontFamilia"));
        if (b.containsKey("faviconUrl"))      e.setFaviconUrl(imagenValida(str(b, "faviconUrl"), e.getFaviconUrl()));
        if (b.containsKey("ogImagenUrl"))     e.setOgImagenUrl(imagenValida(str(b, "ogImagenUrl"), e.getOgImagenUrl()));
        if (b.containsKey("dominioCustom"))   e.setDominioCustom(str(b, "dominioCustom"));
        if (b.containsKey("logoUrl"))         e.setLogoUrl(imagenValida(str(b, "logoUrl"), e.getLogoUrl()));
        if (b.containsKey("nombreComercial")) e.setNombreComercial(str(b, "nombreComercial"));
        if (b.containsKey("descripcion"))     e.setDescripcion(str(b, "descripcion"));
    }

    private String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v != null ? v.toString().trim() : null;
    }

    static Map<String, Object> toBrandingMap(Empresa e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("empresaId",       e.getId());
        m.put("slug",            e.getSlug());
        m.put("nombreComercial", e.getNombreComercial() != null ? e.getNombreComercial() : e.getNombreEmpresa());
        m.put("logoUrl",         e.getLogoUrl());
        m.put("faviconUrl",      e.getFaviconUrl());
        m.put("ogImagenUrl",     e.getOgImagenUrl());
        m.put("colorPrimario",   e.getColorPrimario());
        m.put("colorSecundario", e.getColorSecundario());
        m.put("colorAcento",     e.getColorAcento());
        m.put("fontFamilia",     e.getFontFamilia());
        m.put("tagline",         e.getTagline());
        m.put("footerTexto",     e.getFooterTexto());
        m.put("dominioCustom",   e.getDominioCustom());
        m.put("descripcion",     e.getDescripcion());
        m.put("whatsapp",        e.getNumeroWhatsapp());
        return m;
    }
}
