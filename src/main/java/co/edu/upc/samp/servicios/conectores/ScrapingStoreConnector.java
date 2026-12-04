package co.edu.upc.samp.servicios.conectores;

import co.edu.upc.samp.entidades.ConnectorKind;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.excepciones.ConnectorException;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clase abstracta para conectores basados en scraping HTML con Jsoup.
 *
 * <p>Verifica {@code robots.txt}, aplica límite de tasa con Resilience4j y pausas éticas
 * aleatorias de 1 a 3 segundos por tienda, envía un {@code User-Agent} identificable, detecta
 * respuestas de bloqueo ({@code 403}, {@code 429} o captcha) sin intentar evadirlas
 * y delega el parseo del documento HTML a cada tienda concreta.
 */
public abstract class ScrapingStoreConnector extends AbstractStoreConnector {

    private static final int TIMEOUT_MS = 5000;
    private static final Pattern SEPARATED_DECIMAL_OR_GROUP = Pattern.compile("(\\d)\\s*([.,])\\s*(\\d)");
    private static final Pattern PRICE_TOKEN_PATTERN = Pattern.compile(
            "\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?"
    );
    private final RobotsPolicy robotsPolicy;
    private final String userAgent;
    private final long minDelayMs;
    private final long maxDelayMs;
    private final RateLimiter rateLimiter;
    private final AtomicLong lastRequestAtMs = new AtomicLong(0L);

    /**
     * Inicializa el conector de scraping con política de {@code robots.txt} y pausas éticas (1–3 s).
     *
     * @param robotsPolicy validador de reglas {@code robots.txt}
     * @param userAgent    identificador HTTP de SAMP
     */
    protected ScrapingStoreConnector(RobotsPolicy robotsPolicy, String userAgent) {
        this(robotsPolicy, userAgent, 1000L, 3000L);
    }

