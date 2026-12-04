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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conector de scraping respetuoso para Mercado Libre Colombia ({@code MERCADOLIBRE_CO}).
 *
 * <p>Extrae siempre el precio vigente actual ({@code poly-price__current} /
 * {@code ui-search-price__second-line}), ignorando precios anteriores tachados
 * ({@code andes-money-amount--previous}) y montos mensuales de cuotas.
 */
@Component
public class MercadoLibreScraperConnector extends ScrapingStoreConnector {

    private static final Pattern MCO_ID_PATTERN = Pattern.compile("(MCO-?\\d{6,14})", Pattern.CASE_INSENSITIVE);

    public MercadoLibreScraperConnector(
            RobotsPolicy robotsPolicy,
            @Value("${samp.scraper.user-agent:SAMPBot/1.0}") String userAgent
    ) {
        super(robotsPolicy, userAgent);
    }

    @Override
    public String storeCode() {
        return "MERCADOLIBRE_CO";
    }

    @Override
    protected String buildSearchUrl(SearchQuery query) {
        String term = query.hasGtin() ? query.gtin() : query.text();
        String encoded = URLEncoder.encode(term, StandardCharsets.UTF_8).replace("+", "-");
        return "https://listado.mercadolibre.com.co/" + encoded;
    }

    @Override
    protected List<RawOffer> parseDocument(Document document, SearchQuery query) {
        List<RawOffer> results = new ArrayList<>();
        Elements cards = document.select("li.ui-search-layout__item, div.poly-card");
        int index = 0;
        for (Element card : cards) {
            if (index >= query.limit()) {
                break;
            }
            Element titleLink = card.selectFirst("a.poly-component__title, a.ui-search-link__title-card, h2 a");
            Element priceEl = selectCurrentPriceFraction(card);
            if (titleLink == null || priceEl == null) {
                continue;
            }
            BigDecimal price = parsePrice(priceEl.text(), "COP");
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            String url = titleLink.absUrl("href");
            if (url.isBlank()) {
                url = titleLink.attr("href");
            }
            if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                continue;
            }
            String cleanUrl = stripFragmentAndTracking(url);
            String externalId = extractMcoId(cleanUrl);
            String imgUrl = extractImageFromElement(card);
            boolean freeShipping = card.text().toLowerCase(Locale.ROOT).contains("envío gratis");

            results.add(new RawOffer(
                    storeCode(),
                    externalId,
                    titleLink.text().trim(),
                    cleanUrl,
                    price,
                    "COP",
                    freeShipping ? BigDecimal.ZERO : null,
                    freeShipping,
                    BigDecimal.ZERO,
                    true,
                    "IN_STOCK",
                    null,
                    null,
                    null,
                    DataKind.REAL,
                    imgUrl.isBlank() ? List.of() : List.of(imgUrl),
                    Map.of("envio", freeShipping ? "Gratis" : "Desconocido"),
                    Instant.now()
            ));
            index++;
        }
        return results;
    }

    private Element selectCurrentPriceFraction(Element card) {
        Element explicitCurrent = card.selectFirst(
                "div.poly-price__current span.andes-money-amount__fraction, "
                        + "div.ui-search-price__second-line span.andes-money-amount__fraction"
        );
        if (explicitCurrent != null) {
            return explicitCurrent;
        }
        for (Element fraction : card.select("span.andes-money-amount__fraction")) {
            if (fraction.closest("s, del, .andes-money-amount--previous, .poly-price__installments, "
                    + "[class*='installment'], [class*='original']") != null) {
                continue;
            }
            return fraction;
        }
        return null;
    }

    private String extractMcoId(String url) {
        Matcher matcher = MCO_ID_PATTERN.matcher(url);
        if (matcher.find()) {
            return matcher.group(1).toUpperCase(Locale.ROOT).replace("-", "");
        }
        return "ML-" + Math.abs(url.hashCode());
    }

    private String stripFragmentAndTracking(String url) {
        int hashIdx = url.indexOf('#');
        String withoutHash = hashIdx > 0 ? url.substring(0, hashIdx) : url;
        int qIdx = withoutHash.indexOf('?');
        return qIdx > 0 ? withoutHash.substring(0, qIdx) : withoutHash;
    }
}
