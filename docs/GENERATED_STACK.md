# Stack generado (DOC1)

<!-- generated-by: scripts/eng-gates/stack-docs.mjs -->
<!-- fingerprint: eyJqYXZhVmVyc2lvbiI6IjIxIiwic3ByaW5nQm9vdCI6IjMuNS4xNiIsInJlYWN0IjoiMTkuMi41Iiwidml0ZSI6IjguMS42IiwiZmx5d2F5Q291bnQiOjIzNywiZmx5d2F5TWF4IjoyNzMsImZseXdheUxhdGVzdCI6IlYyNzNfX2VtcHJlc2FfcGxhbl9zb2xpY2l0YWRvLnNxbCIsImNvbnRyb2xsZXJzIjoxNDIsInNlcnZpY2VzIjoyNTIsInJlcG9zaXRvcmllcyI6MTE0LCJlbnRpdGllcyI6MTI0fQ -->

> Autogenerado el **2026-12-08** desde `pom.xml`, Flyway, `frontend/package.json` y conteos de Java.
> No editar a mano. Corré `scripts/generate-stack-docs.sh`. **No incluye secretos.**

## Runtime (fuente: repo, no marketing)

| Hecho | Valor | Fuente |
| --- | --- | --- |
| Java | **21** | `Hot_click_outlet/pom.xml` `java.version` |
| Spring Boot | **3.5.16** | `spring-boot-starter-parent` |
| React | **19.2.5** | `frontend/package.json` |
| Vite | **8.1.6** | `frontend/package.json` |
| Node (engines) | >=22.13.0 | `frontend/package.json` |
| Package manager | pnpm@11.1.2 | `frontend/package.json` |
| Flyway archivos | **237** (`V1`–`V273`) | `src/main/resources/db/migration/` |
| Última migración | `V273__empresa_plan_solicitado.sql` | mismo dir |
| Controllers | 142 | `*Controller.java` |
| Services | 252 | `*Service.java` |
| Repositories | 114 | `*Repository.java` |
| Entidades `model/` | 124 | `com/hotclick/model` |

## Controllers más grandes (líneas)

| Archivo | Líneas |
| --- | --- |
| `src/main/java/com/hotclick/controller/SuscripcionController.java` | 402 |
| `src/main/java/com/hotclick/controller/PedidoController.java` | 359 |
| `src/main/java/com/hotclick/controller/BodegaController.java` | 337 |
| `src/main/java/com/hotclick/controller/SpaController.java` | 302 |
| `src/main/java/com/hotclick/controller/AdminContadorController.java` | 275 |
| `src/main/java/com/hotclick/controller/OnvoWebhookController.java` | 271 |
| `src/main/java/com/hotclick/controller/ImageProxyController.java` | 250 |
| `src/main/java/com/hotclick/rag/controller/ShoppingAssistantController.java` | 241 |

## Services más grandes (líneas)

| Archivo | Líneas |
| --- | --- |
| `src/main/java/com/hotclick/service/suscripcion/SuscripcionOnvoChangeService.java` | 1492 |
| `src/main/java/com/hotclick/service/OnvoService.java` | 790 |
| `src/main/java/com/hotclick/service/reembolso/ReembolsoOnvoService.java` | 739 |
| `src/main/java/com/hotclick/service/ImageModerationService.java` | 584 |
| `src/main/java/com/hotclick/service/inventario/InventarioPaqueteService.java` | 554 |
| `src/main/java/com/hotclick/service/telegram/TelegramCompradorService.java` | 550 |
| `src/main/java/com/hotclick/service/EncargoService.java` | 522 |
| `src/main/java/com/hotclick/service/payment/AvisoReembolsoPendienteService.java` | 522 |

## Docs que suelen quedar viejos

Si README o ESTADO_ACTUAL dicen **Java 24** o **Flyway V1–V56**, están desfasados. El número canónico es esta tabla.

Claims seguros que el generador puede parchear: versión de Java (pom), rango Flyway (archivos `V*__`), React (package.json). Nunca escribe API keys ni `.env`.
