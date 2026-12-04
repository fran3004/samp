package co.edu.upc.samp.servicios.ingesta;

import co.edu.upc.samp.datos.jpa.ConnectorExecutionJpaRepository;
import co.edu.upc.samp.datos.jpa.ConnectorLogJpaRepository;
import co.edu.upc.samp.datos.jpa.DataQualityIssueJpaRepository;
import co.edu.upc.samp.datos.jpa.RawOfferJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreJpaRepository;
import co.edu.upc.samp.entidades.ConnectorExecution;
import co.edu.upc.samp.entidades.ConnectorLog;
import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.DataQualityIssue;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.RawOfferRecord;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.entidades.StoreConnectorConfig;
import co.edu.upc.samp.entidades.excepciones.ConnectorException;
import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.conectores.CatalogFallbackConnector;
import co.edu.upc.samp.servicios.conectores.ConnectorSelector;
import co.edu.upc.samp.servicios.conectores.StoreConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Orquestador central de ingesta programada y manual (perfil {@code scraper} y panel {@code ADMIN}).
 *
 * <p>Ejecuta las tiendas en paralelo respetando pausas éticas por tienda y aplicando corte rápido
 * (fail-fast) cuando un conector de scraping es restringido por {@code robots.txt}, HTTP 403/429/503
 * o verificación anti-bot, pasando de inmediato al respaldo {@code DEMO}. Además expone progreso
 * en tiempo real para la barra visual del panel administrativo.
 */
@Service
public class ScrapeOrchestrator {

    private static final Logger LOG = LoggerFactory.getLogger(ScrapeOrchestrator.class);
    private static final List<String> DEFAULT_QUERIES = List.of(
            "Sony WH-1000XM5", "Logitech G502", "Freidora Ninja", "Hub USB-C", "3017620422003"
    );

    private final ConnectorSelector connectorSelector;
    private final DataQualityValidator qualityValidator;
    private final OfferNormalizer offerNormalizer;
    private final ExchangeRateService exchangeRateService;
    private final SearchService searchService;
    private final StoreJpaRepository storeJpaRepository;
    private final ConnectorExecutionJpaRepository executionJpaRepository;
    private final ConnectorLogJpaRepository logJpaRepository;
    private final RawOfferJpaRepository rawOfferJpaRepository;
    private final DataQualityIssueJpaRepository qualityIssueJpaRepository;
    private final double minCompletenessPct;

    private final Deque<ExecutionSummary> memoryExecutions = new ConcurrentLinkedDeque<>();
    private final AtomicBoolean jobRunning = new AtomicBoolean(false);
    private final AtomicReference<IngestionProgress> latestProgress = new AtomicReference<>(IngestionProgress.idle());

    /**
     * Resumen visible de una ejecución de conector para bitácoras y el panel administrativo.
     */
    public record ExecutionSummary(
            Long id,
            String storeCode,
            String storeName,
            String connectorType,
            String status,
            String trigger,
            String runner,
            int itemsFetched,
            int itemsCreated,
            int itemsUpdated,
            int itemsSkipped,
            int qualityIssuesCount,
            BigDecimal completenessPct,
            String note,
            Instant startedAt,
            Instant finishedAt
    ) {
    }

    /**
     * Estado en vivo de una tienda individual durante una ingesta activa.
     */
    public record StoreStepProgress(
            String storeCode,
            String storeName,
            String status,
            String connectorType,
            int itemsFetched,
            BigDecimal completenessPct,
            String note
    ) {
    }

    /**
     * Instantánea de progreso real de la ingesta para la barra de carga en el panel {@code ADMIN}.
     */
    public record IngestionProgress(
            String jobId,
            boolean running,
            String status,
            int totalSteps,
            int completedSteps,
            int percent,
            String currentMessage,
            int totalOffersProcessed,
            List<StoreStepProgress> stores,
            Instant startedAt,
            Instant finishedAt,
            long elapsedMs
    ) {
        public static IngestionProgress idle() {
            return new IngestionProgress(null, false, "IDLE", 0, 0, 0,
                    "Sin ejecuciones activas.", 0, List.of(), null, null, 0L);
        }
    }

