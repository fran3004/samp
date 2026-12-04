# SAMP — Fuente de verdad

Versión: 2026-12-03. Reemplaza al diseño `docs/superpowers/specs/2026-11-17-samp-design.md` y al plan `docs/superpowers/plans/2026-11-17-samp-implementation.md`, ambos escritos sobre la v1.0.

## 1. Orden de autoridad
1. **Este documento** (decisiones del equipo tomadas después de la v2.0 y actualizadas tras la auditoría integral del 2026-12-03).
2. **`docs/referencias/SAMP-Documentacion-Tecnica-v2.0.pdf`** (requisitos RF-01 a RF-26, módulos, IA, algoritmos) y **`SAMP-UML-Base-de-Datos.svg`** (46 tablas).
3. `docs/referencias/guia-poo-prog2-01.pdf` y rúbrica RAP Momento 1 (criterios del curso Programación II: 4 pilares POO, 4 capas, consola + `ArrayList`, archivos JSON).
4. La v1.0 (`Especificacion_Tecnica_SAMP.pdf`): solo como historial.

Si dos fuentes chocan, manda la de menor número.

## 2. Decisiones finales

| Tema | Decisión |
|---|---|
| Nombre oficial | **SAMP — Sistema Automatizado de Mejores Precios**. |
| Arquitectura | Monolito modular Spring Boot 3.5.16 + Thymeleaf (réplica fiel de `mockups/v2/`, con tarjetas limpias de altura uniforme que acotan títulos en previsualización a 1–2 líneas y muestran el nombre completo únicamente al abrir el detalle `/producto/{id}`). Un solo despliegue en Render. Sin frontend separado. |
| Modos de ejecución | El **mismo JAR** soporta 3 perfiles: **web** (por defecto, Thymeleaf + Supabase), **`scraper`** (sin servidor web, escribe en Supabase desde GitHub Actions) y **`console`** (sin servidor web, menú interactivo con `ArrayList` + CRUD en archivos JSON con Gson, para cumplir Fase 2 e ítem 5.4 de la rúbrica). |
| Base de datos | Supabase PostgreSQL 17 (`samp`, `fwdjrtmmiqsurxgeruee`, `us-east-1`) con `pgvector`, usada como PostgreSQL normal (JDBC + Flyway). Sin SDK ni auth de Supabase. Localmente: Docker Compose con `pgvector/pgvector:pg17`. |
| Tiendas objetivo (Colombia) | 5 tiendas para Colombia (`.com.co`): **Mercado Libre**, **Amazon**, **Temu**, **Falabella** y **AliExpress**. |
| Extracción y respaldo | Se intenta scraping HTTP/Jsoup (Playwright solo si requiere JS) respetando `robots.txt` y pausas de 1–3 s, **sin evadir captchas ni bloqueos**, aplicando parseo determinista de separadores decimales/miles (`parseFlexibleAmount`), preferencia regional pública para Colombia en AliExpress (`region=CO`, `c_tp=COP`) y exclusión de precios tachados o señuelos de primera compra. Toda tienda sin extracción real vigente (`MERCADOLIBRE_CO`, `AMAZON_CO`, `TEMU_CO`) opera con un catálogo **`DEMO`** de **15 productos canónicos reales** (`V5` + `V8`) con GTIN, precios realistas, historial de 30 días y atributos técnicos en `product_attributes` rotulados explícitamente (`stores.data_kind`); cuando una tienda obtiene catálogo `REAL`, sus filas semilla sintéticas se retiran automáticamente y no son sobrescritas por fallos transitorios. |
| Selección de conector | **Automática con respaldo**: cada tienda puede tener varios conectores ordenados por `priority` y `success_rate`; si uno falla pasa al siguiente; circuit breaker por conector. |
| Calidad | Cada oferta se valida (campos obligatorios, rangos). Las faltas se registran en `data_quality_issues` y se calcula `completeness_pct` por ejecución. |
| IA y Armador general | Un único asistente de IA consultivo (chat multi-turno + modo «armar» para cualquier categoría con presupuesto). Entiende consultas coloquiales o imprecisas sin exigir el nombre exacto del producto (expansión de sinónimos, búsqueda tolerante a tildes/plurales, panorama del catálogo completo y guía honesta cuando un producto no está disponible). `AiProvider` intercambiable: **Gemini** (plan gratuito) con **`MockProvider`** por defecto hasta configurar API key. Las tablas de armado (`builds`, `build_items`, `build_validations`, `item_specs`, `item_benchmarks`, `compat_rules`) se generalizan manteniendo las 52 tablas totales. |
| Embeddings | `vector(768)`, un único modelo por índice; cambiarlo exige reindexar (`content_hash`). |
| Usuarios | Tablas `users`, `roles`, `user_roles` (M:N) como la v2.0. Roles: `VISITOR`, `REGISTERED`, `ADMIN`. |
| Paquetes (4 capas) | `co.edu.upc.samp.entidades`, `co.edu.upc.samp.datos`, `co.edu.upc.samp.servicios`, `co.edu.upc.samp.presentacion` (verificados automáticamente por `ArchitectureLayersTest` con ArchUnit). La presentación solo llama a `servicios` y `servicios` a `datos`. |
| Imágenes | Solo se guarda la URL (`product_images`, `store_product_images`). No se copian archivos. |
| Datos monetarios e idioma | `numeric(14,2)`; precio de referencia interno en USD con tasa y fecha guardadas; **interfaz unificada exclusivamente en pesos colombianos (COP) y español (Colombia)** (`es-CO`). |
| Seguridad y privacidad | Cookies de sesión `HttpOnly` + `SameSite=Lax` + `Secure` en HTTPS (`SAMP_COOKIE_SECURE=true`); cabeceras `Content-Security-Policy`, `Referrer-Policy` y `Permissions-Policy`; `/actuator/metrics`, `/actuator/info`, `/swagger-ui/**` y `/v3/api-docs/**` restringidos a `ROLE_ADMIN`; credenciales de prueba ocultas en producción (`SAMP_SHOW_DEMO_CREDENTIALS=false`); `GEMINI_API_KEY` enviada en cabecera `x-goog-api-key` (nunca en URL). |
| Legalidad y transparencia | Cada conector guarda `evidence_url` y `robots_checked_at`. Se respeta `robots.txt`. No se evaden captchas ni bloqueos. Lo desconocido (envío/impuestos) nunca se muestra como cero. |

