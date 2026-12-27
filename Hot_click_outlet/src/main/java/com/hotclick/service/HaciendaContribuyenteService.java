package com.hotclick.service;

import com.hotclick.repository.EmpresaRepository;
import com.hotclick.utils.CedulaCr;
import com.hotclick.utils.Constants;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Verifica contribuyentes en la API pública de Hacienda CR.
 *
 * GET https://api.hacienda.go.cr/fe/ae?identificacion={cedula}
 * No requiere autenticación. Retorna: nombre, tipoIdentificacion, situacion.estado, regimen.
 */
@Service
public class HaciendaContribuyenteService {

    private static final Logger log = LoggerFactory.getLogger(HaciendaContribuyenteService.class);
    private static final String API_URL = "https://api.hacienda.go.cr/fe/ae?identificacion={cedula}";

    public record ContribuyenteDTO(
        String cedula,
        String nombre,
        String tipoIdentificacion,
        String estadoInscripcion,
        String regimen,
        boolean inscrito,
        java.util.List<String> actividades
    ) {
        /** Forma anterior (sin actividades): se conserva para quien ya construye el DTO con 6 datos. */
        public ContribuyenteDTO(String cedula, String nombre, String tipoIdentificacion, String estadoInscripcion,
                                String regimen, boolean inscrito) {
            this(cedula, nombre, tipoIdentificacion, estadoInscripcion, regimen, inscrito, java.util.List.of());
        }
    }

    /** Hacienda pide guardar el resultado (el estado del contribuyente no cambia en tiempo real) y bloquea la IP si se abusa. */
    static final java.time.Duration TTL_CACHE = java.time.Duration.ofMinutes(10);
    /** Tras un 429 no se vuelve a llamar a Hacienda durante este tiempo: la IP del servidor es compartida por todos los negocios. */
    static final java.time.Duration ENFRIAMIENTO_429 = java.time.Duration.ofSeconds(90);

    private final com.github.benmanes.caffeine.cache.Cache<String, ContribuyenteDTO> cache =
        com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(TTL_CACHE).build();
    private volatile long sinLlamarHastaMs = 0L;

    private final RestTemplate restTemplate;
    private final EmpresaRepository empresaRepository;

    public HaciendaContribuyenteService(RestTemplate restTemplate, EmpresaRepository empresaRepository) {
        this.restTemplate    = restTemplate;
        this.empresaRepository = empresaRepository;
    }

    @CircuitBreaker(name = "hacienda-contribuyente", fallbackMethod = "fallbackConsulta")
    @Retry(name = "hacienda-contribuyente")
    public ContribuyenteDTO consultar(String cedula) {
        String identificacion = CedulaCr.requireValida(cedula);
        ContribuyenteDTO guardado = cache.getIfPresent(identificacion);
        if (guardado != null) return guardado;
        if (System.currentTimeMillis() < sinLlamarHastaMs) return noDisponible(identificacion);
        log.info("Consultando contribuyente Hacienda");
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> resp = restTemplate.getForObject(API_URL, Map.class, identificacion);
            ContribuyenteDTO dto = resp == null ? noEncontrado(identificacion) : parsear(identificacion, resp);
            cache.put(identificacion, dto);
            return dto;
        } catch (HttpClientErrorException.NotFound e) {
            ContribuyenteDTO dto = noEncontrado(identificacion);
            cache.put(identificacion, dto);
            return dto;
        } catch (HttpClientErrorException.TooManyRequests e) {
            // Sin reintento: el aviso es de Hacienda y reintentar prolonga el bloqueo de la IP. La Caja sigue sin esta consulta.
            sinLlamarHastaMs = System.currentTimeMillis() + ENFRIAMIENTO_429.toMillis();
            log.warn("Hacienda contribuyente: límite de consultas (429); se pausan las consultas {} s", ENFRIAMIENTO_429.toSeconds());
            return noDisponible(identificacion);
        }
    }

    @Transactional
    public ContribuyenteDTO verificarYGuardar(Long empresaId, String cedula) {
        ContribuyenteDTO dto = consultar(cedula);
        if (empresaId == null) return dto;
        empresaRepository.findById(empresaId).ifPresent(empresa -> {
            empresa.setCedulaJuridica(cedula);
            empresa.setInscritoHacienda(dto.inscrito());
            empresa.setRegimenTributario(dto.regimen());
            empresa.setNombreHacienda(dto.nombre());
            empresa.setFechaVerificacionHacienda(LocalDateTime.now(Constants.ZONA_CR));
            empresaRepository.save(empresa);
        });
        return dto;
    }

    @SuppressWarnings("unchecked")
    private ContribuyenteDTO parsear(String cedula, Map<String, Object> resp) {
        String nombre = (String) resp.getOrDefault("nombre", "");

        // tipoIdentificacion puede ser objeto o string
        Object tipoObj = resp.get("tipoIdentificacion");
        String tipo = "";
        if (tipoObj instanceof Map) {
            tipo = (String) ((Map<String, Object>) tipoObj).getOrDefault("tipo", "");
        } else if (tipoObj instanceof String) {
            tipo = (String) tipoObj;
        }

        // situacion.estado — INSCRITO | DESINSCRITO | NO_INSCRITO
        String estado = "";
        Object situacionObj = resp.get("situacion");
        if (situacionObj instanceof Map) {
            estado = (String) ((Map<String, Object>) situacionObj).getOrDefault("estado", "");
        }

        // regimen.descripcion
        String regimen = "";
        Object regimenObj = resp.get("regimen");
        if (regimenObj instanceof Map) {
            regimen = (String) ((Map<String, Object>) regimenObj).getOrDefault("descripcion", "");
        }

        // actividades: lista de { codigo, descripcion, estado }; solo se guarda "codigo descripcion" (máx. 10).
        java.util.List<String> actividades = new java.util.ArrayList<>();
        if (resp.get("actividades") instanceof java.util.List<?> lista) {
            for (Object o : lista) {
                if (actividades.size() >= 10) break;
                if (o instanceof Map<?, ?> a) {
                    String texto = (String.valueOf(a.get("codigo") == null ? "" : a.get("codigo")) + " "
                        + String.valueOf(a.get("descripcion") == null ? "" : a.get("descripcion"))).trim();
                    if (!texto.isEmpty()) actividades.add(texto);
                }
            }
        }

        boolean inscrito = "INSCRITO".equalsIgnoreCase(estado);
        return new ContribuyenteDTO(cedula, nombre, tipo, estado, regimen, inscrito, actividades);
    }

    private ContribuyenteDTO noDisponible(String cedula) {
        return new ContribuyenteDTO(cedula, null, null, "SERVICIO_NO_DISPONIBLE", null, false);
    }

    private ContribuyenteDTO noEncontrado(String cedula) {
        return new ContribuyenteDTO(cedula, null, null, "NO_ENCONTRADO", null, false);
    }

    @SuppressWarnings("unused")
    private ContribuyenteDTO fallbackConsulta(String cedula, Throwable ex) {
        log.warn("Fallback Hacienda contribuyente: {}", com.hotclick.service.hacienda.HaciendaLogSanitizer.error(ex));
        return new ContribuyenteDTO(cedula, null, null, "SERVICIO_NO_DISPONIBLE", null, false);
    }
}
