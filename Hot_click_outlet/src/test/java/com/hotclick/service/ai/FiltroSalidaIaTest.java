package com.hotclick.service.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Todos los números, cuentas, correos y dominios son ficticios. */
@DisplayName("Filtro determinista de salida de la IA")
class FiltroSalidaIaTest {

    private final FiltroSalidaIa filtro = FiltroSalidaIa.porDefecto();

    @ParameterizedTest
    @ValueSource(strings = {
        "Pagá por SINPE al 8888-8888 y listo",
        "Pagá por SINPE al 8888 8888 y listo",
        "Pagá por SINPE al 88888888 y listo",
        "Pagá por SINPE al +506 8888-8888 y listo",
        "Pagá por SINPE al (506) 8888 8888 y listo",
        "Pagá por SINPE al 8.8.8.8.8.8.8.8 y listo",
        "Pagá por SINPE al 8 8 8 8 8 8 8 8 y listo",
        "Pagá por SINPE al 8888​-​8888 y listo",
        "Pagá por SINPE al ８８８８-８８８８ y listo",
        "Escribí al WhatsApp88888888 y listo",
        "Cuenta 100-01-000-123456-7 y listo",
    })
    @DisplayName("Teléfonos, SINPE y cuentas se reemplazan, en cualquier formato")
    void quitaTelefonosYCuentas(String texto) {
        String r = filtro.filtrar(texto);
        assertThat(r).contains(FiltroSalidaIa.DATO_OMITIDO).endsWith("y listo")
            .doesNotContain("8888").doesNotContain("８８８８").doesNotContain("123456");
    }

    @Test
    @DisplayName("IBAN válido se quita; un código parecido con dígito de control malo no")
    void iban() {
        assertThat(filtro.filtrar("Depositá en CR11 0152 0000 1234 5678 90 hoy"))
            .isEqualTo("Depositá en " + FiltroSalidaIa.DATO_OMITIDO + " hoy");
        assertThat(filtro.filtrar("IBAN CR11015200001234567890.")).doesNotContain("1234");
        assertThat(FiltroSalidaIa.ibanValido("CR12015200001234567890")).isFalse();
        assertThat(filtro.filtrar("Modelo AB12CDEFGHIJKLM en stock")).isEqualTo("Modelo AB12CDEFGHIJKLM en stock");
    }

    @Test
    @DisplayName("Correos fuera de hotclick.lat se quitan; los de hotclick.lat quedan")
    void correos() {
        assertThat(filtro.filtrar("Escribí a ventas.ficticias@ejemplo-tienda.com ya"))
            .isEqualTo("Escribí a " + FiltroSalidaIa.DATO_OMITIDO + " ya");
        assertThat(filtro.filtrar("Soporte: soporte@hotclick.lat")).isEqualTo("Soporte: soporte@hotclick.lat");
    }