    @Autowired
    public ScrapeOrchestrator(
            ConnectorSelector connectorSelector,
            DataQualityValidator qualityValidator,
            OfferNormalizer offerNormalizer,
            ExchangeRateService exchangeRateService,
            SearchService searchService,
            @Autowired(required = false) StoreJpaRepository storeJpaRepository,
            @Autowired(required = false) ConnectorExecutionJpaRepository executionJpaRepository,
            @Autowired(required = false) ConnectorLogJpaRepository logJpaRepository,
            @Autowired(required = false) RawOfferJpaRepository rawOfferJpaRepository,
            @Autowired(required = false) DataQualityIssueJpaRepository qualityIssueJpaRepository,
            @Value("${samp.scraper.min-completeness-pct:80.0}") double minCompletenessPct
    ) {
        this.connectorSelector = connectorSelector;
        this.qualityValidator = qualityValidator;
        this.offerNormalizer = offerNormalizer;
        this.exchangeRateService = exchangeRateService;
        this.searchService = searchService;
        this.storeJpaRepository = storeJpaRepository;
        this.executionJpaRepository = executionJpaRepository;
        this.logJpaRepository = logJpaRepository;
        this.rawOfferJpaRepository = rawOfferJpaRepository;
        this.qualityIssueJpaRepository = qualityIssueJpaRepository;
        this.minCompletenessPct = minCompletenessPct;
    }

    /**
     * Constructor ligero para pruebas unitarias sin base de datos.
     */
    public ScrapeOrchestrator(
            ConnectorSelector connectorSelector,
            DataQualityValidator qualityValidator,
            OfferNormalizer offerNormalizer,
            ExchangeRateService exchangeRateService,
            SearchService searchService
    ) {
        this(connectorSelector, qualityValidator, offerNormalizer, exchangeRateService, searchService,
                null, null, null, null, null, 80.0);
    }

    /**
     * Devuelve la instantánea actual del progreso de ingesta (para polling desde la barra visual).
     */
    public IngestionProgress getCurrentProgress() {
        IngestionProgress current = latestProgress.get();
        if (current.running() && current.startedAt() != null) {
            long elapsed = Duration.between(current.startedAt(), Instant.now()).toMillis();
            return new IngestionProgress(
                    current.jobId(), true, current.status(), current.totalSteps(), current.completedSteps(),
                    current.percent(), current.currentMessage(), current.totalOffersProcessed(),
                    current.stores(), current.startedAt(), null, elapsed
            );
        }
        return current;
    }

    /**
     * Inicia una ingesta asíncrona en paralelo reportando progreso en vivo paso a paso.
     * Si ya existe una ingesta en curso, devuelve su estado actual sin duplicar trabajos.
     */
    public IngestionProgress startAsyncRun(List<String> queries, String trigger, String runner) {
        if (!jobRunning.compareAndSet(false, true)) {
            return getCurrentProgress();
        }
        List<String> effectiveQueries = (queries == null || queries.isEmpty()) ? DEFAULT_QUERIES : queries;
        List<Store> stores = resolveActiveStores();
        String jobId = UUID.randomUUID().toString().substring(0, 8);
        Instant startedAt = Instant.now();
        int totalSteps = 1 + stores.size();

        Map<String, StoreStepProgress> stepMap = new ConcurrentHashMap<>();
        List<String> orderedCodes = new ArrayList<>();
        for (Store s : stores) {
            orderedCodes.add(s.getCode());
            stepMap.put(s.getCode(), new StoreStepProgress(
                    s.getCode(), s.getName(), "PENDING", "-", 0, BigDecimal.ZERO, "En cola..."));
        }

        IngestionProgress initial = new IngestionProgress(
                jobId, true, "RUNNING", totalSteps, 0, 5,
                "Actualizando tasa de cambio USD/COP...", 0,
                orderedSteps(orderedCodes, stepMap), startedAt, null, 0L
        );
        latestProgress.set(initial);

        CompletableFuture.runAsync(() -> executeTrackedJob(
                jobId, stores, orderedCodes, stepMap, effectiveQueries, trigger, runner, startedAt, totalSteps));

        return initial;
    }

