# SAMP — Sistema Automatizado de Mejores Precios

**SAMP** es una plataforma web pensada para **facilitar la búsqueda y compra de productos desde un solo lugar** en **Colombia**, evitando explorar tienda por tienda. Reúne ofertas de **5 tiendas** (**Mercado Libre**, **Amazon**, **Falabella**, **AliExpress** y **Temu**), calcula el **precio total transparente** (producto + envío + impuestos, sin inventar costos desconocidos), ofrece **historial de precios de 30 días** con recomendación *Comprar / Esperar*, un **asistente de IA conversacional con armador por presupuesto validado por 10 reglas de compatibilidad**, y un **panel administrativo con ingesta paralela en vivo**.

- **Aplicación en producción (Render):** https://samp-web-in9u.onrender.com
- **Salud del servicio (Actuator público):** https://samp-web-in9u.onrender.com/actuator/health
- **Documentación OpenAPI / Swagger UI (requiere sesión `ADMIN`):** https://samp-web-in9u.onrender.com/swagger-ui.html

---

## Stack tecnológico

| Capa / Área | Tecnología |
|---|---|
| **Lenguaje y Build** | Java 25 LTS (`Temurin 25`), Maven Wrapper (`./mvnw`) |
| **Framework** | Spring Boot `3.5.16` (Web, Security, Data JPA, Validation, Actuator, Cache, Thymeleaf) |
| **Base de datos** | PostgreSQL 17 + `pgvector` (Supabase `us-east-1` en producción / Docker Compose local), Hibernate `ddl-auto: validate`, Flyway (`V1`–`V8`, 52 tablas) |
| **Persistencia Consola** | Archivos JSON con **Gson** y `ArrayList` (`--spring.profiles.active=consola`) |
| **Ingesta y Scraping** | Jsoup `1.18.3`, Resilience4j `2.3.0` (`RateLimiter`), respeto estricto de `robots.txt` (sin evasión de captchas ni bloqueos), normalización determinista de precios en `COP`/`USD` y respaldo transparente `DEMO` |
| **IA** | `AiProvider` intercambiable: **Google Gemini API** (`gemini-3.1-flash-lite`) y **`MockAiProvider`** determinístico + 10 herramientas de solo lectura + guardrails |
| **Caché y Divisas** | Caffeine Cache, tasas USD/COP en vivo (`open.er-api.com`) |
| **Pruebas y Calidad** | JUnit 5, MockMvc, **ArchUnit `1.5.1`** (4 capas), **WireMock `3.10.0`**, **Testcontainers** (`pgvector/pgvector:pg17`) |
| **Despliegue y CI/CD** | Docker multi-etapa (`eclipse-temurin:25-jre`), Render Blueprint (`render.yaml`), GitHub Actions (`ci.yml` y `scraper.yml` cada 6 h) |

---

## Arquitectura (Monolito Modular en 4 Capas)

El proyecto aplica una arquitectura estricta verificada automáticamente por [`ArchitectureLayersTest`](src/test/java/co/edu/upc/samp/ArchitectureLayersTest.java):

```mermaid
flowchart LR
    subgraph Presentacion["Capa Presentación (co.edu.upc.samp.presentacion)"]
        WEB["WebPagesController & SampRestController\n(Thymeleaf + REST + OpenAPI)"]
        CLI["ConsoleRunner\n(Perfil consola — Menú 12 opciones)"]
        JOB["ScrapeRunner\n(Perfil scraper — GitHub Actions)"]
    end
    subgraph Servicios["Capa Servicios (co.edu.upc.samp.servicios)"]
        CORE["SearchService · PriceCalculator · ExchangeRateService\nBuyOrWaitAdvisor · UserAccountService · AdminService"]
        ING["ScrapeOrchestrator · OfferNormalizer\nDataQualityValidator · StoreConnector (5 tiendas)"]
        AI["AiOrchestrator · ToolRegistry (10 tools)\nBuildValidationService (10 CompatibilityRule)\nProductMatcher (3 MatchStrategy)"]
    end
    subgraph Datos["Capa Datos (co.edu.upc.samp.datos)"]
        JPA["22 Repositorios Spring Data JPA\n(PostgreSQL 17 / Supabase)"]
        JSON["AbstractJsonFileRepository + Gson\n(products.json, stores.json, users.json)"]
    end
    subgraph Entidades["Capa Entidades (co.edu.upc.samp.entidades)"]
        DOM["Money · Product · Store · Offer · PriceHistory\nUser · Favorite · PriceAlert · Notification · Build\nJerarquía SampException"]
    end

    Presentacion --> Servicios
    Servicios --> Datos
    Datos --> Entidades
    Servicios --> Entidades
    Presentacion --> Entidades
```

---

## Requisitos previos e instalación

1. **Java 25 LTS** (por ejemplo, Eclipse Temurin 25).
2. **Git** y (opcionalmente) **Docker Desktop** si deseas levantar PostgreSQL local o ejecutar las pruebas de Testcontainers.
3. Clona el repositorio y prepara tu archivo `.env` a partir de `.env.example`:
   ```powershell
   git clone https://github.com/fran3004/samp.git
   cd samp
   copy .env.example .env
   ```
