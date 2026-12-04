package co.edu.upc.samp.servicios.conectores;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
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
 * Conector de scraping respetuoso para Amazon con envío a Colombia ({@code AMAZON_CO}).
 *
 * <p>Respeta {@code robots.txt}, detecta captcha/bloqueos sin evadirlos y extrae ASIN, título,
 * URL directa del producto, precio real (USD o COP) e imagen HD ({@code img.s-image}).
 */
@Component
public class AmazonScraperConnector extends ScrapingStoreConnector {

    public AmazonScraperConnector(
            RobotsPolicy robotsPolicy,
            @Value("${samp.scraper.user-agent:SAMPBot/1.0}") String userAgent
    ) {
        super(robotsPolicy, userAgent);
    }

    @Override
    public String storeCode() {
        return "AMAZON_CO";
    }

    @Override
    protected String buildSearchUrl(SearchQuery query) {
        String term = query.hasGtin() ? query.gtin() : query.text();
        return "https://www.amazon.com/s?k=" + URLEncoder.encode(term, StandardCharsets.UTF_8);
    }

    @Override
    protected List<RawOffer> parseDocument(Document document, SearchQuery query) {
        List<RawOffer> results = new ArrayList<>();
        Elements cards = document.select("div[data-component-type='s-search-result']");
        for (Element card : cards) {
            if (results.size() >= query.limit()) {
                break;
            }
            String asin = card.attr("data-asin").trim();
            Element titleEl = card.selectFirst("h2 span, h2 a span, h2");
            Element linkEl = card.selectFirst("a.a-link-normal[href*='/dp/'], h2 a[href], a[href*='/dp/']");
            if (titleEl == null || linkEl == null) {
                continue;
            }
            String title = titleEl.text().trim();
            if (title.isBlank()) {
                continue;
            }

            PriceExtracted extractedPrice = extractAmazonPrice(card);
            if (extractedPrice == null || extractedPrice.amount().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            String url = linkEl.absUrl("href");
            if (url.isBlank()) {
                String href = linkEl.attr("href");
                url = href.startsWith("/") ? "https://www.amazon.com" + href : href;
            }
            if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                continue;
            }

            String imgUrl = extractImageFromElement(card);
            boolean freeEligible = "USD".equals(extractedPrice.currency())
                    && extractedPrice.amount().compareTo(new BigDecimal("35.00")) >= 0;

            String brand = inferBrand(card, title);
            Map<String, String> attrs = new LinkedHashMap<>();
            attrs.put("envio_colombia", freeEligible ? "Elegible envío gratis a Colombia (>$35 USD)" : "Desconocido");
            if (!asin.isBlank()) {
                attrs.put("asin", asin);
            }

            results.add(new RawOffer(
                    storeCode(),
                    asin.isBlank() ? "AMZ-" + Math.abs(url.hashCode()) : asin,
                    title,
                    url,
                    extractedPrice.amount(),
                    extractedPrice.currency(),
                    freeEligible ? BigDecimal.ZERO : null,
                    freeEligible,
                    null,
                    false,
                    "IN_STOCK",
                    brand,
                    asin.isBlank() ? null : asin,
                    null,
                    DataKind.REAL,
                    imgUrl.isBlank() ? List.of() : List.of(imgUrl),
                    attrs,
                    Instant.now()
            ));
        }
        return results;
    }

    private PriceExtracted extractAmazonPrice(Element card) {
        Element offscreen = card.selectFirst(
                "span.a-price:not([data-a-strike='true']):not(.a-text-price) span.a-offscreen"
        );
        if (offscreen == null) {
            offscreen = card.selectFirst("span.a-price:not([data-a-strike='true']) span.a-offscreen");
        }
        if (offscreen != null) {
            String raw = offscreen.text().trim();
            String currency = raw.toUpperCase().contains("COP") ? "COP" : "USD";
            BigDecimal amount = parsePrice(raw, currency);
            if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                return new PriceExtracted(amount, currency);
            }
        }
        Element priceBox = card.selectFirst("span.a-price:not([data-a-strike='true']):not(.a-text-price)");
        if (priceBox == null) {
            priceBox = card.selectFirst("span.a-price:not([data-a-strike='true'])");
        }
        if (priceBox != null) {
            Element whole = priceBox.selectFirst("span.a-price-whole");
            if (whole != null) {
                Element fraction = priceBox.selectFirst("span.a-price-fraction");
                Element symbol = priceBox.selectFirst("span.a-price-symbol");
                String currency = (symbol != null && symbol.text().toUpperCase().contains("COP")) ? "COP" : "USD";
                String wholeDigits = whole.text().replaceAll("[^0-9]", "");
                String fracDigits = fraction != null ? fraction.text().replaceAll("[^0-9]", "") : "";
                if (!wholeDigits.isEmpty()) {
                    String combined = fracDigits.isEmpty() ? wholeDigits : (wholeDigits + "." + fracDigits);
                    try {
                        BigDecimal amount = new BigDecimal(combined);
                        if (amount.compareTo(BigDecimal.ZERO) > 0) {
                            return new PriceExtracted(amount, currency);
                        }
                    } catch (NumberFormatException ignored) {
                        // Continuar si el fragmento numérico no es válido
                    }
                }
            }
        }
        return null;
    }

    private String inferBrand(Element card, String title) {
        Element brandEl = card.selectFirst("h5.s-line-clamp-1 span, span.a-size-base-plus.a-color-base");
        if (brandEl != null && !brandEl.text().isBlank() && brandEl.text().trim().length() <= 30) {
            return brandEl.text().trim();
        }
        String firstWord = title.split("\\s+")[0].replaceAll("[^A-Za-z0-9-]", "");
        return firstWord.length() >= 2 ? firstWord : null;
    }

    private record PriceExtracted(BigDecimal amount, String currency) {
    }
}