    /**
     * Ejecuta el ciclo completo de actualización en paralelo (bloqueante, usado por {@code ScrapeRunner}).
     */
    public List<ExecutionSummary> runAll(List<String> queries, String trigger, String runner) {
        List<String> effectiveQueries = (queries == null || queries.isEmpty()) ? DEFAULT_QUERIES : queries;
        List<Store> stores = resolveActiveStores();
        String jobId = UUID.randomUUID().toString().substring(0, 8);
        Instant startedAt = Instant.now();
        int totalSteps = 1 + stores.size();

        Map<String, StoreStepProgress> stepMap = new ConcurrentHashMap<>();
        List<String> orderedCodes = new ArrayList<>();
        for (Store s : stores) {
            orderedCodes.add(s.getCode());
            stepMap.put(s.getCode(), new StoreStepProgress(
                    s.getCode(), s.getName(), "PENDING", "-", 0, BigDecimal.ZERO, "En cola..."));
        }

        jobRunning.set(true);
        return executeTrackedJob(jobId, stores, orderedCodes, stepMap, effectiveQueries, trigger, runner, startedAt, totalSteps);
    }

    private List<ExecutionSummary> executeTrackedJob(
            String jobId,
            List<Store> stores,
            List<String> orderedCodes,
            Map<String, StoreStepProgress> stepMap,
            List<String> effectiveQueries,
            String trigger,
            String runner,
            Instant startedAt,
            int totalSteps
    ) {
        AtomicInteger completedSteps = new AtomicInteger(0);
        AtomicInteger totalOffers = new AtomicInteger(0);
        List<ExecutionSummary> summaries = new ArrayList<>();

        try {
            // Paso 1: actualizar tasa de cambio USD/COP
            publishProgress(jobId, true, "RUNNING", totalSteps, 0,
                    "Actualizando tasa de cambio USD/COP...", 0, orderedCodes, stepMap, startedAt, null);
            exchangeRateService.refreshFromPublicApi();
            int afterRates = completedSteps.incrementAndGet();
            publishProgress(jobId, true, "RUNNING", totalSteps, afterRates,
                    "Consultando " + stores.size() + " tiendas en paralelo (respetando robots.txt)...",
                    0, orderedCodes, stepMap, startedAt, null);

            // Paso 2..N: ejecutar todas las tiendas en paralelo
            try (ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, stores.size()))) {
                List<CompletableFuture<ExecutionSummary>> futures = stores.stream()
                        .map(store -> CompletableFuture.supplyAsync(() -> {
                            stepMap.put(store.getCode(), new StoreStepProgress(
                                    store.getCode(), store.getName(), "RUNNING", "Seleccionando conector", 0,
                                    BigDecimal.ZERO, "Verificando robots.txt y conectores..."));
                            publishProgress(jobId, true, "RUNNING", totalSteps, completedSteps.get(),
                                    "Consultando tiendas activas en paralelo...",
                                    totalOffers.get(), orderedCodes, stepMap, startedAt, null);

                            ExecutionSummary summary = runForStore(store, effectiveQueries, trigger, runner);
                            int offersSoFar = totalOffers.addAndGet(summary.itemsFetched());
                            int doneNow = completedSteps.incrementAndGet();

                            stepMap.put(store.getCode(), new StoreStepProgress(
                                    store.getCode(), store.getName(), summary.status(), summary.connectorType(),
                                    summary.itemsFetched(), summary.completenessPct(), summary.note()));
                            publishProgress(jobId, true, "RUNNING", totalSteps, doneNow,
                                    "Completada " + store.getName() + " (" + doneNow + "/" + totalSteps + ")...",
                                    offersSoFar, orderedCodes, stepMap, startedAt, null);
                            return summary;
                        }, pool))
                        .toList();

                for (CompletableFuture<ExecutionSummary> future : futures) {
                    summaries.add(future.join());
                }
            }

