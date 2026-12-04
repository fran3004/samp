package co.edu.upc.samp.servicios.conectores;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conector de scraping respetuoso para AliExpress Choice ({@code ALIEXPRESS_CO}).
 *
 * <p>Respeta {@code robots.txt} (ruta permitida {@code /w/wholesale-*.html}), fija preferencia
 * pública regional para Colombia ({@code region=CO}, {@code c_tp=COP}, {@code es_ES}) de modo que
 * incluso al ejecutarse desde servidores en EE. UU. (GitHub Actions / Render) reciba precios para
 * Colombia, descarta precios señuelo de «Oferta de bienvenida» para cuentas nuevas y normaliza
 * los identificadores regionales {@code aliexpress.us} hacia {@code es.aliexpress.com}.
 */
@Component
public class AliExpressScraperConnector extends ScrapingStoreConnector {

    /**
     * Desplazamiento numérico ({@code 2^51}) que AliExpress US suma a los IDs globales de producto.
     */
    private static final long US_ITEM_ID_OFFSET = 1L << 51; // 2_251_799_813_685_248L
    private static final BigDecimal WELCOME_FLOOR_COP = new BigDecimal("6000");
    private static final BigDecimal WELCOME_FLOOR_USD = new BigDecimal("1.50");
    private static final BigDecimal WELCOME_RATIO_CAP_COP = new BigDecimal("12000");
    private static final BigDecimal WELCOME_RATIO_CAP_USD = new BigDecimal("3.50");

    private static final Pattern X_OBJECT_ID_PATTERN = Pattern.compile("x_object_id[:=](\\d{10,20})");
    private static final Pattern ITEM_PATH_ID_PATTERN = Pattern.compile("/item/(\\d{10,20})\\.html");
    private static final Pattern PDP_NPI_PRICE_PATTERN = Pattern.compile(
            "@dis!([A-Z]{3})!([0-9]+(?:\\.[0-9]+)?)!([0-9]+(?:\\.[0-9]+)?)!"
    );

    public AliExpressScraperConnector(
            RobotsPolicy robotsPolicy,
            @Value("${samp.scraper.user-agent:SAMPBot/1.0}") String userAgent
    ) {
        super(robotsPolicy, userAgent);
    }

    @Override
    public String storeCode() {
        return "ALIEXPRESS_CO";
    }

    @Override
    protected Map<String, String> customCookies() {
        return Map.of(
                "aep_usuc_f", "site=esp&c_tp=COP&region=CO&b_locale=es_ES",
                "intl_locale", "es_ES"
        );
    }

    @Override
    protected String buildSearchUrl(SearchQuery query) {
        String term = query.hasGtin() ? query.gtin() : query.text();
        String slug = URLEncoder.encode(term, StandardCharsets.UTF_8).replace("+", "-");
        return "https://es.aliexpress.com/w/wholesale-" + slug + ".html";
    }

    @Override
    protected List<RawOffer> parseDocument(Document document, SearchQuery query) {
        List<RawOffer> fromInitData = parseInitDataJson(document, query);
        if (!fromInitData.isEmpty()) {
            return fromInitData;
        }
        return parseDomFallback(document, query);
    }

