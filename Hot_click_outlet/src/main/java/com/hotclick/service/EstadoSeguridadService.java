package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Lo que el panel de seguridad muestra del respaldo y de las dependencias. Solo lee:
 * <ul>
 *   <li>las marcas de hora que deja {@code scripts/backup/respaldo-drive.sh} en una carpeta montada de solo lectura;</li>
 *   <li>el resultado de la última revisión de dependencias de la rama principal en GitHub (repositorio público, sin
 *       token), guardado en memoria para no gastar la cuota anónima.</li>
 * </ul>
 * Si algo no está disponible se informa «sin dato»; nunca se presenta como correcto.
 */
@Service
public class EstadoSeguridadService {

    private static final Logger log = LoggerFactory.getLogger(EstadoSeguridadService.class);

    /** El respaldo corre una vez al día; con dos horas de margen. */
    static final Duration VENTANA_RESPALDO = Duration.ofHours(26);
    /** La revisión corre al menos cada lunes; con un día de margen. */
    static final Duration VENTANA_DEPENDENCIAS = Duration.ofDays(8);
    private static final Duration CACHE_OK = Duration.ofHours(1);
    private static final Duration CACHE_FALLO = Duration.ofMinutes(10);
    private static final Pattern REPO_VALIDO = Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");

    public record Respaldo(String estado, String ultimoOk, String ultimoFallo) {}

    public record Dependencias(String estado, String fecha, String url) {}

    static final Dependencias SIN_DATO = new Dependencias("SIN_DATO", null, null);

    private final Path carpeta;
    private final String repo;
    private final ObjectMapper mapper;

    private Dependencias enCache;
    private Instant venceCache = Instant.EPOCH;

    public EstadoSeguridadService(@Value("${hotclick.estado.dir:/var/hotclick-estado}") String carpeta,
                                  @Value("${hotclick.seguridad.repo:hotclickdev/Hot-click-dev}") String repo,
                                  ObjectMapper mapper) {
        this.carpeta = Path.of(carpeta);
        this.repo = repo;
        this.mapper = mapper;
    }

    /** AL_DIA, ATRASADO, FALLO o SIN_DATO. */
    public Respaldo respaldo() {
        Instant ok = leerMarca("respaldo-ok");
        Instant fallo = leerMarca("respaldo-fallo");
        String estado;
        if (fallo != null && (ok == null || fallo.isAfter(ok))) {
            estado = "FALLO";
        } else if (ok == null) {
            estado = "SIN_DATO";
        } else {
            estado = ok.isBefore(Instant.now().minus(VENTANA_RESPALDO)) ? "ATRASADO" : "AL_DIA";
        }
        return new Respaldo(estado, texto(ok), texto(fallo));
    }

    public synchronized Dependencias dependencias() {
        if (enCache != null && Instant.now().isBefore(venceCache)) return enCache;
        enCache = consultar();
        venceCache = Instant.now().plus(SIN_DATO.equals(enCache) ? CACHE_FALLO : CACHE_OK);
        return enCache;
    }

    private Dependencias consultar() {
        if (repo == null || !REPO_VALIDO.matcher(repo).matches()) return SIN_DATO;
        URI url = URI.create("https://api.github.com/repos/" + repo
            + "/actions/workflows/deps-vuln.yml/runs?branch=master&status=completed&per_page=20");
        HttpRequest peticion = HttpRequest.newBuilder(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "hotclick-panel")
            .timeout(Duration.ofSeconds(5))
            .build();
        try (HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            HttpResponse<String> respuesta = cliente.send(peticion, HttpResponse.BodyHandlers.ofString());
            return respuesta.statusCode() == 200 ? interpretar(respuesta.body()) : SIN_DATO;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SIN_DATO;
        } catch (IOException e) {
            log.warn("No se pudo consultar la revisión de dependencias: {}", e.getMessage());
            return SIN_DATO;
        }
    }

    /**
     * OK si la última revisión pasó, REVISAR si falló (hallazgo grave o revisión incompleta) y ATRASADO si pasó
     * hace más de {@link #VENTANA_DEPENDENCIAS}.
     */
    Dependencias interpretar(String json) {
        try {
            JsonNode corrida = corridaPropia(mapper.readTree(json).path("workflow_runs"));
            String conclusion = corrida.path("conclusion").asText("");
            String fecha = corrida.path("updated_at").asText("");
            String estado = switch (conclusion) {
                case "success" -> Instant.parse(fecha).isBefore(Instant.now().minus(VENTANA_DEPENDENCIAS))
                    ? "ATRASADO" : "OK";
                case "failure" -> "REVISAR";
                default -> null;
            };
            if (estado == null) return SIN_DATO;
            String enlace = corrida.path("html_url").asText("");
            return new Dependencias(estado, fecha.isEmpty() ? null : fecha,
                enlace.startsWith("https://github.com/") ? enlace : null);
        } catch (IOException | DateTimeParseException e) {
            return SIN_DATO;
        }
    }

    /**
     * El filtro {@code branch} de GitHub mira el nombre de la rama de origen: una corrida de un pull request
     * desde otro repositorio también puede llamarse master. Esas no cuentan.
     */
    private JsonNode corridaPropia(JsonNode corridas) {
        for (JsonNode corrida : corridas) {
            if (!"pull_request".equals(corrida.path("event").asText(""))
                && repo.equalsIgnoreCase(corrida.path("head_repository").path("full_name").asText(""))) {
                return corrida;
            }
        }
        return mapper.missingNode();
    }

    private Instant leerMarca(String nombre) {
        Path archivo = carpeta.resolve(nombre);
        if (!Files.isReadable(archivo)) return null;
        try {
            return Instant.parse(Files.readString(archivo).trim());
        } catch (IOException | DateTimeParseException e) {
            log.warn("Marca de respaldo ilegible ({}): {}", nombre, e.getMessage());
            return null;
        }
    }

    private static String texto(Instant instante) {
        return instante == null ? null : instante.toString();
    }
}
