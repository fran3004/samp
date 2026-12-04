# Guía de Sustentación — Programación II (Pilares de la POO y Arquitectura de 4 Capas)

Este documento reúne la evidencia técnica exacta (clase, método, líneas verificadas y prueba repetible) de cómo **SAMP — Sistema Automatizado de Mejores Precios** implementa los **4 pilares de la Programación Orientada a Objetos (POO)** y la **arquitectura estricta en 4 capas**.

---

## Resumen ejecutivo de evidencia

| Pilar POO | Clase principal | Método(s) / Líneas exactas | Prueba repetible |
|---|---|---|---|
| **1. Encapsulamiento** | `Money`, `Offer`, `PriceAlert` | `Money.java:L15-L100`, `Offer.java:L93-L159`, `PriceAlert.java:L78-L87` | `.\mvnw.cmd test -Dtest=DomainAndPriceCalculatorTest` |
| **2. Herencia** | `AbstractStoreConnector` → `ScrapingStoreConnector` → `FalabellaScraperConnector`; `AbstractJsonFileRepository<T,ID>` → `JsonProductRepository`; `SampException` → 5 excepciones | `AbstractStoreConnector.java:L17-L60`, `AbstractJsonFileRepository.java:L39-L157`, `SampException.java:L7-L36` | `.\mvnw.cmd test -Dtest=JsonRepositoryCrudTest,ConnectorWireMockTest` |
| **3. Abstracción** | `CrudRepositoryPort<T,ID>`, `StoreConnector`, `AiProvider`, `MatchStrategy`, `CompatibilityRule` | `CrudRepositoryPort.java:L15-L55`, `StoreConnector.java:L14-L45`, `AiProvider.java:L11-L35` | `.\mvnw.cmd test -Dtest=BusinessServicesTest,CatalogFallbackConnectorTest` |
| **4. Polimorfismo** | `BuildValidationService` (10 `CompatibilityRule`), `ProductMatcher` (3 `MatchStrategy`), `AiOrchestrator` (`AiProvider`) | `BuildValidationService.java:L35-L41`, `ProductMatcher.java:L37-L45`, `AiOrchestrator.java:L245-L255` | `.\mvnw.cmd test -Dtest=CompatibilityRulesTest,BusinessServicesTest` |
| **Arquitectura 4 capas** | `ArchitectureLayersTest` (ArchUnit 1.5.1) | `ArchitectureLayersTest.java:L21-L44` | `.\mvnw.cmd test -Dtest=ArchitectureLayersTest` |

---

## 1. Encapsulamiento

El encapsulamiento protege el estado interno de los objetos con atributos `private`, impone invariantes de negocio desde el constructor y expone únicamente operaciones seguras de dominio (sin setters arbitrarios que rompan la consistencia).

### Evidencia exacta en el código

1. **Objeto de valor inmutable `Money`** — `src/main/java/co/edu/upc/samp/entidades/Money.java`
   - **Atributos privados e inmutables (`L15-L16`):** `private final BigDecimal amount` y `private final String currency`.
   - **Validación en constructor (`L24-L33`):** rechaza montos negativos o nulos y códigos ISO distintos de 3 caracteres; normaliza escala a 2 decimales (`HALF_UP`) y moneda a mayúsculas.
   - **Operaciones cerradas que devuelven nuevas instancias (`L62-L100`):** `plus(Money)` impide sumar monedas distintas sin conversión previa (`L64-L68`); `multiply(int)` impide cantidades negativas (`L78-L83`); `convertTo(String, BigDecimal)` valida tasa positiva (`L92-L100`).
2. **Transparencia de precios en `Offer`** — `src/main/java/co/edu/upc/samp/entidades/Offer.java`
   - **Constructor protector (`L93-L116`):** si `shippingKnown` o `taxKnown` es `false`, fuerza `shippingAmount` / `taxAmount` a `null` (`L107`, `L109`) para que un costo desconocido nunca se confunda con `0`.
   - **Métodos de dominio cohesivos (`L123-L159`):** `knownTotalInOriginalCurrency()` suma únicamente los componentes conocidos; `isCompleteTotal()` (`L140-L142`) determina si el total está completo; `markSuperseded()` (`L157-L159`) controla la transición append-only (`current = false`) sin exponer un `setCurrent(...)` público arbitrario.
