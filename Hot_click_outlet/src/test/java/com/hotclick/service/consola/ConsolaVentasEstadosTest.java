package com.hotclick.service.consola;

import com.hotclick.service.crm.CrmAdminService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La consola de plataforma cuenta con el mismo criterio de «pedido pagado» que CrmAdminService:
 * un pedido pagado sigue sumando al pasar a preparación o a listo para retiro.
 */
@DisplayName("Consola | estados pagados, personalizados y pedidos de prueba")
class ConsolaVentasEstadosTest {

    private static final Path SRC = Path.of("src/main/java/com/hotclick/service/consola");
    private static final Pattern LISTA_ESTADOS = Pattern.compile("estado_pedido\\s+IN\\s*\\(([^)]*)\\)");
    private static final Pattern VALOR = Pattern.compile("'([^']+)'");
    private static final Pattern METODO = Pattern.compile("(?s)\\n    private \\w+ (\\w+)\\(.*?\\n    \\}\\n");

    private static List<String> listas(String archivo) throws IOException {
        List<String> listas = new ArrayList<>();
        for (String linea : Files.readAllLines(SRC.resolve(archivo))) {
            Matcher m = LISTA_ESTADOS.matcher(linea);
            while (m.find()) listas.add(m.group(1));
        }
        return listas;
    }

    private static Set<String> estados(String lista) {
        Set<String> estados = new HashSet<>();
        Matcher m = VALOR.matcher(lista);
        while (m.find()) estados.add(m.group(1));
        return estados;
    }

    private static String metodo(String archivo, String nombre) throws IOException {
        String fuente = Files.readString(SRC.resolve(archivo)).replace("\r\n", "\n");
        Matcher m = METODO.matcher(fuente);
        while (m.find()) {
            if (nombre.equals(m.group(1))) return m.group(0);
        }
        throw new IllegalStateException("No se encontró " + nombre + " en " + archivo);
    }

    @Test
    void movimientosCuentanLosMismosEstadosPagados() throws IOException {
        List<String> listas = listas("ConsolaMovimientoService.java");
        assertThat(listas).hasSize(3);
        for (String lista : listas) {
            assertThat(estados(lista)).as(lista).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
        }
    }

    @Test
    void fichaCuentaLosMismosEstadosPagados() throws IOException {
        List<String> listas = listas("ConsolaFichaService.java");
        assertThat(listas).hasSize(1);
        assertThat(estados(listas.get(0))).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
    }

    @Test
    void stockCeroNoCuentaProductosPersonalizados() throws IOException {
        String stockCero = metodo("ConsolaFichaService.java", "stockCero");
        assertThat(stockCero).contains("COALESCE(es_personalizado, false) = false");
        assertThat(stockCero).contains("COALESCE(stock_actual, 0) <= 0");
    }

    @Test
    void sinTocarIgnoraPedidosDePrueba() throws IOException {
        String sinTocar = metodo("ConsolaFichaService.java", "sinTocar");
        assertThat(sinTocar).contains("pedido.isEsPrueba()");
        assertThat(sinTocar).contains("findPagadosSinMovimiento");
    }
}
