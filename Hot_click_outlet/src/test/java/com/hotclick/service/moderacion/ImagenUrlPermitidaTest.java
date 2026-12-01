package com.hotclick.service.moderacion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImagenUrlPermitidaTest {

    private final ImagenUrlPermitida v = new ImagenUrlPermitida("https://bucket.test/media/");

    @Test
    @DisplayName("acepta fotos de nuestro bucket y la URL 'en revisión' del filtro")
    void permitidas() {
        assertThat(v.validar("https://bucket.test/media/productos/a.jpg", (String) null))
            .isEqualTo("https://bucket.test/media/productos/a.jpg");
        assertThat(v.validar("/api/public/imagenes/123e4567-e89b-12d3-a456-426614174000", (String) null)).isNotNull();
        assertThat(v.validar(null, (String) null)).isNull();
        assertThat(v.validar("", (String) null)).isEmpty();
    }

    @Test
    @DisplayName("rechaza URLs externas y trucos de host")
    void externas() {
        for (String u : List.of("https://evil.test/a.jpg", "https://bucket.test/mediaX/a.jpg",
                "https://bucket.test/media.evil.test/a.jpg", "https://bucket.test/media/../x.jpg",
                "https://bucket.test/media@evil.test/a.jpg", "javascript:alert(1)",
                "/api/public/imagenes/no-es-uuid", "http://bucket.test/media/a.jpg")) {
            assertThatThrownBy(() -> v.validar(u, (String) null)).as(u).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("una URL vieja que el producto ya tenía se acepta (editar no se rompe)")
    void legado() {
        assertThat(v.validar("https://images.unsplash.com/x.jpg", "https://images.unsplash.com/x.jpg"))
            .isEqualTo("https://images.unsplash.com/x.jpg");
    }

    @Test
    @DisplayName("un ADMIN de plataforma puede guardar una URL https externa (catálogo maestro); un vendedor no")
    void admin() {
        var ctx = org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            ctx.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "a", null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
            assertThat(v.validar("https://images.test/x.jpg", (String) null)).isEqualTo("https://images.test/x.jpg");
            assertThatThrownBy(() -> v.validar("http://images.test/x.jpg", (String) null)).isInstanceOf(IllegalArgumentException.class);
            ctx.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "v", null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_EMPRENDEDOR"))));
            assertThatThrownBy(() -> v.validar("https://images.test/x.jpg", (String) null)).isInstanceOf(IllegalArgumentException.class);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("sin AWS_S3_PUBLIC_URL configurada no acepta URLs absolutas")
    void sinConfig() {
        assertThat(new ImagenUrlPermitida("").esPermitida("https://x.test/a.jpg")).isFalse();
    }
}
