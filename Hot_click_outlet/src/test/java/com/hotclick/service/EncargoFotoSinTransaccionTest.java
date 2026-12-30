package com.hotclick.service;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Empresa;
import com.hotclick.model.EncargoPersonalizado;
import com.hotclick.repository.EncargoPersonalizadoRepository;
import com.hotclick.security.CompanyScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("EncargoService.leerImagenReferencia — la foto se descarga fuera de la transacción")
class EncargoFotoSinTransaccionTest {

    private static final String NOMBRE = "123e4567-e89b-12d3-a456-426614174000.jpg";
    private static final String RUTA = "/api/encargos/imagenes/" + NOMBRE;

    @Mock EncargoPersonalizadoRepository encargoRepo;
    @Mock SupabaseStorageService storageService;
    @Mock CompanyScope companyScope;
    @Mock PlatformTransactionManager txManager;

    @InjectMocks EncargoService service;

    private EncargoPersonalizado encargo;
    private final AtomicBoolean activaAlBuscar = new AtomicBoolean(false);
    private final AtomicBoolean activaAlDescargar = new AtomicBoolean(true);

    @BeforeEach
    void setUp() {
        Empresa empresa = new Empresa();
        empresa.setId(7L);
        encargo = new EncargoPersonalizado();
        encargo.setEmpresa(empresa);

        // El gestor simulado marca la transacción como activa, igual que un gestor real.
        when(txManager.getTransaction(any())).thenAnswer(inv -> {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return new SimpleTransactionStatus();
        });
        doAnswer(inv -> {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            return null;
        }).when(txManager).commit(any());
        doAnswer(inv -> {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            return null;
        }).when(txManager).rollback(any());

        when(encargoRepo.findFirstByImagenUrl1OrImagenUrl2OrImagenUrl3OrderByIdAsc(RUTA, RUTA, RUTA))
            .thenAnswer(inv -> {
                activaAlBuscar.set(TransactionSynchronizationManager.isActualTransactionActive());
                return Optional.of(encargo);
            });
        when(storageService.leerPrivado("Encargos/" + NOMBRE)).thenAnswer(inv -> {
            activaAlDescargar.set(TransactionSynchronizationManager.isActualTransactionActive());
            return new byte[]{7};
        });
    }

    @AfterEach
    void limpiar() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    @DisplayName("La búsqueda corre dentro de la transacción de solo lectura; leerPrivado ya fuera de ella")
    void laFotoSeDescargaSinTransaccion() {
        byte[] out = service.leerImagenReferencia(NOMBRE);

        assertThat(out).containsExactly(7);
        assertThat(activaAlBuscar).isTrue();
        assertThat(activaAlDescargar).isFalse();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        ArgumentCaptor<TransactionDefinition> def = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txManager).getTransaction(def.capture());
        assertThat(def.getValue().isReadOnly()).isTrue();
    }

    @Test
    @DisplayName("Acceso rechazado (foto de otro negocio): 404 y nunca se baja la foto")
    void accesoRechazado_noDescarga() {
        doThrow(new TenantAccessDeniedException("no")).when(companyScope).assertCanAccess(7L);

        assertThatThrownBy(() -> service.leerImagenReferencia(NOMBRE))
            .isInstanceOf(RecursoNoEncontradoException.class);
        verify(storageService, never()).leerPrivado(anyString());
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    @DisplayName("El 404 es igual para la foto ajena y la inexistente; ninguna se baja")
    void fotoAjenaYInexistente_mismo404() {
        doThrow(new TenantAccessDeniedException("no")).when(companyScope).assertCanAccess(7L);
        Throwable ajena = catchThrowable(() -> service.leerImagenReferencia(NOMBRE));

        when(encargoRepo.findFirstByImagenUrl1OrImagenUrl2OrImagenUrl3OrderByIdAsc(RUTA, RUTA, RUTA))
            .thenReturn(Optional.empty());
        Throwable inexistente = catchThrowable(() -> service.leerImagenReferencia(NOMBRE));

        assertThat(ajena).isInstanceOf(RecursoNoEncontradoException.class);
        assertThat(inexistente).isInstanceOf(RecursoNoEncontradoException.class);
        verify(storageService, never()).leerPrivado(anyString());
    }

    @Test
    @DisplayName("El orden no cambia: un nombre inválido da 404 antes de tocar la base")
    void nombreInvalido_404AntesDeLaBase() {
        assertThatThrownBy(() -> service.leerImagenReferencia("../otra.jpg"))
            .isInstanceOf(RecursoNoEncontradoException.class);
        verify(encargoRepo, never()).findFirstByImagenUrl1OrImagenUrl2OrImagenUrl3OrderByIdAsc(any(), any(), any());
        verify(storageService, never()).leerPrivado(anyString());
    }
}
