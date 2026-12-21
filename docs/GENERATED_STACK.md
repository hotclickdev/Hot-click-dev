# Stack generado (DOC1)

<!-- generated-by: scripts/eng-gates/stack-docs.mjs -->
<!-- fingerprint: eyJqYXZhVmVyc2lvbiI6IjIxIiwic3ByaW5nQm9vdCI6IjMuNS4xNiIsInJlYWN0IjoiMTkuMi41Iiwidml0ZSI6IjguMS43IiwiZmx5d2F5Q291bnQiOjI0OSwiZmx5d2F5TWF4IjozMDEsImZseXdheUxhdGVzdCI6IlYzMDFfX3BlZGlkb19yZWVtYm9sc29fcG9yX3BhcXVldGUuc3FsIiwiY29udHJvbGxlcnMiOjE0OSwic2VydmljZXMiOjI2NSwicmVwb3NpdG9yaWVzIjoxMjAsImVudGl0aWVzIjoxMzB9 -->

> Autogenerado el **2026-12-21** desde `pom.xml`, Flyway, `frontend/package.json` y conteos de Java.
> No editar a mano. Corré `scripts/generate-stack-docs.sh`. **No incluye secretos.**

## Runtime (fuente: repo, no marketing)

| Hecho | Valor | Fuente |
| --- | --- | --- |
| Java | **21** | `Hot_click_outlet/pom.xml` `java.version` |
| Spring Boot | **3.5.16** | `spring-boot-starter-parent` |
| React | **19.2.5** | `frontend/package.json` |
| Vite | **8.1.7** | `frontend/package.json` |
| Node (engines) | >=22.13.0 | `frontend/package.json` |
| Package manager | pnpm@11.1.2 | `frontend/package.json` |
| Flyway archivos | **249** (`V1`–`V301`) | `src/main/resources/db/migration/` |
| Última migración | `V301__pedido_reembolso_por_paquete.sql` | mismo dir |
| Controllers | 149 | `*Controller.java` |
| Services | 265 | `*Service.java` |
| Repositories | 120 | `*Repository.java` |
| Entidades `model/` | 130 | `com/hotclick/model` |

## Controllers más grandes (líneas)

| Archivo | Líneas |
| --- | --- |
| `src/main/java/com/hotclick/controller/SuscripcionController.java` | 411 |
| `src/main/java/com/hotclick/controller/PedidoController.java` | 383 |
| `src/main/java/com/hotclick/controller/BodegaController.java` | 357 |
| `src/main/java/com/hotclick/controller/OnvoWebhookController.java` | 321 |
| `src/main/java/com/hotclick/controller/SpaController.java` | 318 |
| `src/main/java/com/hotclick/controller/AdminContadorController.java` | 275 |
| `src/main/java/com/hotclick/controller/AuthController.java` | 257 |
| `src/main/java/com/hotclick/controller/ImageProxyController.java` | 250 |

## Services más grandes (líneas)

| Archivo | Líneas |
| --- | --- |
| `src/main/java/com/hotclick/service/suscripcion/SuscripcionOnvoChangeService.java` | 1540 |
| `src/main/java/com/hotclick/service/reembolso/ReembolsoOnvoService.java` | 901 |
| `src/main/java/com/hotclick/service/OnvoService.java` | 813 |
| `src/main/java/com/hotclick/service/reembolso/ReembolsoPorPedidoService.java` | 777 |
| `src/main/java/com/hotclick/service/ImageModerationService.java` | 655 |
| `src/main/java/com/hotclick/service/inventario/InventarioPaqueteService.java` | 554 |
| `src/main/java/com/hotclick/service/telegram/TelegramCompradorService.java` | 550 |
| `src/main/java/com/hotclick/service/EncargoService.java` | 547 |

## Docs que suelen quedar viejos

Si README o ESTADO_ACTUAL dicen **Java 24** o **Flyway V1–V56**, están desfasados. El número canónico es esta tabla.

Claims seguros que el generador puede parchear: versión de Java (pom), rango Flyway (archivos `V*__`), React (package.json). Nunca escribe API keys ni `.env`.
