package com.hotclick.service.analytics;

import com.hotclick.model.AdsInsightDiario;
import com.hotclick.repository.AdsInsightDiarioRepository;
import com.hotclick.utils.Constants;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Sincroniza insights diarios desde Meta Marketing API (si hay token + ad account).
 * Sin credenciales no hace nada — el gasto manual sigue siendo la fuente de ROAS.
 *
 * <p>NO es @Transactional: la llamada HTTP ocurre sin transacción activa (no retiene una
 * conexión de la BD mientras Meta responde) y el guardado del día es una transacción
 * corta (TransactionTemplate): o se guardan todas las filas o ninguna.
 */
@Service
public class MetaAdsInsightsSyncService {

    private static final Logger log = LoggerFactory.getLogger(MetaAdsInsightsSyncService.class);

    private final RestTemplate restTemplate;
    private final AdsInsightDiarioRepository insightRepo;
    private final AdsMetricasService adsMetricasService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;
    private final String accessToken;
    private final String adAccountId;
    private final boolean enabled;

    public MetaAdsInsightsSyncService(
            RestTemplate restTemplate,
            AdsInsightDiarioRepository insightRepo,
            AdsMetricasService adsMetricasService,
            ObjectMapper objectMapper,
            PlatformTransactionManager txManager,
            @Value("${meta.capi-access-token:}") String accessToken,
            @Value("${meta.ad-account-id:}") String adAccountId) {
        this.restTemplate = restTemplate;
        this.insightRepo = insightRepo;
        this.adsMetricasService = adsMetricasService;
        this.objectMapper = objectMapper;
        this.tx = new TransactionTemplate(txManager);
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.adAccountId = normalizeAccount(adAccountId);
        this.enabled = !this.accessToken.isBlank() && !this.adAccountId.isBlank();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int syncAyer() {
        if (!enabled) {
            log.debug("[meta-insights] sync omitido: sin META_AD_ACCOUNT_ID / token");
            return 0;
        }
        LocalDate ayer = LocalDate.now(Constants.ZONA_CR).minusDays(1);
        return syncFecha(ayer);
    }

    public int syncFecha(LocalDate fecha) {
        if (!enabled) return 0;
        try {
            URI url = UriComponentsBuilder
                .fromUriString("https://graph.facebook.com/v21.0/" + adAccountId + "/insights")
                .queryParam("level", "ad")
                .queryParam("fields", "campaign_name,ad_id,ad_name,spend,impressions,clicks,frequency,ctr")
                .queryParam("time_range", "{\"since\":\"" + fecha + "\",\"until\":\"" + fecha + "\"}")
                .queryParam("access_token", accessToken)
                .build()
                .encode()
                .toUri();

            ResponseEntity<String> resp = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            JsonNode data = root.path("data");
            if (!data.isArray()) return 0;

            List<FilaInsight> filas = new ArrayList<>();
            for (Iterator<JsonNode> it = data.elements(); it.hasNext();) {
                JsonNode row = it.next();
                String campana = text(row, "campaign_name", "sin_campana");
                String anuncioId = text(row, "ad_id", "unknown");
                String anuncioNombre = text(row, "ad_name", anuncioId);
                int gastoCrc = (int) Math.round(row.path("spend").asDouble(0));
                long impresiones = row.path("impressions").asLong(0);
                long clics = row.path("clicks").asLong(0);
                filas.add(new FilaInsight(campana, anuncioId, anuncioNombre, gastoCrc,
                    impresiones, clics, decimal(row, "frequency"), decimal(row, "ctr")));
            }

            Integer n = tx.execute(status -> {
                for (FilaInsight f : filas) {
                    upsertInsight(fecha, f);
                    adsMetricasService.upsertGasto(null, fecha, "meta", f.campana(), f.gastoCrc(), "sync Meta", "meta_api");
                }
                return filas.size();
            });
            log.info("[meta-insights] sync {} filas fecha={}", n, fecha);
            return n == null ? 0 : n;
        } catch (Exception e) {
            log.warn("[meta-insights] sync falló: clase={} estado={}", e.getClass().getSimpleName(), estadoHttp(e));
            return 0;
        }
    }

    private void upsertInsight(LocalDate fecha, FilaInsight f) {
        AdsInsightDiario i = insightRepo
            .findPlataforma(fecha, "meta", f.campana(), f.anuncioId())
            .orElseGet(AdsInsightDiario::new);
        if (i.getId() == null) {
            i.setFecha(fecha);
            i.setCanal("meta");
            i.setCampana(f.campana());
            i.setAnuncioId(f.anuncioId());
            i.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        }
        i.setAnuncioNombre(f.anuncioNombre());
        i.setGastoCrc(f.gastoCrc());
        i.setImpresiones(f.impresiones());
        i.setClics(f.clics());
        i.setFrecuencia(f.frecuencia());
        i.setCtr(f.ctr());
        insightRepo.save(i);
    }

    private static String estadoHttp(Exception e) {
        return e instanceof RestClientResponseException rce
            ? String.valueOf(rce.getStatusCode().value())
            : "-";
    }

    private record FilaInsight(String campana, String anuncioId, String anuncioNombre,
                               int gastoCrc, long impresiones, long clics,
                               BigDecimal frecuencia, BigDecimal ctr) {
    }

    private static String normalizeAccount(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim();
        return t.startsWith("act_") ? t : "act_" + t;
    }

    private static String text(JsonNode row, String field, String fallback) {
        String v = row.path(field).asText(null);
        return v == null || v.isBlank() ? fallback : v;
    }

    private static BigDecimal decimal(JsonNode row, String field) {
        if (!row.has(field) || row.path(field).isNull()) return null;
        try {
            return new BigDecimal(row.path(field).asText("0"));
        } catch (Exception e) {
            return null;
        }
    }
}