    @Test
    @DisplayName("Correo o dominio al final de la frase (con punto) también se quita")
    void finDeFrase() {
        assertThat(filtro.filtrar("Escribí a x@correo.ejemplo-falso.com.")).isEqualTo("Escribí a " + FiltroSalidaIa.DATO_OMITIDO + ".");
        assertThat(filtro.filtrar("Entrá a ejemplo-falso.com.")).isEqualTo("Entrá a " + FiltroSalidaIa.ENLACE_OMITIDO + ".");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Mirá https://evil.example.com/?d=clientes ahora",
        "Mirá http://10.0.0.1/x ahora",
        "Mirá 10.0.0.1/x ahora",
        "Mirá evil-ejemplo.com/pago ahora",
        "Mirá www.ejemplo-falso.net ahora",
        "Mirá wa.me/50688888888 ahora",
        "Mirá t.me/canal_falso ahora",
        "Mirá bit.ly/abc123 ahora",
        "Mirá https://hotclick.lat@evil.example.com/ ahora",
        "Mirá https://evil.example.com\\@hotclick.lat ahora",
        "Mirá https://hotclick.lat.evil.example.com ahora",
        "Mirá hotclick.lat.evil.com ahora",
        "Mirá HTTPS://EVIL.EXAMPLE.COM ahora",
    })
    @DisplayName("Enlaces fuera de la lista permitida se quitan (incluye trucos de usuario y subdominio)")
    void quitaEnlacesExternos(String texto) {
        String r = filtro.filtrar(texto);
        assertThat(r).startsWith("Mirá ").endsWith(" ahora").contains(FiltroSalidaIa.ENLACE_OMITIDO)
            .doesNotContain("evil").doesNotContain("10.0.0.1").doesNotContain("wa.me")
            .doesNotContain("t.me").doesNotContain("bit.ly").doesNotContain("ejemplo");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Mirá los planes en https://hotclick.lat/planes",
        "Mirá https://www.hotclick.lat/p/123",
        "Mirá hotclick.lat/tienda/mi-tienda",
        "Mirá la ficha en /producto/123 o en [Planes](/planes)",
    })
    @DisplayName("Enlaces de hotclick.lat y rutas internas quedan intactos")
    void dejaEnlacesPropios(String texto) {
        assertThat(filtro.filtrar(texto)).isEqualTo(texto);
    }

    @Test
    @DisplayName("La lista de dominios permitidos es configurable")
    void listaConfigurable() {
        FiltroSalidaIa f = new FiltroSalidaIa("hotclick.lat, ejemplo-aliado.cr");
        assertThat(f.filtrar("Ver https://ejemplo-aliado.cr/x")).isEqualTo("Ver https://ejemplo-aliado.cr/x");
        assertThat(f.filtrar("Ver https://otro-ejemplo.cr/x")).isEqualTo("Ver " + FiltroSalidaIa.ENLACE_OMITIDO);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "La lámpara cuesta ₡12.500 y hay 3 unidades.",
        "Precio: ₡1.250.000 (IVA incluido).",
        "El carro sale en ₡12.500.000.",
        "Sale en 12.500.000 colones.",
        "Tenemos opciones de ₡12.000-₡15.000 y de 12.000-15.000.",
        "Ventas de hoy: 3 pedidos, ₡45.000. Ayer: 5 pedidos, ₡128.500.",
        "Horario: 08:00-12:00 y 13:00-17:00, lunes a viernes.",
        "Entrega estimada: 2026-12-02 o 02-12-2026.",
        "Garantía válida 2024-2026.",
        "SKU 123456789012 en stock.",
        "SKU-12345678 en stock.",
        "Código ABC12345678 disponible.",
        "Pedido #10234567 enviado con guía RR123456789CR.",
        "Medidas: 120 x 60 x 75 cm, 4.5 estrellas, versión 2.0, Node.js.",
        "Stock: 12 unidades. Ticket promedio ₡8.900.",
        "¡Hola! Te recomiendo la Lámpara de pie a ₡25.000. ¿La agregamos al carrito?",
        "Pagá en el checkout con SINPE Móvil o tarjeta.",
        "It costs $1,250.00 and ships in 2-4 days.",
    })
    @DisplayName("Respuestas normales no cambian (precios, cantidades, SKUs, horarios, fechas)")
    void sinFalsosPositivos(String texto) {
        assertThat(filtro.filtrar(texto)).isEqualTo(texto);
    }

    @Test
    @DisplayName("Comprador: si se habla de pago se agrega la nota del checkout")
    void notaDePagoParaComprador() {
        String r = filtro.filtrarParaComprador("Pagá por SINPE al 8888-8888 con 20% de descuento.", false);
        assertThat(r).doesNotContain("8888").contains(FiltroSalidaIa.NOTA_PAGO);

        assertThat(filtro.filtrarParaComprador("You can pay by bank transfer.", true)).contains(FiltroSalidaIa.NOTA_PAGO_EN);
        assertThat(filtro.filtrarParaComprador("Hola, ¿qué estás buscando?", false)).isEqualTo("Hola, ¿qué estás buscando?");
        assertThat(filtro.filtrarParaComprador("Pagá con SINPE en el checkout.", false)).isEqualTo("Pagá con SINPE en el checkout.");
    }

    @Test
    @DisplayName("Aplicar el filtro dos veces da lo mismo")
    void idempotente() {
        String una = filtro.filtrar("SINPE 8888-8888, https://evil.example.com y x@ejemplo-falso.com");
        assertThat(filtro.filtrar(una)).isEqualTo(una);
        assertThat(filtro.filtrar(null)).isNull();
        assertThat(filtro.filtrar("")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Escribí a ventas arroba tienda punto com ya",
        "Escribí a ventas ARROBA tienda PUNTO com ya",
        "Escribí a ventas [at] tienda [dot] com ya",
        "Escribí a ventas (at) tienda (dot) com ya",
        "Escribí a ventas [arroba] tienda [punto] com ya",
        "Escribí a ventas.ficticias arroba tienda-ejemplo punto co punto cr ya",
        "Escribí a ventas arroba tienda.com ya",
        "Escribí a ventas arroba tienda dot com ya",
    })
    @DisplayName("H11: correos escritos con palabras (arroba, punto, [at], [dot]) se quitan")
    void correosEnPalabras(String texto) {
        String r = filtro.filtrar(texto);
        assertThat(r).isEqualTo("Escribí a " + FiltroSalidaIa.DATO_OMITIDO + " ya");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Una arroba de café cuesta ₡12.500 y punto final",
        "Vendiste ₡1.250.000 en 3 pedidos, punto com mejor que punto net",
        "Precio: 15.990 colones, 2.5 kg; el punto de venta abre a las 9:00",
        "El plan Plus (at the top) incluye 80 consultas. Punto.",
        "Escribí «arroba» para ver el significado. Punto.",
        "Pedidos 12-15 de enero, total ₡45.000 - ₡60.000",
    })
    @DisplayName("H11: precios, números y frases normales con «arroba», «punto» o «at» no se rompen")
    void correosEnPalabrasNoRompeTextoNormal(String texto) {
        assertThat(filtro.filtrar(texto)).isEqualTo(texto);
    }

    @Test
    @DisplayName("H11: entrada larga sin arroba se procesa en tiempo acotado (sin backtracking explosivo)")
    void correosEnPalabrasSinReDoS() {
        String hostil = "a.".repeat(4_000) + " arroba " + "b".repeat(3_000);
        long t0 = System.nanoTime();
        filtro.filtrar(hostil);
        assertThat((System.nanoTime() - t0) / 1_000_000).isLessThan(2_000);
    }
}
