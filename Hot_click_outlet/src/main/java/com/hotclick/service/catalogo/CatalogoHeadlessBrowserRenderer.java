package com.hotclick.service.catalogo;

import org.openqa.selenium.PageLoadStrategy;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Chrome headless para sitios JS/SPA del importador de catálogos.
 *
 * <p>Hallazgo 11 (SSRF desde la página): Chrome sale a la red SOLO por {@link ProxySalidaNavegador}, que deja
 * pasar únicamente https a IPs públicas (bloquea loopback, privadas, link-local con la metadata
 * 169.254.169.254, CGNAT, ULA) y conecta a la IP ya validada. WebRTC queda sin UDP directo y, con proxy,
 * Chrome no resuelve nombres por su cuenta.</p>
 *
 * <p>Sandbox: el sandbox de Chromium necesita espacios de nombres de usuario, que el perfil seccomp por defecto
 * de Docker bloquea, y Alpine no trae el ayudante SUID. Por eso {@code --no-sandbox} queda encendido por defecto
 * ({@code hotclick.catalogo.headless.sin-sandbox=true}) con aislamiento compensatorio: usuario sin root en el
 * contenedor, salida de red solo por el proxy, JIT de V8 apagado ({@code --jitless}), sin extensiones ni GPU,
 * un render a la vez y con timeout. Si el contenedor corre con un perfil seccomp que permita user namespaces,
 * poner la variable en false para encender el sandbox.</p>
 */
@Service
public class CatalogoHeadlessBrowserRenderer {

    private static final Logger log = LoggerFactory.getLogger(CatalogoHeadlessBrowserRenderer.class);
    private static final Semaphore NAVEGADOR_LOCK = new Semaphore(1);
    private static final Duration TIMEOUT_NAVEGADOR = Duration.ofSeconds(20);

    @Value("${chrome.bin:}")
    private String chromeBin;

    @Value("${chromedriver.path:}")
    private String chromeDriverPath;

    @Value("${hotclick.catalogo.headless.sin-sandbox:true}")
    boolean sinSandbox = true;

    public boolean navegadorDisponible() {
        return chromeBin != null && !chromeBin.isBlank()
            && chromeDriverPath != null && !chromeDriverPath.isBlank();
    }

    /** Argumentos de Chrome. Paquete-privado para tests. */
    static List<String> argumentos(int puertoProxy, boolean sinSandbox) {
        List<String> args = new ArrayList<>(List.of(
            "--headless=new",
            "--disable-dev-shm-usage",
            "--disable-gpu",
            "--disable-extensions",
            "--disable-background-networking",
            "--disable-sync",
            "--disable-component-update",
            "--no-first-run",
            "--no-pings",
            "--js-flags=--jitless",
            // El tráfico entero va por el proxy que valida destinos; "<-loopback>" quita la excepción implícita
            // de Chrome para localhost (si no, http://127.0.0.1 saldría directo).
            "--proxy-server=http://127.0.0.1:" + puertoProxy,
            "--proxy-bypass-list=<-loopback>",
            "--force-webrtc-ip-handling-policy=disable_non_proxied_udp",
            "--webrtc-ip-handling-policy=disable_non_proxied_udp",
            "--window-size=1920,1080",
            "--user-agent=Mozilla/5.0 (compatible; HotClickBot/1.0)"
        ));
        if (sinSandbox) args.add("--no-sandbox");
        return args;
    }

    public String renderizarConNavegador(String url) throws InterruptedException {
        UrlExternaSegura.validar(url);
        if (!NAVEGADOR_LOCK.tryAcquire(TIMEOUT_NAVEGADOR.getSeconds(), TimeUnit.SECONDS)) {
            throw new IllegalStateException("El navegador headless está ocupado con otra importación, intentá de nuevo en un momento.");
        }
        WebDriver driver = null;
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar()) {
            System.setProperty("webdriver.chrome.driver", chromeDriverPath);

            ChromeOptions options = new ChromeOptions();
            options.setBinary(chromeBin);
            options.addArguments(argumentos(proxy.puerto(), sinSandbox));
            options.setPageLoadStrategy(PageLoadStrategy.EAGER);

            driver = new ChromeDriver(options);
            driver.manage().timeouts().pageLoadTimeout(TIMEOUT_NAVEGADOR);
            driver.get(url);
            Thread.sleep(4_000);
            // P11-01: si la página redirigió (HTTP o JS) a un destino interno, se descarta.
            UrlExternaSegura.validar(driver.getCurrentUrl());
            if (proxy.bloqueadas() > 0) {
                log.info("[import-url] el navegador bloqueó {} petición(es) a destinos no permitidos", proxy.bloqueadas());
            }
            return driver.getPageSource();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo preparar el navegador headless.", e);
        } finally {
            if (driver != null) {
                try {
                    driver.quit();
                } catch (Exception e) {
                    log.debug("quit del driver headless: {}", e.getMessage());
                }
            }
            NAVEGADOR_LOCK.release();
        }
    }
}
