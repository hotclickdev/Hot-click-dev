package com.hotclick.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Validates critical security configuration at startup.
 *
 * In production (APP_URL starts with https:// and not localhost):
 *   - JWT_SECRET must be present and ≥ 64 chars
 *   - TOTP_ENCRYPTION_KEY must be set (otherwise TOTP secrets stored plaintext)
 *   - Logs CRITICAL for each missing setting (does NOT stop boot — avoids outage
 *     on first deploy before ops sets all vars)
 *
 * In development (localhost / http://):
 *   - Logs WARNINGs only.
 */
@Component
public class ProductionConfigValidator implements ApplicationListener<ApplicationStartedEvent> {

    private static final Logger log = LoggerFactory.getLogger(ProductionConfigValidator.class);

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${totp.encryption.key:}")
    private String totpEncryptionKey;

    @Value("${app.url:http://localhost:3000}")
    private String appUrl;

    @Value("${cors.allowed.origins:http://localhost:3000}")
    private String corsOrigins;

    @Value("${aws.s3.bucket:}")
    private String s3Bucket;

    @Value("${aws.s3.endpoint:}")
    private String s3Endpoint;

    @Value("${aws.s3.private-bucket:}")
    private String s3PrivateBucket;

    /**
     * Con endpoint S3-compatible (OCI) la lectura pública es por bucket: los objetos privados
     * (.p12, D-105, comprobantes SINPE) necesitan un bucket propio y distinto del general.
     * Devuelve el problema o null si la configuración es segura.
     */
    static String problemaBucketPrivado(String endpoint, String bucket, String privado) {
        if (endpoint == null || endpoint.isBlank()) return null;
        if (privado == null || privado.isBlank()) {
            return "AWS_S3_ENDPOINT definido sin AWS_S3_PRIVATE_BUCKET: certificados, D-105 y comprobantes SINPE no se pueden guardar (fail-closed)";
        }
        if (privado.trim().equals(bucket == null ? null : bucket.trim())) {
            return "AWS_S3_PRIVATE_BUCKET es igual a AWS_S3_BUCKET: los objetos privados quedarían en el bucket público";
        }
        return null;
    }

    @Override
    public void onApplicationEvent(@NonNull ApplicationStartedEvent event) {
        boolean isProduction = appUrl != null
            && appUrl.startsWith("https://")
            && !appUrl.contains("localhost");

        List<String> criticals = new ArrayList<>();
        List<String> warnings  = new ArrayList<>();

        // ── JWT secret strength ───────────────────────────────────────────────
        if (jwtSecret == null || jwtSecret.isBlank()) {
            criticals.add("JWT_SECRET env var is not set — JWT signing key is missing");
        } else if (jwtSecret.length() < 64) {
            String msg = "JWT_SECRET is only " + jwtSecret.length() +
                " chars — minimum 64 chars (512 bits) recommended for HS256";
            if (isProduction) criticals.add(msg);
            else              warnings.add(msg);
        }

        // ── TOTP encryption key ───────────────────────────────────────────────
        if (totpEncryptionKey == null || totpEncryptionKey.isBlank()) {
            String msg = "TOTP_ENCRYPTION_KEY is not set — TOTP secrets are stored in plaintext. " +
                "Generate with: openssl rand -hex 32";
            if (isProduction) criticals.add(msg);
            else              warnings.add(msg);
        } else if (totpEncryptionKey.length() != 64) {
            criticals.add("TOTP_ENCRYPTION_KEY must be exactly 64 hex characters (32 bytes for AES-256-GCM)");
        }

        // ── CORS sanity in production ─────────────────────────────────────────
        if (isProduction && corsOrigins != null && corsOrigins.contains("localhost")) {
            warnings.add("CORS_ALLOWED_ORIGINS contains 'localhost' in a production environment: " + corsOrigins);
        }

        // ── AWS Rekognition (moderación de imágenes) ──────────────────────────
        if (isProduction && (s3Bucket == null || s3Bucket.isBlank())) {
            criticals.add("AWS_S3_BUCKET no configurado — moderación de imágenes con Rekognition no funcionará");
        } else if (isProduction) {
            try {
                software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider provider =
                    software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider.create();
                provider.resolveCredentials();
                log.info("[SECURITY CONFIG] Instance Profile IAM credentials disponibles para Rekognition.");
            } catch (Exception e) {
                if (s3Endpoint != null && !s3Endpoint.isBlank()) {
                    warnings.add("Almacenamiento fuera de AWS (AWS_S3_ENDPOINT definido) y sin IAM Instance Profile: " +
                        "la moderación de imágenes con Rekognition quedará fail-open (las imágenes pasan sin moderar).");
                } else {
                    criticals.add("IAM Instance Profile no disponible — AWS Rekognition (moderación de imágenes) no funcionará. " +
                        "Verificar que la instancia EC2 tenga hotclick-ec2-role asignado y que incluya rekognition:DetectModerationLabels");
                }
            }
        }

        // ── Bucket privado (OCI) ──────────────────────────────────────────────
        String bucketPrivado = problemaBucketPrivado(s3Endpoint, s3Bucket, s3PrivateBucket);
        if (bucketPrivado != null) {
            if (isProduction) criticals.add(bucketPrivado);
            else              warnings.add(bucketPrivado);
        }

        // ── Log results ───────────────────────────────────────────────────────
        if (criticals.isEmpty() && warnings.isEmpty()) {
            log.info("[SECURITY CONFIG] All critical security settings are properly configured. env={}",
                isProduction ? "PRODUCTION" : "DEVELOPMENT");
            return;
        }

        for (String w : warnings) {
            log.warn("[SECURITY CONFIG] WARNING: {}", w);
        }
        for (String c : criticals) {
            log.error("[SECURITY CONFIG] CRITICAL: {}", c);
        }

        if (!criticals.isEmpty()) {
            log.error("[SECURITY CONFIG] {} critical security misconfiguration(s) detected in {} environment. " +
                "Resolve immediately.", criticals.size(), isProduction ? "PRODUCTION" : "DEVELOPMENT");
        }
    }
}