## 3. Herramientas definidas

| Área | Herramienta |
|---|---|
| Lenguaje y build | Java 25 LTS, Maven 3.9 con Maven Wrapper |
| Framework | Spring Boot 3.5.16: Web, Security, Data JPA, Validation, Actuator, Thymeleaf |
| Datos | PostgreSQL + `pgvector` (Supabase), Hibernate, Flyway |
| Extracción | Jsoup (HTML), HttpClient/WebClient (APIs y feeds), Playwright para Java (solo si hace falta JS) |
| Resiliencia | **Resilience4j** para rate limiter, retry con backoff y circuit breaker (se descarta Bucket4j para no duplicar librerías) |
| Caché | Caffeine |
| IA | Interfaz propia `AiProvider` (Spring AI opcional), Gemini, `MockProvider` |
| API | REST con Springdoc OpenAPI; SSE para el chat de IA |
| Pruebas | JUnit 5, Mockito, Testcontainers (imagen con pgvector), ArchUnit, WireMock, MockMvc |
| CI y programación | GitHub Actions: build y pruebas, y workflow programado de scraping |
| Hosting | Render (Docker, `eclipse-temurin:25`), Supabase |
| Local | Docker Compose con PostgreSQL + pgvector y `MockProvider` |

## 4. Flujo de datos

```
GitHub Actions (cron) ──► java -jar samp.jar --spring.profiles.active=scraper
                                   │ ScrapeOrchestrator
                                   │  1. ConnectorSelector elige conector por tienda
                                   │  2. search() en API / feed / scraping
                                   │  3. validar → normalizar → emparejar → calcular Pf
                                   ▼
                          Supabase PostgreSQL ◄──── Render: Spring Boot + Thymeleaf ◄── usuario (web o móvil)
                                                              │
                                                              └──► Gemini (IA) con herramientas de solo lectura
```

## 5. Valores propuestos (el equipo puede cambiarlos)
- Cron de scraping: cada 6 horas (`0 */6 * * *`), con prioridad para favoritos y productos con alertas.
- TTL de frescura por defecto: 24 h (`ttl_minutes = 1440`). Oferta más vieja se marca desactualizada.
- Circuit breaker: abre tras 3 fallos consecutivos; reintenta en media apertura a los 30 minutos.
- Umbral de calidad: una ejecución con `completeness_pct < 80` se marca `PARTIAL` y se alerta al administrador.
- Pausa entre peticiones a una misma tienda: 1 a 3 s aleatorios; `User-Agent` identificable.

## 6. Estado de pendientes iniciales
1. **Resuelto:** 5 tiendas definidas para Colombia (`MERCADOLIBRE_CO`, `AMAZON_CO`, `TEMU_CO`, `FALABELLA_CO`, `ALIEXPRESS_CO`) con respaldo transparente `DEMO` ampliado a 15 productos canónicos reales y 44 atributos técnicos (`V8`), limpieza de GTIN contaminado (`V6`) y depuración de precios regionales/señuelo y semillas duplicadas (`V7`).
2. **Resuelto:** Historial de 30 días sembrado (`V5` y `V8`) y ampliado continuamente por el perfil `scraper`.
3. **Resuelto:** 10 reglas de compatibilidad implementadas en `BuildValidationService`, con las 8 reglas de hardware PC acotadas exclusivamente a armados de PC.
4. **Resuelto:** Nombre oficial unificado como **SAMP — Sistema Automatizado de Mejores Precios** en plantillas, metadatos y documentación.
5. **Operativo:** Si las IPs de GitHub Actions se bloquean por alguna tienda, activar un runner `self-hosted` manteniendo el respeto a `robots.txt`.

## 7. Cambios del UML respecto a la v2.0
Ver `docs/uml/er-base-de-datos.md`: 46 → **52 tablas**.
- Nuevas: `raw_offers`, `store_product_attributes`, `store_product_images`, `data_quality_issues`, `ai_validation_results`, `pc_build_validations`.
- Columnas añadidas en `store_connectors`, `connector_executions`, `stores`, `store_products`, `offers`, `price_history`, `price_alerts`, `pc_builds`, `image_queries`, `ai_conversations`.

## 8. Contradicciones de la v2.0 resueltas aquí
| Contradicción | Resolución |
|---|---|
| Rate limit «Bucket4j / Resilience4j» | Resilience4j |
| Spring Scheduler vs. Render gratuito que se duerme | La programación vive en GitHub Actions, no en Render |
| Neon vs. Supabase | Supabase |
| Scraping «último recurso» | Híbrido: se usa el conector que mejor funcione, con respaldo automático y permiso documentado |
| Fig. 2 con 5 herramientas de IA vs. tabla con 10 | Son 10 (`AiTool`) |
| `price_history` por `offer_id` vs. una oferta vigente | `offers` es append-only con `is_current`; `price_history` conserva `offer_id` y añade `store_product_id` |
