# Frontend pre-compilado localmente y committeado en src/main/resources/static/
# OBLIGATORIO antes de build/deploy de esta imagen:
#   cd Hot_click_outlet/frontend && pnpm build
# Sin eso, Docker sirve un bundle JS viejo (no hay Node en esta imagen).
# Render solo necesita compilar Java — sin Node/pnpm en el build.
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build
COPY pom.xml .
# dependency:go-offline no respeta las <exclusions> del pom (intenta resolver
# igual el POM de jackson-dataformat-cbor:2.18.5, con su dep SNAPSHOT rota de
# jackson-databind) — dependency:resolve sí las respeta y cachea igual las deps
# en esta capa separada de COPY src, que es lo único que buscábamos acá.
RUN mvn dependency:resolve dependency:resolve-plugins -q
COPY src ./src
# -DskipTests: los tests ya compilan (mvn test completo en verde, 16-10-2026); se compilan en el build
# para detectar roturas, pero no se ejecutan aquí (los corre CI).
RUN mvn clean package -DskipTests -q

FROM eclipse-temurin:21-jre-alpine
# ffmpeg (incluye ffprobe): valida y revisa los videos que suben las tiendas (espacio de contenido).
# Chromium empaquetado para Alpine (musl) — usado por CatalogoImportService como
# fallback headless cuando el scraping simple (Jsoup) no alcanza (sitios JS/SPA).
# Chromium y chromium-chromedriver vienen versionados juntos por Alpine, evita
# el problema de incompatibilidad que tendría el binario que descarga Selenium/Playwright.
# Sin fijar revisión: la imagen base es flotante y Alpine retira del índice las revisiones viejas.
RUN apk add --no-cache chromium chromium-chromedriver ffmpeg
ENV CHROME_BIN=/usr/bin/chromium-browser \
    CHROMEDRIVER_PATH=/usr/bin/chromedriver
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=builder /build/target/*.jar app.jar
# El jar queda de root y sin permiso de escritura para appuser: la app lo lee, no puede reemplazarlo.
RUN chmod 0444 app.jar
USER appuser
EXPOSE 8080
# Flags JVM: heap por porcentaje del límite del contenedor (60 % = 1,2 GB con mem_limit 2g; deja el resto para
# metaspace, hilos y Chromium/ffmpeg, que corren en el mismo contenedor). SerialGC: con 2 vCPU y heap vivo ~150 MB
# usa ~140 MB menos que G1 y no pierde latencia. Reversible por entorno: JAVA_OPTS (ver docker-compose.lightsail.yml).
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:InitialRAMPercentage=20 -XX:MaxMetaspaceSize=384m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar \"$@\"", "--"]