    /**
     * Sobrecarga que permite configurar el rango de pausa ética entre peticiones consecutivas.
     */
    protected ScrapingStoreConnector(RobotsPolicy robotsPolicy, String userAgent, long minDelayMs, long maxDelayMs) {
        this.robotsPolicy = robotsPolicy;
        this.userAgent = userAgent;
        this.minDelayMs = Math.max(0L, minDelayMs);
        this.maxDelayMs = Math.max(this.minDelayMs, maxDelayMs);
        RateLimiterConfig rlConfig = RateLimiterConfig.custom()
                .limitForPeriod(15)
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .timeoutDuration(Duration.ofSeconds(3))
                .build();
        this.rateLimiter = RateLimiter.of("scraper-" + getClass().getSimpleName(), rlConfig);
    }

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.SCRAPER;
    }

    /**
     * Construye la URL de búsqueda de la tienda para la consulta dada.
     *
     * @param query consulta de búsqueda
     * @return URL completa de resultados
     */
    protected abstract String buildSearchUrl(SearchQuery query);

    /**
     * Extrae ofertas crudas del documento HTML descargado.
     *
     * @param document documento HTML parseado por Jsoup
     * @param query    consulta original
     * @return lista de ofertas encontradas
     */
    protected abstract List<RawOffer> parseDocument(Document document, SearchQuery query);

    /**
     * Cookies regionales/monetarias opcionales por tienda (sin sesión de usuario ni evasión).
     *
     * @return mapa de cookies HTTP a enviar en la consulta pública
     */
    protected Map<String, String> customCookies() {
        return Map.of();
    }

    @Override
    protected List<RawOffer> executeSearch(SearchQuery query) {
        String searchUrl = buildSearchUrl(query);
        if (!robotsPolicy.isAllowed(searchUrl, userAgent)) {
            throw new ConnectorException(storeCode(), "Ruta restringida por robots.txt: " + searchUrl, null);
        }
        if (!rateLimiter.acquirePermission()) {
            throw new ConnectorException(storeCode(), "Límite de peticiones por minuto alcanzado (Resilience4j).", null);
        }
        applyPoliteDelay();
        try {
            Connection connection = Jsoup.connect(searchUrl)
                    .userAgent(userAgent)
                    .header("Accept-Language", "es-CO,es;q=0.9")
                    .timeout(TIMEOUT_MS)
                    .ignoreHttpErrors(true);
            Map<String, String> cookies = customCookies();
            if (cookies != null && !cookies.isEmpty()) {
                connection.cookies(cookies);
            }
            Connection.Response response = connection.execute();

            int status = response.statusCode();
            if (status == 403 || status == 429 || status == 503) {
                throw new ConnectorException(storeCode(), "Acceso restringido por la tienda (HTTP " + status + ").", null);
            }
            if (status >= 400) {
                throw new ConnectorException(storeCode(), "Respuesta HTTP no exitosa: " + status, null);
            }

            Document document = response.parse();
            String lowerHtml = document.text().toLowerCase();
            if (lowerHtml.contains("captcha") || lowerHtml.contains("robot check") || lowerHtml.contains("verify you are human")) {
                throw new ConnectorException(storeCode(), "La tienda solicitó verificación anti-bot; no se evade.", null);
            }
            return parseDocument(document, query);
        } catch (IOException e) {
            throw new ConnectorException(storeCode(), "Error de red al consultar la tienda.", e);
        }
    }

    private void applyPoliteDelay() {
        long now = System.currentTimeMillis();
        long prev = lastRequestAtMs.getAndSet(now);
        if (prev == 0L || maxDelayMs == 0L) {
            return;
        }
        long targetDelay = minDelayMs == maxDelayMs
                ? minDelayMs
                : ThreadLocalRandom.current().nextLong(minDelayMs, maxDelayMs + 1);
        long elapsed = now - prev;
        long remaining = targetDelay - elapsed;
        if (remaining > 0) {
            try {
                Thread.sleep(remaining);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Limpia cadenas de precio en formato colombiano o internacional (por ejemplo,
     * {@code $ 1.299.900}, {@code COP 122,785.00}, {@code US $50,50} o {@code $39.99})
     * extrayendo únicamente el primer monto numérico para evitar concatenar descuentos
     * o precios tachados adyacentes en el DOM.
     *
     * @param rawPrice texto crudo de precio
     * @param currency moneda esperada
     * @return valor numérico parseado o {@code null} si no es válido
     */
    protected BigDecimal parsePrice(String rawPrice, String currency) {
        return parseFlexibleAmount(rawPrice, currency);
    }

    /**
     * Parsea de forma determinista el primer monto monetario presente en una cadena de texto,
     * resolviendo separadores de miles y decimales tanto en convención colombiana ({@code 179.385},
     * {@code 398.438,74}, {@code 50,50}) como anglosajona ({@code 122,785.00}, {@code 39.99}).
     *
     * @param rawPrice cadena cruda con símbolos de moneda o texto adicional
     * @param currency código ISO de moneda esperada ({@code COP}, {@code USD}, etc.)
     * @return monto positivo/cero parseado o {@code null} si la entrada no contiene un número válido
     */
    public static BigDecimal parseFlexibleAmount(String rawPrice, String currency) {
        if (rawPrice == null || rawPrice.isBlank()) {
            return null;
        }
        String collapsed = SEPARATED_DECIMAL_OR_GROUP.matcher(rawPrice.trim()).replaceAll("$1$2$3");
        collapsed = SEPARATED_DECIMAL_OR_GROUP.matcher(collapsed).replaceAll("$1$2$3");

        Matcher matcher = PRICE_TOKEN_PATTERN.matcher(collapsed);
        if (!matcher.find()) {
            return null;
        }
        String token = matcher.group();
        if (token.isEmpty()) {
            return null;
        }

        int lastDot = token.lastIndexOf('.');
        int lastComma = token.lastIndexOf(',');
        String normalized;

        if (lastDot >= 0 && lastComma >= 0) {
            if (lastDot > lastComma) {
                // Formato 122,785.00 -> ',' miles, '.' decimal
                normalized = token.replace(",", "");
            } else {
                // Formato 398.438,74 -> '.' miles, ',' decimal
                normalized = token.replace(".", "").replace(",", ".");
            }
        } else if (lastComma >= 0) {
            int firstComma = token.indexOf(',');
            int digitsAfter = token.length() - lastComma - 1;
            if (firstComma != lastComma || digitsAfter == 3) {
                // Múltiples comas (1,299,900) o grupo exacto de miles (89,900 / 1,250)
                normalized = token.replace(",", "");
            } else {
                // Decimal con coma (US $50,50 / 14,9)
                normalized = token.replace(",", ".");
            }
        } else if (lastDot >= 0) {
            int firstDot = token.indexOf('.');
            int digitsAfter = token.length() - lastDot - 1;
            if (firstDot != lastDot || digitsAfter == 3) {
                // Múltiples puntos (1.349.900) o grupo exacto de miles (179.385 / 1.250)
                normalized = token.replace(".", "");
            } else {
                // Decimal con punto (39.99 / 129053.00)
                normalized = token;
            }
        } else {
            normalized = token;
        }

        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Normaliza y valida una URL de imagen remota descartando placeholders {@code data:} o cadenas vacías.
     *
     * @param rawUrl URL cruda extraída del DOM o JSON
     * @return URL segura con esquema {@code http(s)} o cadena vacía si no es válida
     */
    protected String normalizeImageUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "";
        }
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("//")) {
            trimmed = "https:" + trimmed;
        }
        String lower = trimmed.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "";
        }
        if (lower.startsWith("data:") || lower.contains("transparent-pixel") || lower.contains("blank.gif")) {
            return "";
        }
        return trimmed;
    }

    /**
     * Extrae la mejor URL de imagen real desde una tarjeta HTML considerando atributos de carga diferida
     * ({@code data-src}, {@code data-srcset}, {@code srcset}, {@code src} y {@code picture source}).
     *
     * @param container elemento contenedor de la tarjeta de producto
     * @return URL válida de imagen o cadena vacía
     */
    protected String extractImageFromElement(Element container) {
        if (container == null) {
            return "";
        }
        Element img = container.selectFirst("img");
        if (img != null) {
            for (String attr : List.of("data-src", "data-lazy-src", "src", "data-srcset", "srcset")) {
                String raw = img.attr(attr);
                if (raw != null && !raw.isBlank()) {
                    String candidate = raw.split(",")[0].trim().split("\\s+")[0];
                    String normalized = normalizeImageUrl(candidate);
                    if (!normalized.isBlank()) {
                        return normalized;
                    }
                }
            }
            String abs = normalizeImageUrl(img.absUrl("src"));
            if (!abs.isBlank()) {
                return abs;
            }
        }
        Element source = container.selectFirst("picture source[srcset]");
        if (source != null) {
            String candidate = source.attr("srcset").split(",")[0].trim().split("\\s+")[0];
            return normalizeImageUrl(candidate);
        }
        return "";
    }
}