4. *(Opcional)* Si vas a usar PostgreSQL local en lugar de Supabase, levanta el contenedor con `pgvector`:
   ```powershell
   docker compose up -d
   ```

---

## Ejecución en los 3 perfiles (un mismo JAR)

SAMP soporta **3 perfiles independientes** desde el mismo código y artefacto `target/samp-0.1.0-SNAPSHOT.jar`:

### 1. Perfil `web` (por defecto — interfaz web Thymeleaf + API REST)
- **Windows (recomendado, carga automáticamente JDK 25 y `.env`):**
  ```powershell
  # Conectado a la BD configurada en .env (Supabase o Docker PostgreSQL)
  .\iniciar-web.ps1

  # Modo rápido local sin base de datos (catálogo DEMO + respaldo en memoria)
  .\iniciar-web.ps1 -SinBD
  ```
- **Manual con Maven / JAR:**
  ```bash
  ./mvnw spring-boot:run
  # o empaquetado:
  ./mvnw clean package
  java -jar target/samp-0.1.0-SNAPSHOT.jar
  ```
- Abre en el navegador: http://localhost:8080 (Swagger UI: http://localhost:8080/swagger-ui.html).

### 2. Perfil `consola` / `console` (sin servidor web — menú interactivo + JSON con Gson)
Cumple los requisitos de consola interactiva con `ArrayList`, autenticación BCrypt, registro de usuarios y CRUD persistente en `./data-json/` (`products.json`, `stores.json`, `users.json`):
- **Windows:**
  ```powershell
  .\iniciar-consola.ps1
  ```
- **Manual con Maven / JAR:**
  ```bash
  ./mvnw spring-boot:run -Dspring-boot.run.profiles=consola
  # o empaquetado:
  java -jar target/samp-0.1.0-SNAPSHOT.jar --spring.profiles.active=consola
  ```

### 3. Perfil `scraper` (sin servidor web — ingesta paralela hacia PostgreSQL/Supabase)
Ejecuta el pipeline completo (`ExchangeRateService` → `ConnectorSelector` → 5 tiendas en paralelo respetando `robots.txt` → `DataQualityValidator` → `OfferNormalizer` append-only → auditoría en `connector_executions`) y finaliza automáticamente:
```bash
java -jar target/samp-0.1.0-SNAPSHOT.jar --spring.profiles.active=scraper
```
En producción, este perfil se ejecuta automáticamente cada **6 horas** vía [`.github/workflows/scraper.yml`](.github/workflows/scraper.yml).

---

## Variables de entorno

Todas las variables se configuran en `.env` (local, ignorado por git) o en el panel de Render / GitHub Secrets. Consulta [`.env.example`](.env.example):

| Variable | Valor por defecto | Descripción |
|---|---|---|
| `SAMP_DB_URL` | `jdbc:postgresql://localhost:5432/samp` | URL JDBC de PostgreSQL/Supabase. En Render y GitHub Actions usar el **Session Pooler IPv4** (`aws-1-us-east-1.pooler.supabase.com:5432`). |
| `SAMP_DB_USERNAME` | `samp` | Usuario de base de datos (en Session Pooler: `postgres.fwdjrtmmiqsurxgeruee`). |
| `SAMP_DB_PASSWORD` | `samp_local_dev` | Contraseña de base de datos. |
| `SAMP_DB_POOL_SIZE` | `5` | Tamaño máximo del pool HikariCP. |
| `SAMP_AI_PROVIDER` | `mock` | Proveedor de IA inicial: `mock` (determinístico local) o `gemini` (Google Gemini API). También conmutable en vivo desde `/admin`. |
| `SAMP_AI_MODEL` | `gemini-3.1-flash-lite` | Modelo Gemini para el asistente conversacional y armador. |
| `GEMINI_API_KEY` | *(vacía)* | Clave de Google AI Studio. Si está vacía, SAMP cae automáticamente a `MockAiProvider`. |
| `PORT` / `SERVER_PORT` | `8080` | Puerto HTTP (`PORT` tiene prioridad para compatibilidad automática con Render). |
| `SAMP_DEFAULT_CURRENCY` | `COP` | Moneda fija de visualización (`COP`, pesos colombianos). |
| `SAMP_DEFAULT_LOCALE` | `es-CO` | Idioma fijo de visualización (`es-CO`, español Colombia). |
| `SAMP_THYMELEAF_CACHE` | `false` | Caché de plantillas Thymeleaf (`true` en producción en `render.yaml`). |
| `SAMP_COOKIE_SECURE` | `false` | Marca `Secure` en cookies de sesión (`true` obligatorio en producción HTTPS en `render.yaml`). |
| `SAMP_SHOW_DEMO_CREDENTIALS` | `false` | Muestra la tarjeta de cuentas de demostración en `/entrar` solo en desarrollo local (`false` en producción). |
| `SAMP_DATA_DIR` | `./data-json` | Directorio de archivos JSON para el perfil `consola`. |

