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
 * Conector de scraping respetuoso para Falabella Colombia ({@code FALABELLA_CO}).
 *
 * <p>Falabella Colombia autoriza el rastreo en su {@code robots.txt} ({@code Disallow:}).
 * Extrae prioritariamente el JSON estructurado SSR ({@code __NEXT_DATA__}) con título, marca,
 * SKU único, URL real del producto, precios vigentes, disponibilidad e imágenes HD ({@code mediaUrls}),
 * con respaldo DOM para fragmentos HTML.
 */
@Component
public class FalabellaScraperConnector extends ScrapingStoreConnector {

    public FalabellaScraperConnector(
            RobotsPolicy robotsPolicy,
            @Value("${samp.scraper.user-agent:SAMPBot/1.0}") String userAgent
    ) {
        super(robotsPolicy, userAgent);
    }

    @Override
    public String storeCode() {
        return "FALABELLA_CO";
    }

    @Override
    protected String buildSearchUrl(SearchQuery query) {
        String term = query.hasGtin() ? query.gtin() : query.text();
        return "https://www.falabella.com.co/falabella-co/search?Ntt=" + URLEncoder.encode(term, StandardCharsets.UTF_8);
    }

    @Override
    protected List<RawOffer> parseDocument(Document document, SearchQuery query) {
        List<RawOffer> fromNextData = parseNextDataJson(document, query);
        if (!fromNextData.isEmpty()) {
            return fromNextData;
        }
        return parseDomFallback(document, query);
    }

