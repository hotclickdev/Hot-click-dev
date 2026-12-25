# Afinación de la JVM y del pool (sin cambiar de lenguaje)

Servidor objetivo: Lightsail de 4 GB y 2 vCPU con la app y Postgres en Docker (`docker-compose.lightsail.yml`).
El compose de producción real (variante con pgvector) debe llevar la MISMA variable `JAVA_OPTS` que el del repo;
si difiere, alinéalo a mano (este repositorio no guarda IPs ni rutas del servidor).

## Qué cambió

| Cambio | Antes | Ahora | Cómo revertir |
|---|---|---|---|
| Flags JVM | `-Xms512m -Xmx1536m -XX:+UseG1GC` en `entrypoint` | `JAVA_OPTS` con `MaxRAMPercentage=60`, `InitialRAMPercentage=20`, `MaxMetaspaceSize=384m`, `UseSerialGC`, `ExitOnOutOfMemoryError` | `HC_JAVA_OPTS="-Xms512m -Xmx1536m -XX:+UseG1GC"` en el `.env` del servidor y recrear solo la app |
| Pool Hikari | 10 fijo | 10 por defecto, ajustable con `DB_POOL_MAX` | no hace falta |
| Tope de `@Scheduled` simultáneos | sin tope | 6 (`SCHEDULING_CONCURRENCY_LIMIT`) | `SCHEDULING_CONCURRENCY_LIMIT=-1` |
| Hilos virtuales | ya activos (`spring.threads.virtual.enabled=true`) | sin cambio | `SPRING_THREADS_VIRTUAL_ENABLED=false` |

Por qué: el heap vivo es ~150 MB tras una carga; 1,5 GB de tope sobraba y el contenedor de 2 GB también aloja
Chromium y ffmpeg (importador de catálogo). Con 60 % el heap máximo es ~1,2 GB y quedan ~800 MB para el resto.

## Hilos virtuales: análisis

- `TenantContext`, `SentryRequestContext` y `TelegramTurno` usan `ThreadLocal`. Con hilos virtuales cada petición
  tiene su propio hilo, así que funcionan; `TenantFilter` limpia en `finally`. Los ejecutores propios
  (`TenantAwareTaskDecorator`) copian el tenant de forma explícita, no dependen del hilo.
- `synchronized` con E/S bloqueante fija (pin) el hilo portador en Java 21: `HaciendaTokenService.getToken`
  (HTTP dentro del candado), `TelegramUpdateRouter.procesarUpdate` (despacho con HTTP dentro del candado),
  `AiCopilotStreamProcessor.enviar` (escritura SSE). Con 2 vCPU hay solo 2 portadores: varios pines simultáneos
  pueden frenar peticiones. Remedio futuro: cambiar esos candados por `ReentrantLock` (cambio de código, no hecho aquí).
- Los `@Scheduled` corren en un `SimpleAsyncTaskScheduler` sin tope con hilos virtuales; por eso el tope de 6.
- Diagnóstico en dev: `-Djdk.tracePinnedThreads=short`.

## Medición (local, 2 CPU emuladas, 2 GB emulados, 25 usuarios virtuales, 4 endpoints públicos)

Ver el informe privado de la corrida; resumen: memoria comprometida 899 -> 752 MB, memoria residente en reposo
977 -> 637 MB, latencia p95 bajo carga igual o mejor, arranque sin empeorar.

## Probado y descartado por ahora

- AppCDS (archivo de clases compartido): arranque ~10 % más rápido (24,8 s -> 22,3 s) pero el archivo pesa 158 MB y
  hay que regenerarlo en cada despliegue. No vale la pena todavía.
- G1 con porcentajes: ahorra poco frente al baseline y es más lento que Serial con este heap pequeño.