3. **Regla de disparo único en `PriceAlert`** — `src/main/java/co/edu/upc/samp/entidades/PriceAlert.java`
   - **`shouldTrigger(BigDecimal)` y `markNotified()` (`L78-L87`):** encapsulan el estado `private boolean notified` para garantizar que una alerta solo se dispare una vez cuando el precio observado sea `<= targetPrice`.

### Prueba repetible (Encapsulamiento)
```powershell
.\mvnw.cmd test -Dtest=DomainAndPriceCalculatorTest
```
Verifica que `Money` rechaza montos negativos o sumas de monedas incompatibles, y que `Offer` / `PriceCalculator` mantienen transparencia cuando el envío es desconocido.

---

## 2. Herencia

La herencia en SAMP elimina duplicación mediante jerarquías reales con el patrón **Template Method**, especialización de repositorios genéricos y una jerarquía de excepciones de dominio.

### Evidencia exacta en el código

1. **Jerarquía de 3 niveles de conectores de tienda:**
   - `AbstractStoreConnector` (`src/main/java/co/edu/upc/samp/servicios/conectores/AbstractStoreConnector.java:L17-L60`): método plantilla `public final List<RawOffer> search(SearchQuery)` (`L20-L28`) que delega en el método abstracto `executeSearch(SearchQuery)` (`L46`) y aplica filtrado común de calidad (`isValidOffer`, `L54-L60`).
   - `ScrapingStoreConnector extends AbstractStoreConnector` (`src/main/java/co/edu/upc/samp/servicios/conectores/ScrapingStoreConnector.java:L31-L305`): hereda el flujo base y añade verificación de `robots.txt` (`L106-L108`), `RateLimiter` de Resilience4j (`L59-L64`, `L109-L111`), pausas éticas 1–3 s (`L144-L162`), cookies regionales opcionales (`customCookies`, `L99-L101`), detección de HTTP `403`/`429`/captcha (`L125-L137`) y helpers `parsePrice` / `parseFlexibleAmount` / `extractImageFromElement` (`L174-L304`).
   - Subclases concretas por tienda: `FalabellaScraperConnector`, `AmazonScraperConnector`, `AliExpressScraperConnector`, `MercadoLibreScraperConnector` y `TemuScraperConnector` (cada una sobrescribe `storeCode()`, `buildSearchUrl(...)`, `parseDocument(...)` y opcionalmente `customCookies()`).
2. **Jerarquía de repositorios JSON con `ArrayList` y genéricos:**
   - `AbstractJsonFileRepository<T, ID>` (`src/main/java/co/edu/upc/samp/datos/archivo/AbstractJsonFileRepository.java:L39-L198`): implementa CRUD completo (`save`, `findById`, `findAll`, `update`, `deleteById`, `L109-L157`) y serialización/deserialización Gson con manejo de `IOException` y `JsonParseException` (`L168-L197`).
   - Subclases concretas: `JsonProductRepository` (`JsonProductRepository.java:L19-L84`), `JsonStoreRepository` y `JsonUserRepository` sobrescriben `extractId`, `assignNextId` y `validateUniqueConstraints` (`L34-L59`).
3. **Jerarquía de excepciones de dominio:**
   - Clase base `SampException extends RuntimeException` (`src/main/java/co/edu/upc/samp/entidades/excepciones/SampException.java:L7-L36`) con atributo `userHint`.
   - Subclases especializadas: `ValidationException`, `EntityNotFoundException`, `DuplicateEntityException`, `ConnectorException` y `DataPersistenceException`.