    private List<RawOffer> parseNextDataJson(Document document, SearchQuery query) {
        Element script = document.selectFirst("script#__NEXT_DATA__");
        if (script == null) {
            return List.of();
        }
        String rawJson = script.data();
        if (rawJson == null || rawJson.isBlank()) {
            rawJson = script.html();
        }
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            JsonObject root = JsonParser.parseString(rawJson).getAsJsonObject();
            JsonObject pageProps = root.has("props") && root.get("props").isJsonObject()
                    ? root.getAsJsonObject("props").getAsJsonObject("pageProps")
                    : null;
            if (pageProps == null || !pageProps.has("results") || !pageProps.get("results").isJsonArray()) {
                return List.of();
            }
            JsonArray items = pageProps.getAsJsonArray("results");
            List<RawOffer> results = new ArrayList<>();

            for (JsonElement el : items) {
                if (results.size() >= query.limit()) {
                    break;
                }
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject item = el.getAsJsonObject();
                String title = getString(item, "displayName");
                String skuId = getString(item, "skuId");
                String productId = getString(item, "productId");
                String brand = getString(item, "brand");
                String url = normalizeProductUrl(getString(item, "url"));
                BigDecimal price = extractBestPrice(item);

                if (title.isBlank() || price == null || price.compareTo(BigDecimal.ZERO) <= 0 || url.isBlank()) {
                    continue;
                }

                List<String> images = extractMediaUrls(item);
                String externalId = !skuId.isBlank() ? "FAL-" + skuId : (!productId.isBlank() ? "FAL-" + productId : "FAL-" + Math.abs(url.hashCode()));

                boolean freePickup = hasFreeStorePickup(item);
                BigDecimal shippingCost = freePickup ? BigDecimal.ZERO : null;
                boolean shippingKnown = freePickup;

                Map<String, String> attrs = new LinkedHashMap<>();
                String seller = getString(item, "sellerName");
                if (!seller.isBlank()) {
                    attrs.put("vendedor", seller);
                }
                attrs.put("retiro_tienda", freePickup ? "Retiro gratis en tienda" : "Envío calculado al finalizar");
                if (!brand.isBlank()) {
                    attrs.put("marca", brand);
                }
                String rating = getString(item, "rating");
                if (!rating.isBlank()) {
                    attrs.put("calificacion", rating);
                }

                results.add(new RawOffer(
                        storeCode(),
                        externalId,
                        title,
                        url,
                        price,
                        "COP",
                        shippingCost,
                        shippingKnown,
                        BigDecimal.ZERO,
                        true,
                        "IN_STOCK",
                        brand.isBlank() ? null : brand,
                        skuId.isBlank() ? null : skuId,
                        null,
                        DataKind.REAL,
                        images,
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
        Elements cards = document.select("div.search-results-4-grid a.pod-link, div[data-pod]");
        for (Element card : cards) {
            if (results.size() >= query.limit()) {
                break;
            }
            Element titleEl = card.selectFirst("b.pod-subTitle, span.pod-subTitle");
            Element brandEl = card.selectFirst("b.pod-title, span.pod-title");
            Element priceEl = card.selectFirst("li[data-internet-price], li[data-event-price], span.copy10");
            if (titleEl == null || priceEl == null) {
                continue;
            }
            String rawAttrPrice = priceEl.hasAttr("data-internet-price")
                    ? priceEl.attr("data-internet-price")
                    : (priceEl.hasAttr("data-event-price") ? priceEl.attr("data-event-price") : priceEl.text());
            BigDecimal price = parsePrice(rawAttrPrice.isBlank() ? priceEl.text() : rawAttrPrice, "COP");
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            Element linkEl = "a".equalsIgnoreCase(card.tagName()) ? card : card.selectFirst("a[href]");
            String url = linkEl != null ? normalizeProductUrl(linkEl.absUrl("href")) : "";
            if (url.isBlank()) {
                continue;
            }
            String img = extractImageFromElement(card);
            String brand = brandEl != null ? brandEl.text().trim() : null;

            results.add(new RawOffer(
                    storeCode(),
                    "FAL-" + Math.abs(url.hashCode()),
                    titleEl.text().trim(),
                    url,
                    price,
                    "COP",
                    null,
                    false,
                    BigDecimal.ZERO,
                    true,
                    "IN_STOCK",
                    (brand == null || brand.isBlank()) ? null : brand,
                    null,
                    null,
                    DataKind.REAL,
                    img.isBlank() ? List.of() : List.of(img),
                    Map.of("retiro_tienda", "Consultar retiro en sucursal"),
                    Instant.now()
            ));
        }
        return results;
    }

    private BigDecimal extractBestPrice(JsonObject item) {
        if (!item.has("prices") || !item.get("prices").isJsonArray()) {
            return null;
        }
        BigDecimal bestPublic = null;
        BigDecimal bestCardOnly = null;
        for (JsonElement pEl : item.getAsJsonArray("prices")) {
            if (!pEl.isJsonObject()) {
                continue;
            }
            JsonObject pObj = pEl.getAsJsonObject();
            boolean crossed = pObj.has("crossed") && pObj.get("crossed").getAsBoolean();
            if (crossed) {
                continue;
            }
            String type = getString(pObj, "type").toLowerCase();
            boolean cmrExclusive = type.contains("cmr");
            if (pObj.has("price") && pObj.get("price").isJsonArray() && !pObj.getAsJsonArray("price").isEmpty()) {
                BigDecimal parsed = parsePrice(pObj.getAsJsonArray("price").get(0).getAsString(), "COP");
                if (parsed != null && parsed.compareTo(BigDecimal.ZERO) > 0) {
                    if (cmrExclusive) {
                        if (bestCardOnly == null || parsed.compareTo(bestCardOnly) < 0) {
                            bestCardOnly = parsed;
                        }
                    } else {
                        if (bestPublic == null || parsed.compareTo(bestPublic) < 0) {
                            bestPublic = parsed;
                        }
                    }
                }
            }
        }
        return bestPublic != null ? bestPublic : bestCardOnly;
    }

    private List<String> extractMediaUrls(JsonObject item) {
        List<String> urls = new ArrayList<>();
        if (item.has("mediaUrls") && item.get("mediaUrls").isJsonArray()) {
            for (JsonElement m : item.getAsJsonArray("mediaUrls")) {
                if (urls.size() >= 3) {
                    break;
                }
                if (m.isJsonPrimitive()) {
                    String clean = normalizeImageUrl(m.getAsString());
                    if (!clean.isBlank()) {
                        urls.add(clean);
                    }
                }
            }
        }
        if (urls.isEmpty() && item.has("media") && item.get("media").isJsonObject()) {
            JsonObject media = item.getAsJsonObject("media");
            String id = getString(media, "id");
            if (!id.isBlank()) {
                String built = normalizeImageUrl("https://media.falabella.com.co/falabellaCO/" + id + "/public");
                if (!built.isBlank()) {
                    urls.add(built);
                }
            }
        }
        return urls;
    }

    private boolean hasFreeStorePickup(JsonObject item) {
        if (item.has("availability") && item.get("availability").isJsonObject()) {
            String pickup = getString(item.getAsJsonObject("availability"), "pickUpFromStoreShipping");
            if (!pickup.isBlank()) {
                return true;
            }
        }
        return false;
    }

    private String normalizeProductUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "";
        }
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("/")) {
            return "https://www.falabella.com.co" + trimmed;
        }
        return trimmed.startsWith("http://") || trimmed.startsWith("https://") ? trimmed : "";
    }

    private String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
    }
}
