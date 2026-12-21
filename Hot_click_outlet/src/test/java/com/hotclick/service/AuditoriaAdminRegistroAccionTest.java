package com.hotclick.service;

import com.hotclick.model.AuditoriaAdmin;
import com.hotclick.repository.AuditoriaAdminRepository;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditoriaAdminRegistroAccionTest {

    @Mock private AuditoriaAdminRepository repo;
    @Mock private CompanyScope companyScope;
    @InjectMocks private AuditoriaAdminRegistroService service;

    @Test
    void guardaQuienQueSobreQuienYFecha() {
        when(companyScope.idActorAuditoria()).thenReturn(1L);
        when(companyScope.correoActorAuditoria()).thenReturn("admin@hotclick.test");
        service.registrarAccionAdmin("USUARIO_BLOQUEADO", "USUARIO", 9L, null, "estado 1→3");
        ArgumentCaptor<AuditoriaAdmin> c = ArgumentCaptor.forClass(AuditoriaAdmin.class);
        verify(repo).save(c.capture());
        AuditoriaAdmin a = c.getValue();
        assertThat(a.getAdminId()).isEqualTo(1L);
        assertThat(a.getAdminEmail()).isEqualTo("admin@hotclick.test");
        assertThat(a.getAccion()).isEqualTo("USUARIO_BLOQUEADO");
        assertThat(a.getEntidadId()).isEqualTo(9L);
        assertThat(a.getFecha()).isNotNull();
    }

    @Test
    void unFalloAlAuditarNoTumbaLaAccion() {
        when(repo.save(any())).thenThrow(new IllegalStateException("bd caída"));
        assertThatCode(() -> service.registrarAccionAdmin("USUARIO_ELIMINADO", "USUARIO", 9L, null, "x"))
            .doesNotThrowAnyException();
    }
}