### Prueba repetible (Herencia)
```powershell
.\mvnw.cmd test -Dtest=JsonRepositoryCrudTest,ConnectorWireMockTest
```
Demuestra la reutilización de CRUD y detección de duplicados en `JsonProductRepository` / `JsonStoreRepository` / `JsonUserRepository`, y la ejecución real del flujo heredado `AbstractStoreConnector → ScrapingStoreConnector → Falabella/Amazon/AliExpress` sobre HTTP simulado con WireMock.

---

## 3. Abstracción

La abstracción separa **qué** debe hacer cada subsistema de **cómo** está implementado, permitiendo cambiar PostgreSQL por archivos JSON, Gemini por un proveedor local determinístico, o un scraper por un respaldo `DEMO` sin tocar la lógica de negocio.

### Evidencia exacta en el código

1. **Puerto genérico de persistencia `CrudRepositoryPort<T, ID>`** — `src/main/java/co/edu/upc/samp/datos/CrudRepositoryPort.java:L15-L55`
   - Define `save`, `findById`, `findAll`, `update`, `deleteById`. Los puertos especializados (`ProductRepositoryPort`, `StoreRepositoryPort`, `UserRepositoryPort`) extienden este contrato para desacoplar la capa `servicios` de Gson/JSON o PostgreSQL/JPA.
2. **Contrato de fuentes de tienda `StoreConnector`** — `src/main/java/co/edu/upc/samp/servicios/conectores/StoreConnector.java:L14-L45`
   - Define `storeCode()`, `kind()`, `search(SearchQuery)` y `fetchByGtin(String)`. Oculta si la fuente es scraping HTML (`__NEXT_DATA__`, DOM, `_init_data_`) o catálogo de respaldo (`CatalogFallbackConnector`).
3. **Contrato de IA intercambiable `AiProvider`** — `src/main/java/co/edu/upc/samp/servicios/ia/AiProvider.java:L11-L35`
   - Expone únicamente `id()`, `chat(AiRequest)` y `supportsVision()`. Oculta los detalles HTTP de Google Gemini (`GeminiAiProvider`) o las reglas determinísticas locales (`MockAiProvider`).
4. **Contratos de estrategias extensibles:**
   - `MatchStrategy` (`src/main/java/co/edu/upc/samp/servicios/emparejamiento/MatchStrategy.java:L11-L35`): `level()`, `methodName()`, `evaluate(RawOffer, RawOffer)`.
   - `CompatibilityRule` (`src/main/java/co/edu/upc/samp/servicios/ia/CompatibilityRule.java:L13-L35`): `code()`, `severity()`, `check(BuildProposal)`.

### Prueba repetible (Abstracción)
```powershell
.\mvnw.cmd test -Dtest=CatalogFallbackConnectorTest,ConsoleModeIntegrationTest
```
Muestra que el sistema opera igual de forma coherente usando `CatalogFallbackConnector` (vía `StoreConnector`) o repositorios JSON (vía `CrudRepositoryPort`) sin modificar un solo servicio de dominio.

---

## 4. Polimorfismo

El polimorfismo permite invocar múltiples implementaciones distintas a través de una única interfaz común, resolviendo el comportamiento concreto en tiempo de ejecución (principio Abierto/Cerrado: agregar una nueva regla, tienda o proveedor no obliga a modificar el servicio consumidor).

### Evidencia exacta en el código

