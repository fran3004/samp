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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Conector de scraping respetuoso para AliExpress Choice ({@code ALIEXPRESS_CO}).
 *
 * <p>Respeta {@code robots.txt} (ruta permitida {@code /w/wholesale-*.html}) y extrae
 * prioritariamente el catálogo estructurado {@code itemList.content[]} embebido en
 * {@code _init_data_} con precio real (COP o USD), título, ID de producto e imagen HD.
 */
@Component
public class AliExpressScraperConnector extends ScrapingStoreConnector {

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
        int contentIdx = html.indexOf("\"content\":[", itemListIdx);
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
                String productId = getString(item, "productId");
                String title = item.has("title") && item.get("title").isJsonObject()
                        ? getString(item.getAsJsonObject("title"), "displayTitle")
                        : "";
                if (productId.isBlank() || title.isBlank()) {
                    continue;
                }

                // Precio y moneda (AliExpress entrega COP cuando geolocaliza Colombia, o USD)
                JsonObject prices = item.has("prices") && item.get("prices").isJsonObject()
                        ? item.getAsJsonObject("prices")
                        : null;
                JsonObject salePrice = (prices != null && prices.has("salePrice") && prices.get("salePrice").isJsonObject())
                        ? prices.getAsJsonObject("salePrice")
                        : null;
                if (salePrice == null || !salePrice.has("minPrice")) {
                    continue;
                }
                BigDecimal amount = salePrice.get("minPrice").getAsBigDecimal();
                if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                String currency = getString(salePrice, "currencyCode");
                if (currency.length() != 3) {
                    currency = "USD";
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
                        currency.toUpperCase(),
                        null,
                        false,
                        null,
                        false,
                        "IN_STOCK",
                        inferBrand(title),
                        productId,
                        query.hasGtin() ? query.gtin() : null,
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
            Element priceEl = card.selectFirst("div[class*='price-sale'], span[class*='price']");
            if (titleEl == null || priceEl == null) {
                continue;
            }
            String currency = priceEl.text().toUpperCase().contains("COP") ? "COP" : "USD";
            BigDecimal price = parsePrice(priceEl.text(), currency);
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            Element link = "a".equalsIgnoreCase(card.tagName()) ? card : card.selectFirst("a[href]");
            String url = link != null ? link.absUrl("href") : "";
            if (url.isBlank()) {
                continue;
            }
            String img = extractImageFromElement(card);
            results.add(new RawOffer(
                    storeCode(),
                    "ALI-" + Math.abs(url.hashCode()),
                    titleEl.text().trim(),
                    url,
                    price,
                    currency,
                    null,
                    false,
                    null,
                    false,
                    "IN_STOCK",
                    inferBrand(titleEl.text().trim()),
                    null,
                    query.hasGtin() ? query.gtin() : null,
                    DataKind.REAL,
                    img.isBlank() ? List.of() : List.of(img),
                    Map.of("modalidad", "Choice 10-15 días"),
                    Instant.now()
            ));
        }
        return results;
    }

    private String extractBalancedJsonArray(String text, int startIdx) {
        if (startIdx < 0 || startIdx >= text.length() || text.charAt(startIdx) != '[') {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        int limit = Math.min(text.length(), startIdx + 450_000);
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
}
