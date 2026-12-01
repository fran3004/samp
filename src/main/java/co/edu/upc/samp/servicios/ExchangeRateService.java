package co.edu.upc.samp.servicios;

import co.edu.upc.samp.datos.jpa.ExchangeRateJpaRepository;
import co.edu.upc.samp.entidades.ExchangeRate;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio de tasas de cambio fechadas (RF-12) respaldado por {@code exchange_rates},
 * caché Caffeine y actualización en vivo desde {@code open.er-api.com}.
 *
 * <p>Si la API pública no responde, mantiene la última tasa persistida en PostgreSQL/Supabase
 * o la referencia local indicando siempre su fuente y fecha exacta de observación.
 */
@Service
public class ExchangeRateService {

    private static final Logger LOG = LoggerFactory.getLogger(ExchangeRateService.class);
    private static final String PUBLIC_RATES_URL = "https://open.er-api.com/v6/latest/USD";
    private static final BigDecimal FALLBACK_USD_COP = new BigDecimal("4250.00");
    private static final BigDecimal FALLBACK_EUR_USD = new BigDecimal("1.080000");

    private final ExchangeRateJpaRepository exchangeRateJpaRepository;
    private final Map<String, RateSnapshot> memoryRates = new ConcurrentHashMap<>();
    private volatile HttpClient httpClient;

    /**
     * Instantánea inmutable de una tasa de cambio con su origen y fecha para transparencia en la UI.
     */
    public record RateSnapshot(
            Long id,
            String baseCurrency,
            String quoteCurrency,
            BigDecimal rate,
            String source,
            Instant fetchedAt
    ) {
    }

    @Autowired
    public ExchangeRateService(@Autowired(required = false) ExchangeRateJpaRepository exchangeRateJpaRepository) {
        this.exchangeRateJpaRepository = exchangeRateJpaRepository;
        seedFallbackRates();
    }

    /**
     * Constructor sin BD para pruebas unitarias.
     */
    public ExchangeRateService() {
        this(null);
    }

    private void seedFallbackRates() {
        Instant now = Instant.now();
        BigDecimal copToUsd = BigDecimal.ONE.divide(FALLBACK_USD_COP, 6, RoundingMode.HALF_UP);
        memoryRates.put("USD->COP", new RateSnapshot(null, "USD", "COP", FALLBACK_USD_COP, "TRM_REFERENCIA_INICIAL", now));
        memoryRates.put("COP->USD", new RateSnapshot(null, "COP", "USD", copToUsd, "TRM_REFERENCIA_INICIAL", now));
        memoryRates.put("EUR->USD", new RateSnapshot(null, "EUR", "USD", FALLBACK_EUR_USD, "ECB_REFERENCIA_INICIAL", now));
        memoryRates.put("EUR->COP", new RateSnapshot(null, "EUR", "COP",
                FALLBACK_EUR_USD.multiply(FALLBACK_USD_COP).setScale(2, RoundingMode.HALF_UP), "TRM_REFERENCIA_INICIAL", now));
    }

    /**
     * Obtiene la tasa vigente más reciente entre dos monedas (almacenada en caché Caffeine).
     */
    @Cacheable(value = "exchangeRates", key = "#baseCurrency.toUpperCase() + '->' + #quoteCurrency.toUpperCase()")
    public RateSnapshot getLatestRate(String baseCurrency, String quoteCurrency) {
        String base = baseCurrency.trim().toUpperCase(Locale.ROOT);
        String quote = quoteCurrency.trim().toUpperCase(Locale.ROOT);
        if (base.equals(quote)) {
            return new RateSnapshot(null, base, quote, BigDecimal.ONE, "IDENTIDAD", Instant.now());
        }

        if (exchangeRateJpaRepository != null) {
            Optional<ExchangeRate> direct = exchangeRateJpaRepository
                    .findFirstByBaseCurrencyAndQuoteCurrencyOrderByFetchedAtDesc(base, quote);
            if (direct.isPresent()) {
                return toSnapshot(direct.get());
            }
            Optional<ExchangeRate> inverse = exchangeRateJpaRepository
                    .findFirstByBaseCurrencyAndQuoteCurrencyOrderByFetchedAtDesc(quote, base);
            if (inverse.isPresent() && inverse.get().getRate().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal inv = BigDecimal.ONE.divide(inverse.get().getRate(), 6, RoundingMode.HALF_UP);
                return new RateSnapshot(inverse.get().getId(), base, quote, inv,
                        inverse.get().getSource(), inverse.get().getFetchedAt());
            }
        }

        RateSnapshot mem = memoryRates.get(base + "->" + quote);
        if (mem != null) {
            return mem;
        }
        RateSnapshot memInv = memoryRates.get(quote + "->" + base);
        if (memInv != null && memInv.rate().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal inv = BigDecimal.ONE.divide(memInv.rate(), 6, RoundingMode.HALF_UP);
            return new RateSnapshot(memInv.id(), base, quote, inv, memInv.source(), memInv.fetchedAt());
        }
        throw new IllegalArgumentException("No existe tasa de conversión configurada entre " + base + " y " + quote);
    }