1. **10 reglas de compatibilidad ejecutadas polimórficamente en `BuildValidationService`** — `src/main/java/co/edu/upc/samp/servicios/ia/BuildValidationService.java:L18-L41`
   - Spring inyecta `List<CompatibilityRule> rules` (`L25-L27`).
   - En `validate(BuildProposal)` (`L35-L41`), el ciclo `for (CompatibilityRule rule : rules) { results.add(rule.check(proposal)); }` dispara dinámicamente las 10 implementaciones concretas:
     1. `BudgetCompatibilityRule` (`BUDGET_LIMIT`, `ERROR`)
     2. `UnknownShippingCompatibilityRule` (`UNKNOWN_SHIPPING`, `WARNING`)
     3. `TechnicalAttributeCompatibilityRule` (`CPU_MB_SOCKET`, `ERROR`)
     4. `MemoryTypeCompatibilityRule` (`RAM_MB_TYPE`, `ERROR`)
     5. `FormFactorCompatibilityRule` (`CASE_MB_FORMFACTOR`, `ERROR`)
     6. `GpuLengthCompatibilityRule` (`GPU_CASE_LENGTH`, `ERROR`)
     7. `CoolerHeightCompatibilityRule` (`COOLER_CASE_HEIGHT`, `ERROR`)
     8. `PowerMarginCompatibilityRule` (`PSU_POWER_MARGIN`, `WARNING`)
     9. `StorageSlotsCompatibilityRule` (`STORAGE_SLOTS`, `WARNING`)
     10. `PerformanceBalanceCompatibilityRule` (`BALANCE_PERFORMANCE`, `WARNING`)
2. **Motor de emparejamiento por niveles en `ProductMatcher`** — `src/main/java/co/edu/upc/samp/servicios/emparejamiento/ProductMatcher.java:L24-L45`
   - Ordena `List<MatchStrategy>` por `MatchStrategy::level` (`L25-L27`) y ejecuta `strategy.evaluate(reference, candidate)` (`L38-L43`) recorriendo polimórficamente:
     - Nivel 1: `GtinMatchStrategy` (coincidencia exacta por GTIN/EAN)
     - Nivel 2: `BrandModelMatchStrategy` (marca + modelo normalizado)
     - Nivel 3: `TextSimilarityMatchStrategy` (similitud textual — marcada como *similar*, nunca como idéntica)
3. **Intercambio dinámico de `AiProvider` en `AiOrchestrator`** — `src/main/java/co/edu/upc/samp/servicios/ia/AiOrchestrator.java:L237-L255`
   - `invokeWithFallback(AiRequest)` (`L245-L255`) llama a `geminiProvider.chat(request)` o `mockProvider.chat(request)` bajo la interfaz `AiProvider`, con cambio en caliente desde el panel `ADMIN` (`setConfiguredProvider`, `L237-L243`) y respaldo automático sin caída.
4. **Selección polimórfica de conectores en `ConnectorSelector` y `ScrapeOrchestrator`**
   - Cada tienda obtiene su lista ordenada de `StoreConnector` (primero el scraper real de esa tienda; si es restringido por `robots.txt` o HTTP 403/429, cae automáticamente a `CatalogFallbackConnector`).

### Prueba repetible (Polimorfismo)
```powershell
.\mvnw.cmd test -Dtest=CompatibilityRulesTest,BusinessServicesTest
```
- `CompatibilityRulesTest` ejecuta simultáneamente las **10 implementaciones de `CompatibilityRule`** sobre un armado válido y uno con fallos múltiples, comprobando cada código de regla y severidad.
- `BusinessServicesTest` verifica el despacho polimórfico de `ProductMatcher` (niveles 1, 2 y 3) y del orquestador de IA `AiOrchestrator`.

---

## 5. Recorrido completo capa por capa

SAMP aplica una **arquitectura estricta en 4 capas** dentro de `co.edu.upc.samp`:

```mermaid
flowchart TD
    P["4. presentacion\n(web: WebPagesController, SampRestController\nconsola: ConsoleRunner\nscraper: ScrapeRunner)"]
    S["3. servicios\n(SearchService, PriceCalculator, UserAccountService,\nAdminService, AiOrchestrator, ScrapeOrchestrator,\nconectores/, emparejamiento/, ia/, ingesta/, seguridad/)"]
    D["2. datos\n(Puertos CrudRepositoryPort,\narchivo/: Json*Repository con ArrayList+Gson,\njpa/: 22 repositorios Spring Data JPA)"]
    E["1. entidades\n(Money, Product, Store, Offer, PriceHistory, User,\nFavorite, PriceAlert, Notification, Build, excepciones/)"]

    P --> S
    S --> D
    D --> E
    S --> E
    P --> E
```

