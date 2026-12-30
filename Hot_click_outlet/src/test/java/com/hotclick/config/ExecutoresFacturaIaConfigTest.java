package com.hotclick.config;

import com.hotclick.rag.scheduler.EmbeddingIndexerService;
import com.hotclick.service.facturacion.ComprobanteEmitidoEvent;
import com.hotclick.service.facturacion.FacturacionAsyncRunner;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioEnlacePagoListener;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioRecibidaEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;

import static org.assertj.core.api.Assertions.assertThat;

/** Facturas e IA corren en pools propios, separados de taskExecutor. Sin levantar Spring. */
@DisplayName("facturaExecutor e iaExecutor")
class ExecutoresFacturaIaConfigTest {

    private final AsyncConfig config = new AsyncConfig();

    @Test
    void facturaExecutorTieneSuTamanoYPrefijo() {
        verificar((ThreadPoolTaskExecutor) config.facturaExecutor(), "factura-");
    }

    @Test
    void iaExecutorTieneSuTamanoYPrefijo() {
        verificar((ThreadPoolTaskExecutor) config.iaExecutor(), "ia-");
    }

    @Test
    void lasFacturasUsanSuExecutor() throws Exception {
        assertThat(executorDe(FacturacionAsyncRunner.class, "alEmitir", ComprobanteEmitidoEvent.class))
                .isEqualTo("facturaExecutor");
        assertThat(executorDe(FacturaNegocioEnlacePagoListener.class, "alRecibir", FacturaNegocioRecibidaEvent.class))
                .isEqualTo("facturaExecutor");
    }

    @Test
    void elIndexadoDeIaUsaSuExecutor() {
        assertThat(Arrays.stream(EmbeddingIndexerService.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("onProductoGuardado"))
                .map(m -> m.getAnnotation(Async.class).value()))
                .containsExactly("iaExecutor");
    }

    private static String executorDe(Class<?> clase, String metodo, Class<?> evento) throws NoSuchMethodException {
        return clase.getDeclaredMethod(metodo, evento).getAnnotation(Async.class).value();
    }

    private static void verificar(ThreadPoolTaskExecutor executor, String prefijo) {
        ThreadPoolExecutor tpe = executor.getThreadPoolExecutor();
        assertThat(tpe.getCorePoolSize()).isEqualTo(2);
        assertThat(tpe.getMaximumPoolSize()).isEqualTo(2);
        assertThat(((LinkedBlockingQueue<?>) tpe.getQueue()).remainingCapacity()).isEqualTo(100);
        assertThat(executor.getThreadNamePrefix()).isEqualTo(prefijo);
        assertThat(tpe.getRejectedExecutionHandler()).isInstanceOf(ThreadPoolExecutor.CallerRunsPolicy.class);
        executor.shutdown();
    }
}