    /**
     * Devuelve la instantánea vigente de USD a COP para mostrarla en la interfaz.
     */
    public RateSnapshot getUsdToCop() {
        return getLatestRate("USD", "COP");
    }

    /**
     * Consulta la API pública {@code open.er-api.com/v6/latest/USD}, persiste las tasas nuevas
     * en {@code exchange_rates} e invalida la caché Caffeine.
     *
     * @return instantánea actualizada USD/COP (o la última vigente si la red falla)
     */
    @Transactional
    @CacheEvict(value = "exchangeRates", allEntries = true)
    public RateSnapshot refreshFromPublicApi() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(PUBLIC_RATES_URL))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                LOG.warn("API de tasas respondió HTTP {}; conservando última tasa guardada.", response.statusCode());
                return getUsdToCop();
            }
            return parseAndPersistRates(response.body(), "open.er-api.com");
        } catch (IOException | InterruptedException | RuntimeException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOG.warn("No se pudo actualizar tasa de cambio en vivo ({}); conservando última tasa guardada.", ex.getMessage());
            return getUsdToCop();
        }
    }

    /**
     * Parsea un payload JSON con estructura {@code { "rates": { "COP": ..., "EUR": ... } }} y persiste las tasas.
     */
    @Transactional
    @CacheEvict(value = "exchangeRates", allEntries = true)
    public RateSnapshot parseAndPersistRates(String jsonPayload, String source) {
        JsonObject root = JsonParser.parseString(jsonPayload).getAsJsonObject();
        JsonObject rates = root.getAsJsonObject("rates");
        if (rates == null || !rates.has("COP")) {
            throw new IllegalArgumentException("El payload de tasas no contiene la cotización COP.");
        }
        BigDecimal usdCop = rates.get("COP").getAsBigDecimal().setScale(6, RoundingMode.HALF_UP);
        if (usdCop.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("La tasa USD/COP recibida no es positiva.");
        }
        BigDecimal copUsd = BigDecimal.ONE.divide(usdCop, 6, RoundingMode.HALF_UP);
        RateSnapshot savedUsdCop = persistRate("USD", "COP", usdCop, source);
        persistRate("COP", "USD", copUsd, source);

        if (rates.has("EUR")) {
            BigDecimal usdEur = rates.get("EUR").getAsBigDecimal();
            if (usdEur.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal eurUsd = BigDecimal.ONE.divide(usdEur, 6, RoundingMode.HALF_UP);
                persistRate("EUR", "USD", eurUsd, source);
                persistRate("EUR", "COP", eurUsd.multiply(usdCop).setScale(6, RoundingMode.HALF_UP), source);
            }
        }
        return savedUsdCop;
    }

    private RateSnapshot persistRate(String base, String quote, BigDecimal rate, String source) {
        if (exchangeRateJpaRepository != null) {
            ExchangeRate saved = exchangeRateJpaRepository.save(new ExchangeRate(base, quote, rate, source));
            RateSnapshot snapshot = toSnapshot(saved);
            memoryRates.put(base + "->" + quote, snapshot);
            return snapshot;
        }
        RateSnapshot snapshot = new RateSnapshot(null, base, quote, rate, source, Instant.now());
        memoryRates.put(base + "->" + quote, snapshot);
        return snapshot;
    }

    private RateSnapshot toSnapshot(ExchangeRate entity) {
        return new RateSnapshot(
                entity.getId(),
                entity.getBaseCurrency().trim(),
                entity.getQuoteCurrency().trim(),
                entity.getRate(),
                entity.getSource(),
                entity.getFetchedAt()
        );
    }

    private HttpClient client() {
        if (httpClient == null) {
            synchronized (this) {
                if (httpClient == null) {
                    httpClient = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(6))
                            .build();
                }
            }
        }
        return httpClient;
    }
}
