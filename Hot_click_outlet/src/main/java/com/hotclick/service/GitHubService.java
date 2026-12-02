package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * Acceso de SOLO LECTURA al repo (hallazgo 1, auditoría 2026-12-01): se quitaron crear rama, actualizar
 * archivo y abrir PR para que ningún evento externo pueda terminar en código en el repo.
 */
@Service
public class GitHubService {

    private static final Logger log = LoggerFactory.getLogger(GitHubService.class);
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Value("${github.token:}")
    private String token;

    @Value("${github.repo:hotclickdev/Hot-click-dev}")
    private String repo;

    @Autowired
    private ObjectMapper objectMapper;

    /** Obtiene el contenido de un archivo del repo (decodificado de base64). */
    public String obtenerArchivo(String filePath) throws Exception {
        String url = "https://api.github.com/repos/" + repo + "/contents/" + filePath;
        HttpRequest req = buildGet(url);
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            log.warn("GitHub: archivo no encontrado {} — status={}", filePath, res.statusCode());
            return null;
        }
        JsonNode node = objectMapper.readTree(res.body());
        String encoded = node.path("content").asText("").replace("\n", "");
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private HttpRequest buildGet(String url) {
        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .GET()
                .build();
    }
}