---

## Cuentas de prueba locales

Las cuentas iniciales se siembran con contraseñas cifradas en **BCrypt** en PostgreSQL (`V5__seed_demo_catalog_users_history.sql`) y en modo local/consola (`users.json`). En producción (`/entrar`), la caja de credenciales permanece oculta por defecto (`SAMP_SHOW_DEMO_CREDENTIALS=false`) y las contraseñas deben rotarse en Supabase.

| Rol | Correo | Contraseña (solo desarrollo local) | Permisos principales |
|---|---|---|---|
| **ADMIN** (+ `REGISTERED`) | `admin@samp.co` | `AdminSamp2026!` | Todo lo de usuario registrado + panel `/admin` (tiendas, conectores, ingesta en vivo con barra de progreso, usuarios, proveedor de IA en caliente) + Swagger/Actuator restringidos. |
| **REGISTERED** | `comprador@samp.co` | `Comprador2026!` | Cuenta personal `/cuenta`: favoritos, alertas de precio con notificaciones internas, listas guardadas y preferencia de datos de ejemplo (`show_demo`). |
| **Público (sin sesión)** | — | — | Búsqueda unificada en 5 tiendas, ficha de producto con historial 30 días y asistente IA (`/asistente`). También puede crear su propia cuenta en `/entrar` (pestaña Crear cuenta) o desde la consola. |

---

## Pruebas automatizadas (57 pruebas en 12 suites)

Ejecuta toda la suite de verificación con:
```powershell
.\mvnw.cmd clean test
```

| Suite de prueba | Cobertura |
|---|---|
| `ArchitectureLayersTest` | Reglas ArchUnit `1.5.1` de aislamiento estricto entre las 4 capas. |
| `DomainAndPriceCalculatorTest` | Inmutabilidad/encapsulamiento de `Money`, `Offer`, transparencia de costos y `PriceCalculator`. |
| `CompatibilityRulesTest` | Las 10 reglas polimórficas `CompatibilityRule` (armado válido e inválido). |
| `BusinessServicesTest` | `ProductMatcher` (3 niveles), `BuyOrWaitAdvisor`, `AiGuardrails` (PII vs GTIN) y `AiOrchestrator` (consultas vagas/coloquiales, sinónimos, productos no disponibles con guía de catálogo, seguimiento multi-turno, armado PC AM5 con 10 reglas y `OutputValidator`). |
| `CatalogFallbackConnectorTest` | Conector de respaldo transparente `DEMO`: 15 productos canónicos reales (GTIN, atributos técnicos y 8 roles PC) para `MERCADOLIBRE_CO`, `AMAZON_CO` y `TEMU_CO`. |
| `ConnectorWireMockTest` | 10 pruebas HTTP reales con **WireMock**: `__NEXT_DATA__` público vs CMR (Falabella), precio vigente vs tachado/cuotas (Mercado Libre), DOM (Amazon), `_init_data_` en COP + filtro de bienvenida + normalización `aliexpress.us`/`pdp_npi` (AliExpress), `robots.txt` (`Disallow` y desafío JS), HTTP `403`/`429` y detección ética de captchas. |
| `IngestionPipelineTest` | `DataQualityValidator` (9 controles y rangos), `ScrapeOrchestrator` paralelo, `ExchangeRateService`, `parseFlexibleAmount` (formatos colombianos e internacionales) y parsers reales de tiendas. |
| `UserAccountAndAdminServiceTest` | Favoritos, alertas, notificaciones, preferencias, aislamiento por usuario y operaciones `ADMIN`. |
| `JsonRepositoryCrudTest` | CRUD completo, unicidad y persistencia Gson/`ArrayList` en archivos JSON. |
| `ConsoleModeIntegrationTest` | Flujo de catálogo y autenticación en modo consola. |
| `WebPresentationTest` | Pruebas **MockMvc** de rutas públicas, tarjetas limpias con truncado CSS (`-webkit-line-clamp`), protección por roles (`ADMIN`/`REGISTERED`), CSRF y endpoints REST. |
| `PostgresFlywayIntegrationTest` | **Testcontainers** (`pgvector/pgvector:pg17`): Flyway `V1`–`V8` desde cero, Hibernate `ddl-auto: validate`, carga de `product_attributes`, CRUD real JPA y normalización append-only de ofertas e imágenes *(se omite limpiamente si Docker no está activo en local; se ejecuta completo en GitHub Actions CI)*. |

---

## Documentación adicional

- **[Guía de sustentación POO y arquitectura (Programación II)](docs/pilares.md):** evidencia exacta (clase, método, líneas y prueba repetible) de Encapsulamiento, Herencia, Abstracción, Polimorfismo y recorrido capa por capa.
- **[Guía de despliegue (Render + Supabase + GitHub Actions)](docs/deployment/guide.md):** pasos completos, Session Pooler IPv4, Blueprint [`render.yaml`](render.yaml) y solución de problemas.
- **[Fuente de verdad técnica](docs/fuente-de-verdad.md):** decisiones arquitectónicas, esquema de datos y alcance oficial del proyecto.