### Reglas de aislamiento verificadas automáticamente con ArchUnit
El archivo `src/test/java/co/edu/upc/samp/ArchitectureLayersTest.java` (`L21-L44`) garantiza en cada build de CI que:
1. `..presentacion..` **nunca** depende directamente de `..datos..` (`L22-L28`).
2. `..entidades..` **nunca** depende de `..datos..`, `..servicios..` ni `..presentacion..` (`L31-L36`).
3. `..datos..` **nunca** depende de `..servicios..` ni `..presentacion..` (`L39-L44`).

```powershell
.\mvnw.cmd test -Dtest=ArchitectureLayersTest
```

### Traza real de una petición capa por capa (ejemplo: buscar `"Sony WH-1000XM5"` en COP)
1. **Capa `presentacion` (`WebPagesController` / `SampRestController` / `ConsoleRunner`):**
   - Recibe `GET /resultados?q=Sony&currency=COP` (o la opción 1 del menú en consola).
   - Construye el objeto inmutable `SearchQuery` y llama únicamente a `SearchService.search(...)`. Nunca consulta repositorios directamente.
2. **Capa `servicios` (`SearchService`, `PriceCalculator`, `ExchangeRateService`, `ProductMatcher`, `BuyOrWaitAdvisor`):**
   - Consulta ofertas vigentes desde JPA (`OfferJpaRepository`) o conectores en vivo (`StoreConnector`), las agrupa con `ProductMatcher` (`MatchStrategy`), calcula precios finales transparentes con `PriceCalculator` + `ExchangeRateService` (tasa USD/COP en caché Caffeine), evalúa frescura (TTL 24h) y genera recomendación *Comprar / Esperar* con `BuyOrWaitAdvisor`.
3. **Capa `datos` (`OfferJpaRepository`, `ProductJpaRepository`, `StoreProductImageJpaRepository` o `JsonProductRepository`):**
   - Ejecuta consultas parametrizadas contra **Supabase PostgreSQL 17** (en perfiles `web`/`scraper`) o lee/escribe `ArrayList<T>` en archivos `.json` con **Gson** (en perfil `consola`).
4. **Capa `entidades` (`Product`, `StoreProduct`, `Offer`, `Money`, `RawOffer`, `SearchQuery`):**
   - Modela los objetos de dominio con sus invariantes y devuelve resultados estructurados hacia arriba para renderizar la plantilla Thymeleaf (`resultados.html`), el JSON REST o la tabla en consola.

---

## 6. Guion sugerido para sustentación oral (5 minutos)

1. **Minuto 1 — Arquitectura y verificación automática:** ejecuta `.\mvnw.cmd test -Dtest=ArchitectureLayersTest` y muestra el diagrama de 4 capas.
2. **Minuto 2 — Encapsulamiento y Herencia:** abre `Money.java:L24-L70` y `AbstractStoreConnector.java:L20-L60`, luego ejecuta `.\mvnw.cmd test -Dtest=DomainAndPriceCalculatorTest,ConnectorWireMockTest`.
3. **Minuto 3 — Abstracción y Polimorfismo:** abre `BuildValidationService.java:L35-L41` y `ProductMatcher.java:L37-L45`, luego ejecuta `.\mvnw.cmd test -Dtest=CompatibilityRulesTest,BusinessServicesTest`.
4. **Minuto 4 — Perfil Consola (Fase 2 / JSON + `ArrayList`):** ejecuta `.\iniciar-consola.ps1`, inicia sesión o registra un usuario, crea/actualiza un producto en `data-json/products.json` y busca ofertas.
5. **Minuto 5 — Producción en vivo:** abre https://samp-web-in9u.onrender.com, muestra una búsqueda unificada con precios transparentes, el asistente IA (`/asistente`) y la barra de progreso de ingesta en `/admin`.
