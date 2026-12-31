package com.hotclick.controller.security;

import com.hotclick.model.SecurityAuditLog;
import com.hotclick.repository.SecurityAuditLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Export CSV de seguridad: valores controlados por el visitante")
class SecurityEventsCsvTest {

    @Test
    void neutralizaUserAgentCorreoYRuta() throws Exception {
        SecurityAuditLog e = mock(SecurityAuditLog.class);
        when(e.getTimestamp()).thenReturn(LocalDateTime.of(2026, 1, 1, 0, 0));
        when(e.getEventType()).thenReturn("LOGIN_FAIL");
        when(e.getSeverity()).thenReturn("HIGH");
        when(e.getIpAddress()).thenReturn("10.0.0.1");
        when(e.getEmail()).thenReturn("=cmd@x.com");
        when(e.getEndpoint()).thenReturn("/api/x;@y");
        when(e.getUserAgent()).thenReturn("＝SUM(1),\"Mozilla\"");
        SecurityAuditLogRepository repo = mock(SecurityAuditLogRepository.class);
        when(repo.findByTimestampAfterOrderByTimestampDesc(any(), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(e)));

        SecurityEventsHandler h = new SecurityEventsHandler();
        ReflectionTestUtils.setField(h, "auditRepo", repo);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        h.exportEventosCsv("24h", resp);

        String csv = resp.getContentAsString();
        assertThat(csv).contains("'=cmd@x.com");
        assertThat(csv).contains("\"/api/x;@y\"");
        assertThat(csv).contains("\"'＝SUM(1),\"\"Mozilla\"\"\"");
    }
}