    private List<RawOffer> parseInitDataJson(Document document, SearchQuery query) {
        String html = document.html();
        int itemListIdx = html.indexOf("\"itemList\":");
        if (itemListIdx < 0) {
            return List.of();
        }
        int contentIdx = html.indexOf("\"content\":", itemListIdx);
        if (contentIdx < 0) {
            return List.of();
        }
        int arrayStart = html.indexOf('[', contentIdx);
        String jsonArrayText = extractBalancedJsonArray(html, arrayStart);
        if (jsonArrayText == null) {
            return List.of();
        }
        try {
            JsonArray items = JsonParser.parseString(jsonArrayText).getAsJsonArray();
            List<RawOffer> results = new ArrayList<>();
            for (JsonElement el : items) {
                if (results.size() >= query.limit()) {
                    break;
                }
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject item = el.getAsJsonObject();
                String rawProductId = getString(item, "productId");
                String productId = normalizeAliExpressProductId(rawProductId, "");
                String title = item.has("title") && item.get("title").isJsonObject()
                        ? getString(item.getAsJsonObject("title"), "displayTitle")
                        : "";
                if (productId.isBlank() || title.isBlank()) {
                    continue;
                }

                JsonObject prices = item.has("prices") && item.get("prices").isJsonObject()
                        ? item.getAsJsonObject("prices")
                        : null;
                JsonObject salePrice = (prices != null && prices.has("salePrice") && prices.get("salePrice").isJsonObject())
                        ? prices.getAsJsonObject("salePrice")
                        : null;
                if (salePrice == null || !salePrice.has("minPrice")) {
                    continue;
                }
                BigDecimal amount = extractJsonDecimal(salePrice, "minPrice");
                if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                String currency = resolveCurrency(salePrice, prices);
                if (isWelcomeDealTeaser(item, prices, salePrice, amount, currency)) {
                    continue;
                }

                // Imagen HD
                String imgUrl = "";
                if (item.has("image") && item.get("image").isJsonObject()) {
                    imgUrl = normalizeImageUrl(getString(item.getAsJsonObject("image"), "imgUrl"));
                }

                String url = "https://es.aliexpress.com/item/" + productId + ".html";
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("modalidad", "AliExpress envío internacional (10-15 días)");
                String formatted = getString(salePrice, "formattedPrice");
                if (!formatted.isBlank()) {
                    attrs.put("precio_original_texto", formatted);
                }

                results.add(new RawOffer(
                        storeCode(),
                        "ALI-" + productId,
                        title,
                        url,
                        amount,
                        currency,
                        null,
                        false,
                        null,
                        false,
                        "IN_STOCK",
                        inferBrand(title),
                        productId,
                        null,
                        DataKind.REAL,
                        imgUrl.isBlank() ? List.of() : List.of(imgUrl),
                        attrs,
                        Instant.now()
                ));
            }
            return results;
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    private List<RawOffer> parseDomFallback(Document document, SearchQuery query) {
        List<RawOffer> results = new ArrayList<>();
        Elements cards = document.select("div.search-item-card-wrapper-gallery, a.search-card-item");
        for (Element card : cards) {
            if (results.size() >= query.limit()) {
                break;
            }
            Element titleEl = card.selectFirst("h3, h1");
            if (titleEl == null || titleEl.text().isBlank()) {
                continue;
            }
            Element link = "a".equalsIgnoreCase(card.tagName()) ? card : card.selectFirst("a[href]");
            String rawUrl = link != null ? link.absUrl("href") : "";
            if (rawUrl.isBlank() && link != null) {
                rawUrl = link.attr("href");
                if (rawUrl.startsWith("//")) {
                    rawUrl = "https:" + rawUrl;
                }
            }
            if (rawUrl.isBlank()) {
                continue;
            }

            // 1. Intentar extraer precio firmado en pdp_npi de la URL antes de leer spans concatenados del DOM
            PriceWithCurrency extracted = extractPriceFromPdpNpi(rawUrl);
            if (extracted == null) {
                Element priceEl = selectSalePriceElement(card);
                if (priceEl == null) {
                    continue;
                }
                String rawText = priceEl.text();
                String currency = rawText.toUpperCase(Locale.ROOT).contains("COP") ? "COP" : "USD";
                BigDecimal parsed = parsePrice(rawText, currency);
                if (parsed != null && parsed.compareTo(BigDecimal.ZERO) > 0) {
                    extracted = new PriceWithCurrency(parsed, currency);
                }
            }
            if (extracted == null || isTeaserFloor(extracted.amount(), extracted.currency())) {
                continue;
            }

            String productId = normalizeAliExpressProductId("", rawUrl);
            String cleanUrl = !productId.isBlank()
                    ? "https://es.aliexpress.com/item/" + productId + ".html"
                    : stripQueryParams(rawUrl);
            String externalId = !productId.isBlank()
                    ? "ALI-" + productId
                    : "ALI-" + Math.abs(cleanUrl.hashCode());

            String img = extractImageFromElement(card);
            String cleanTitle = titleEl.text().trim();
            results.add(new RawOffer(
                    storeCode(),
                    externalId,
                    cleanTitle,
                    cleanUrl,
                    extracted.amount(),
                    extracted.currency(),
                    null,
                    false,
                    null,
                    false,
                    "IN_STOCK",
                    inferBrand(cleanTitle),
                    productId.isBlank() ? null : productId,
                    null,
                    DataKind.REAL,
                    img.isBlank() ? List.of() : List.of(img),
                    Map.of("modalidad", "Choice 10-15 días"),
                    Instant.now()
            ));
        }
        return results;
    }

    /**
     * Normaliza el identificador de producto de AliExpress convirtiendo IDs regionales de
     * {@code aliexpress.us} ({@code 32568...}) a su ID global canónico ({@code 10050...}).
     */
    static String normalizeAliExpressProductId(String rawProductId, String rawUrl) {
        if (rawUrl != null && !rawUrl.isBlank()) {
            String decoded = decodeUrlSafe(rawUrl);
            Matcher xObj = X_OBJECT_ID_PATTERN.matcher(decoded);
            if (xObj.find()) {
                return normalizeNumericAliId(xObj.group(1));
            }
        }
        if (rawProductId != null && !rawProductId.isBlank()) {
            return normalizeNumericAliId(rawProductId.trim());
        }
        if (rawUrl != null && !rawUrl.isBlank()) {
            Matcher pathMatcher = ITEM_PATH_ID_PATTERN.matcher(rawUrl);
            if (pathMatcher.find()) {
                return normalizeNumericAliId(pathMatcher.group(1));
            }
        }
        return "";
    }

    private static String normalizeNumericAliId(String candidate) {
        if (!candidate.matches("\\d+")) {
            return candidate;
        }
        try {
            long numeric = Long.parseLong(candidate);
            if (numeric > US_ITEM_ID_OFFSET) {
                return Long.toString(numeric - US_ITEM_ID_OFFSET);
            }
        } catch (NumberFormatException ignored) {
            // Conservar representación original si excede Long
        }
        return candidate;
    }

    private Element selectSalePriceElement(Element card) {
        Element saleDiv = card.selectFirst("div[class*='price-sale']");
        if (saleDiv != null) {
            return saleDiv;
        }
        for (Element candidate : card.select("[class*='price-current'], span[class*='price-sale'], span[class*='price']")) {
            String cls = candidate.className().toLowerCase(Locale.ROOT);
            if (cls.contains("original") || cls.contains("discount") || cls.contains("off")) {
                continue;
            }
            if (candidate.closest("del, s") != null) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    private PriceWithCurrency extractPriceFromPdpNpi(String rawUrl) {
        String decoded = decodeUrlSafe(rawUrl);
        Matcher matcher = PDP_NPI_PRICE_PATTERN.matcher(decoded);
        if (!matcher.find()) {
            return null;
        }
        String currency = matcher.group(1).toUpperCase(Locale.ROOT);
        try {
            BigDecimal sale = new BigDecimal(matcher.group(3));
            if (sale.compareTo(BigDecimal.ZERO) > 0) {
                return new PriceWithCurrency(sale, currency);
            }
        } catch (NumberFormatException ignored) {
            // Ignorar y continuar con parseo DOM
        }
        return null;
    }

    private boolean isWelcomeDealTeaser(
            JsonObject item,
            JsonObject prices,
            JsonObject salePrice,
            BigDecimal amount,
            String currency
    ) {
        if (isTeaserFloor(amount, currency)) {
            return true;
        }
        String priceMeta = (salePrice.toString() + " " + (item.has("sellingPoints") ? item.get("sellingPoints").toString() : ""))
                .toLowerCase(Locale.ROOT);
        if (priceMeta.contains("new_user") || priceMeta.contains("newuser")
                || priceMeta.contains("welcome deal") || priceMeta.contains("bienvenida")) {
            return true;
        }
        JsonObject origObj = (prices != null && prices.has("originalPrice") && prices.get("originalPrice").isJsonObject())
                ? prices.getAsJsonObject("originalPrice")
                : null;
        BigDecimal orig = extractJsonDecimal(origObj, "minPrice");
        if (orig != null && orig.compareTo(amount.multiply(new BigDecimal("3"))) >= 0) {
            if ("COP".equalsIgnoreCase(currency) && amount.compareTo(WELCOME_RATIO_CAP_COP) <= 0) {
                return true;
            }
            if ("USD".equalsIgnoreCase(currency) && amount.compareTo(WELCOME_RATIO_CAP_USD) <= 0) {
                return true;
            }
        }
        return false;
    }

    private boolean isTeaserFloor(BigDecimal amount, String currency) {
        if ("COP".equalsIgnoreCase(currency)) {
            return amount.compareTo(WELCOME_FLOOR_COP) <= 0;
        }
        if ("USD".equalsIgnoreCase(currency)) {
            return amount.compareTo(WELCOME_FLOOR_USD) <= 0;
        }
        return false;
    }

    private String resolveCurrency(JsonObject salePrice, JsonObject prices) {
        String code = getString(salePrice, "currencyCode").toUpperCase(Locale.ROOT);
        if (code.matches("[A-Z]{3}")) {
            return code;
        }
        String formatted = getString(salePrice, "formattedPrice").toUpperCase(Locale.ROOT);
        if (formatted.contains("COP") || formatted.contains("COL")) {
            return "COP";
        }
        if (formatted.contains("EUR") || formatted.contains("€")) {
            return "EUR";
        }
        if (prices != null && prices.has("originalPrice") && prices.get("originalPrice").isJsonObject()) {
            String origCode = getString(prices.getAsJsonObject("originalPrice"), "currencyCode").toUpperCase(Locale.ROOT);
            if (origCode.matches("[A-Z]{3}")) {
                return origCode;
            }
        }
        return "USD";
    }

    private BigDecimal extractJsonDecimal(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            return obj.get(key).getAsBigDecimal();
        } catch (NumberFormatException ex) {
            return parsePrice(obj.get(key).getAsString(), "USD");
        }
    }

    private String extractBalancedJsonArray(String text, int startIdx) {
        if (startIdx < 0 || startIdx >= text.length() || text.charAt(startIdx) != '[') {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        int limit = Math.min(text.length(), startIdx + 2_000_000);
        for (int i = startIdx; i < limit; i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else {
                if (c == '"') {
                    inString = true;
                } else if (c == '[') {
                    depth++;
                } else if (c == ']') {
                    depth--;
                    if (depth == 0) {
                        return text.substring(startIdx, i + 1);
                    }
                }
            }
        }
        return null;
    }

    private static String decodeUrlSafe(String rawUrl) {
        try {
            return URLDecoder.decode(rawUrl, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return rawUrl;
        }
    }

    private static String stripQueryParams(String rawUrl) {
        int qIdx = rawUrl.indexOf('?');
        return qIdx > 0 ? rawUrl.substring(0, qIdx) : rawUrl;
    }

    private String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
    }

    private String inferBrand(String title) {
        String first = title.split("\\s+")[0].replaceAll("[^A-Za-z0-9-]", "");
        return first.length() >= 2 ? first : null;
    }

    private record PriceWithCurrency(BigDecimal amount, String currency) {
    }
}