            searchService.invalidateCache();
            Instant finishedAt = Instant.now();
            long elapsedMs = Duration.between(startedAt, finishedAt).toMillis();
            String finalMsg = String.format("Ingesta completada: %d oferta(s) procesadas en %d tienda(s) (%.1f s).",
                    totalOffers.get(), summaries.size(), elapsedMs / 1000.0);
            publishProgress(jobId, false, "COMPLETED", totalSteps, totalSteps,
                    finalMsg, totalOffers.get(), orderedCodes, stepMap, startedAt, finishedAt);
            return summaries;
        } catch (RuntimeException ex) {
            LOG.error("Error durante la ingesta paralela: {}", ex.getMessage(), ex);
            Instant finishedAt = Instant.now();
            publishProgress(jobId, false, "FAILED", totalSteps, completedSteps.get(),
                    "Error durante la ingesta: " + ex.getMessage(),
                    totalOffers.get(), orderedCodes, stepMap, startedAt, finishedAt);
            return summaries;
        } finally {
            jobRunning.set(false);
        }
    }

    /**
     * Ejecuta la ingesta para una tienda probando sus conectores por prioridad y tasa de éxito.
     * Si el conector de scraping es bloqueado (robots.txt, 403/429/503 o captcha), aplica corte
     * rápido (fail-fast) y pasa de inmediato al siguiente conector de respaldo.
     */
    public ExecutionSummary runForStore(Store store, List<String> queries, String trigger, String runner) {
        List<ConnectorSelector.SelectedConnector> candidates = connectorSelector.orderedFor(store);
        ExecutionSummary lastSummary = null;

        for (ConnectorSelector.SelectedConnector candidate : candidates) {
            StoreConnectorConfig cfg = candidate.config();
            StoreConnector connector = candidate.connector();
            String connectorName = cfg != null ? cfg.getConnectorType() : connector.getClass().getSimpleName();
            Instant startedAt = Instant.now();

            ConnectorExecution executionEntity = null;
            if (executionJpaRepository != null && cfg != null && cfg.getId() != null) {
                executionEntity = executionJpaRepository.save(new ConnectorExecution(cfg, trigger, runner));
            }

            if (connector instanceof CatalogFallbackConnector && offerNormalizer.hasActiveRealOffers(store.getCode())) {
                String preservedNote = "Se conservan las ofertas reales vigentes en BD tras restricción temporal de la tienda.";
                recordLog(executionEntity, "INFO", preservedNote);
                finishExecution(executionEntity, "SUCCESS", 0, 0, 0, 0, 0,
                        BigDecimal.valueOf(100.00).setScale(2, RoundingMode.HALF_UP), null);
                ExecutionSummary preserved = new ExecutionSummary(
                        executionEntity != null ? executionEntity.getId() : null,
                        store.getCode(), store.getName(), connectorName, "SUCCESS", trigger, runner,
                        0, 0, 0, 0, 0, BigDecimal.valueOf(100.00).setScale(2, RoundingMode.HALF_UP),
                        preservedNote, startedAt, Instant.now()
                );
                recordMemorySummary(preserved);
                return preserved;
            }

            List<RawOffer> collected = new ArrayList<>();
            int errors = 0;
            int consecutiveEmpty = 0;
            String lastError = null;

            for (String term : queries) {
                boolean numericGtin = term.matches("\\d{8,14}");
                if (numericGtin && !(connector instanceof CatalogFallbackConnector)
                        && ("ALIEXPRESS_CO".equalsIgnoreCase(store.getCode())
                        || "TEMU_CO".equalsIgnoreCase(store.getCode()))) {
                    // AliExpress y Temu no indexan GTIN en búsqueda web y devuelven recomendaciones ajenas
                    continue;
                }
                SearchQuery q = numericGtin
                        ? new SearchQuery("", term, "", "COP", 4)
                        : new SearchQuery(term, "", "", "COP", 4);
                try {
                    List<RawOffer> found = (connector instanceof CatalogFallbackConnector fallback)
                            ? fallback.searchForStore(store.getCode(), q)
                            : connector.search(q);
                    // Priorizar ofertas con imagen real válida y relevancia léxica mínima cuando se extrae en vivo
                    if (!(connector instanceof CatalogFallbackConnector)) {
                        found = found.stream()
                                .filter(o -> o.imageUrls() != null && !o.imageUrls().isEmpty())
                                .filter(o -> numericGtin || sharesQueryToken(o.title(), term))
                                .limit(4)
                                .toList();
                    }
                    collected.addAll(found);
                    if (!(connector instanceof CatalogFallbackConnector) && found.isEmpty()) {
                        consecutiveEmpty++;
                        if (consecutiveEmpty >= 2 && collected.isEmpty()) {
                            errors++;
                            lastError = "HTML sin tarjetas/imágenes extraíbles; activando respaldo.";
                            recordLog(executionEntity, "INFO", lastError);
                            break;
                        }
                    } else {
                        consecutiveEmpty = 0;
                    }
                } catch (ConnectorException ex) {
                    errors++;
                    lastError = ex.getMessage();
                    recordLog(executionEntity, "WARN", "Fallo en consulta '" + term + "': " + ex.getMessage());
                    // Corte rápido ético: si el sitio restringió robots.txt, 403/429/503, captcha o red,
                    // no repetir peticiones innecesarias contra la misma tienda.
                    if (isImmediateFallbackError(ex.getMessage())) {
                        break;
                    }
                }
            }

            if (collected.isEmpty() && errors > 0) {
                connectorSelector.recordFailure(cfg);
                finishExecution(executionEntity, "FAILED", 0, 0, 0, 0, errors, BigDecimal.ZERO, lastError);
                ExecutionSummary failed = new ExecutionSummary(
                        executionEntity != null ? executionEntity.getId() : null,
                        store.getCode(), store.getName(), connectorName, "FAILED", trigger, runner,
                        0, 0, 0, 0, 0, BigDecimal.ZERO,
                        "Respaldo activado (" + lastError + ").",
                        startedAt, Instant.now()
                );
                recordMemorySummary(failed);
                lastSummary = failed;
                continue;
            }

            int created = 0;
            int updated = 0;
            int skipped = 0;
            int withImages = 0;
            int totalIssues = 0;
            BigDecimal sumCompleteness = BigDecimal.ZERO;

            boolean isRealSource = !(connector instanceof CatalogFallbackConnector)
                    && collected.stream().anyMatch(o -> o.dataKind() == DataKind.REAL);
            if (isRealSource) {
                offerNormalizer.cleanupLegacyImageLessRows(store.getCode());
                offerNormalizer.markStoreDataKind(store.getCode(), DataKind.REAL);
                searchService.setStoreDataKindOverride(store.getCode(), DataKind.REAL);
            } else if (connector instanceof CatalogFallbackConnector && !collected.isEmpty()) {
                offerNormalizer.markStoreDataKind(store.getCode(), DataKind.DEMO);
                searchService.setStoreDataKindOverride(store.getCode(), DataKind.DEMO);
            }

            // Deduplicar ofertas recolectadas por externalId dentro de la misma ejecución
            Map<String, RawOffer> uniqueCollected = new LinkedHashMap<>();
            for (RawOffer raw : collected) {
                uniqueCollected.putIfAbsent(raw.externalId(), raw);
            }
            collected = new ArrayList<>(uniqueCollected.values());

            for (RawOffer raw : collected) {
                DataQualityValidator.ValidationReport report = qualityValidator.validate(raw);
                sumCompleteness = sumCompleteness.add(report.completenessPct());
                if (raw.imageUrls() != null && raw.imageUrls().stream().anyMatch(u -> u != null && u.startsWith("http"))) {
                    withImages++;
                }
                Long spId = null;

                if (report.acceptable()) {
                    OfferNormalizer.NormalizeResult norm = offerNormalizer.normalizeAndPersist(
                            raw, executionEntity != null ? executionEntity.getId() : null);
                    spId = norm.storeProductId();
                    if (norm.createdStoreProduct()) {
                        created++;
                    } else {
                        updated++;
                    }
                } else {
                    skipped++;
                }

                persistRawOfferAndIssues(executionEntity, spId, raw, report);
                totalIssues += report.issues().size();
            }

            BigDecimal avgCompleteness = collected.isEmpty()
                    ? BigDecimal.valueOf(100.00).setScale(2, RoundingMode.HALF_UP)
                    : sumCompleteness.divide(BigDecimal.valueOf(collected.size()), 2, RoundingMode.HALF_UP);

            String finalStatus = (skipped > 0 || errors > 0 || avgCompleteness.doubleValue() < minCompletenessPct)
                    ? "PARTIAL"
                    : "SUCCESS";

            connectorSelector.recordSuccess(cfg);
            String originLabel = isRealSource ? "REAL" : "DEMO";
            String note = String.format("[%s] %d ofertas (%d con imagen, %d nuevas, %d actualizadas, completitud %.1f%%).",
                    originLabel, collected.size(), withImages, created, updated, avgCompleteness.doubleValue());
            recordLog(executionEntity, "INFO", note);
            finishExecution(executionEntity, finalStatus, collected.size(), created, updated, skipped,
                    errors, avgCompleteness, lastError);

            ExecutionSummary ok = new ExecutionSummary(
                    executionEntity != null ? executionEntity.getId() : null,
                    store.getCode(), store.getName(), connectorName, finalStatus, trigger, runner,
                    collected.size(), created, updated, skipped, totalIssues, avgCompleteness,
                    note, startedAt, Instant.now()
            );
            recordMemorySummary(ok);
            LOG.info("[INGESTA] {} ({}) -> {} | {}", store.getCode(), connectorName, finalStatus, note);
            return ok;
        }

        return lastSummary != null ? lastSummary : new ExecutionSummary(
                null, store.getCode(), store.getName(), "NONE", "FAILED", trigger, runner,
                0, 0, 0, 0, 0, BigDecimal.ZERO, "Sin conectores disponibles.", Instant.now(), Instant.now()
        );
    }

    /**
     * Devuelve las últimas ejecuciones registradas (desde Supabase si está activo o desde memoria).
     */
    public List<ExecutionSummary> recentExecutions() {
        if (executionJpaRepository != null) {
            List<ConnectorExecution> rows = executionJpaRepository.findTop20ByOrderByStartedAtDesc();
            if (!rows.isEmpty()) {
                return rows.stream().map(e -> new ExecutionSummary(
                        e.getId(),
                        e.getConnector().getStore().getCode(),
                        e.getConnector().getStore().getName(),
                        e.getConnector().getConnectorType(),
                        e.getStatus(),
                        e.getTrigger(),
                        e.getRunner(),
                        e.getItemsFetched(),
                        e.getItemsCreated(),
                        e.getItemsUpdated(),
                        e.getItemsSkipped(),
                        e.getErrorCount(),
                        e.getCompletenessPct() == null ? BigDecimal.ZERO : e.getCompletenessPct(),
                        e.getErrorMessage() != null ? e.getErrorMessage() : "Ejecución completada.",
                        e.getStartedAt(),
                        e.getFinishedAt()
                )).toList();
            }
        }
        return new ArrayList<>(memoryExecutions);
    }

    private boolean sharesQueryToken(String title, String queryText) {
        if (title == null || queryText == null || queryText.isBlank()) {
            return true;
        }
        String normTitle = title.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9áéíóúñ\\s]", " ");
        for (String rawToken : queryText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9áéíóúñ\\s]", " ").split("\\s+")) {
            if (rawToken.length() >= 3 && normTitle.contains(rawToken)) {
                return true;
            }
        }
        return false;
    }

    private boolean isImmediateFallbackError(String message) {
        if (message == null) {
            return true;
        }
        String lower = message.toLowerCase();
        return lower.contains("robots.txt")
                || lower.contains("403")
                || lower.contains("429")
                || lower.contains("503")
                || lower.contains("anti-bot")
                || lower.contains("captcha")
                || lower.contains("error de red")
                || lower.contains("límite");
    }

    private void publishProgress(
            String jobId,
            boolean running,
            String status,
            int totalSteps,
            int completedSteps,
            String message,
            int totalOffers,
            List<String> orderedCodes,
            Map<String, StoreStepProgress> stepMap,
            Instant startedAt,
            Instant finishedAt
    ) {
        int pct = totalSteps <= 0 ? 100 : Math.min(100, (int) Math.round(completedSteps * 100.0 / totalSteps));
        if (running && pct < 5) {
            pct = 5;
        }
        if (!running && "COMPLETED".equals(status)) {
            pct = 100;
        }
        long elapsedMs = startedAt == null ? 0L : Duration.between(startedAt, finishedAt == null ? Instant.now() : finishedAt).toMillis();
        latestProgress.set(new IngestionProgress(
                jobId, running, status, totalSteps, completedSteps, pct, message,
                totalOffers, orderedSteps(orderedCodes, stepMap), startedAt, finishedAt, elapsedMs
        ));
    }

    private List<StoreStepProgress> orderedSteps(List<String> orderedCodes, Map<String, StoreStepProgress> stepMap) {
        List<StoreStepProgress> list = new ArrayList<>(orderedCodes.size());
        for (String code : orderedCodes) {
            StoreStepProgress step = stepMap.get(code);
            if (step != null) {
                list.add(step);
            }
        }
        return list;
    }

    private List<Store> resolveActiveStores() {
        if (storeJpaRepository != null) {
            List<Store> active = storeJpaRepository.findByActiveTrueOrderByNameAsc();
            if (!active.isEmpty()) {
                return active;
            }
        }
        return List.of(
                new Store("MERCADOLIBRE_CO", "CO", "Mercado Libre Colombia", "https://www.mercadolibre.com.co", "COP", DataKind.DEMO),
                new Store("AMAZON_CO", "US", "Amazon (Envío a Colombia)", "https://www.amazon.com", "USD", DataKind.DEMO),
                new Store("TEMU_CO", "CN", "Temu Colombia", "https://www.temu.com/co", "COP", DataKind.DEMO),
                new Store("FALABELLA_CO", "CO", "Falabella Colombia", "https://www.falabella.com.co", "COP", DataKind.DEMO),
                new Store("ALIEXPRESS_CO", "CN", "AliExpress Choice", "https://es.aliexpress.com", "USD", DataKind.DEMO)
        );
    }

    private void persistRawOfferAndIssues(
            ConnectorExecution execution,
            Long storeProductId,
            RawOffer raw,
            DataQualityValidator.ValidationReport report
    ) {
        if (execution == null) {
            return;
        }
        if (rawOfferJpaRepository != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("storeCode", raw.storeCode());
            payload.put("externalId", raw.externalId());
            payload.put("title", raw.title());
            payload.put("price", raw.price());
            payload.put("currency", raw.currency());
            payload.put("shippingKnown", raw.shippingKnown());
            payload.put("taxKnown", raw.taxKnown());
            payload.put("dataKind", raw.dataKind() == null ? "DEMO" : raw.dataKind().name());
            rawOfferJpaRepository.save(new RawOfferRecord(execution, storeProductId, payload, report.parseStatus()));
        }
        if (qualityIssueJpaRepository != null) {
            for (DataQualityValidator.QualityIssue issue : report.issues()) {
                qualityIssueJpaRepository.save(new DataQualityIssue(execution, storeProductId, issue.field(), issue.issueType()));
            }
        }
    }

    private void recordLog(ConnectorExecution execution, String level, String message) {
        if (execution != null && logJpaRepository != null) {
            logJpaRepository.save(new ConnectorLog(execution, level, message));
        }
    }

    private void finishExecution(
            ConnectorExecution execution,
            String status,
            int fetched,
            int created,
            int updated,
            int skipped,
            int errors,
            BigDecimal completenessPct,
            String errorMessage
    ) {
        if (execution != null && executionJpaRepository != null) {
            execution.finish(status, fetched, created, updated, skipped, errors, completenessPct, errorMessage);
            executionJpaRepository.save(execution);
        }
    }

    private void recordMemorySummary(ExecutionSummary summary) {
        memoryExecutions.addFirst(summary);
        while (memoryExecutions.size() > 25) {
            memoryExecutions.removeLast();
        }
    }
}
