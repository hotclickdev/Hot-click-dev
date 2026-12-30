package com.hotclick.service.telegram;

import com.hotclick.model.IpBloqueada;
import com.hotclick.repository.IpBloqueadaRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.security.SecurityAlertNotifier;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** La llave de secretos inválidos usa IpParaLlave.clave: IPv6 del mismo /64 comparten contador. */
class TelegramAbusoServiceIpTest {

    @Test
    void dosIpv6DelMismoPrefijo64CompartenContadorYDisparanBloqueo() {
        TelegramAbusoService abuso = new TelegramAbusoService();
        RateLimiter rl = mock(RateLimiter.class);
        IpBloqueadaRepository repo = mock(IpBloqueadaRepository.class);
        SecurityAlertNotifier alertas = mock(SecurityAlertNotifier.class);
        List<String> llaves = new ArrayList<>();
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(inv -> {
            llaves.add(inv.getArgument(0));
            return llaves.size() <= 5;
        });
        when(repo.findByIpAddressAndActivaTrue(anyString())).thenReturn(Optional.empty());
        ReflectionTestUtils.setField(abuso, "rateLimiter", rl);
        ReflectionTestUtils.setField(abuso, "ipBloqueadaRepository", repo);
        ReflectionTestUtils.setField(abuso, "alertNotifier", alertas);

        abuso.secretoInvalido("2001:db8:1a2b:3c4d:1111:2222:3333:4444");
        abuso.secretoInvalido("2001:db8:1a2b:3c4d:5555:6666:7777:8888");
        abuso.secretoInvalido("2001:db8:1a2b:3c4d:9999:aaaa:bbbb:cccc");
        abuso.secretoInvalido("2001:db8:1a2b:3c4d::1");
        abuso.secretoInvalido("2001:db8:1a2b:3c4d:ffff:ffff:ffff:ffff");
        abuso.secretoInvalido("2001:db8:1a2b:3c4d:1:2:3:4"); // sexto intento: supera el tope

        assertThat(llaves).containsOnly("tg:secret:2001:0db8:1a2b:3c4d::/64");
        assertThat(llaves).hasSize(6);
        var captor = org.mockito.ArgumentCaptor.forClass(IpBloqueada.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getIpAddress())
            .isEqualTo("2001:db8:1a2b:3c4d:1:2:3:4");
        verify(alertas).generateAlert(org.mockito.ArgumentMatchers.eq("TELEGRAM_WEBHOOK"),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void ipNulaUsaElBucketCompartidoDesconocida() {
        TelegramAbusoService abuso = new TelegramAbusoService();
        RateLimiter rl = mock(RateLimiter.class);
        List<String> llaves = new ArrayList<>();
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(inv -> {
            llaves.add(inv.getArgument(0));
            return true;
        });
        ReflectionTestUtils.setField(abuso, "rateLimiter", rl);
        ReflectionTestUtils.setField(abuso, "ipBloqueadaRepository", mock(IpBloqueadaRepository.class));
        ReflectionTestUtils.setField(abuso, "alertNotifier", mock(SecurityAlertNotifier.class));

        abuso.secretoInvalido(null);
        abuso.secretoInvalido("");

        assertThat(llaves).containsOnly("tg:secret:desconocida");
    }
}
