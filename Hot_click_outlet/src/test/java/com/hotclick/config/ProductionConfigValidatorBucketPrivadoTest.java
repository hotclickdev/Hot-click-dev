package com.hotclick.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigValidatorBucketPrivadoTest {

    private static final String OCI = "https://ns.compat.objectstorage.us-ashburn-1.oraclecloud.com";

    @Test
    void enAwsSinEndpointNoExigeBucketPrivado() {
        assertThat(ProductionConfigValidator.problemaBucketPrivado("", "hotclick-media", "")).isNull();
        assertThat(ProductionConfigValidator.problemaBucketPrivado(null, "hotclick-media", null)).isNull();
    }

    @Test
    void conEndpointSinBucketPrivadoEsProblema() {
        assertThat(ProductionConfigValidator.problemaBucketPrivado(OCI, "hotclick-media", "")).contains("AWS_S3_PRIVATE_BUCKET");
        assertThat(ProductionConfigValidator.problemaBucketPrivado(OCI, "hotclick-media", "  ")).isNotNull();
    }

    @Test
    void conEndpointYMismoBucketEsProblema() {
        assertThat(ProductionConfigValidator.problemaBucketPrivado(OCI, "hotclick-media", " hotclick-media ")).contains("igual");
    }

    @Test
    void conEndpointYBucketPrivadoDistintoEstaBien() {
        assertThat(ProductionConfigValidator.problemaBucketPrivado(OCI, "hotclick-media", "hotclick-privado")).isNull();
    }
}
