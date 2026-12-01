package co.edu.upc.samp;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.Money;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.servicios.BarcodeAndVisionService;
import co.edu.upc.samp.servicios.BuyOrWaitAdvisor;
import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.PriceCalculator;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.conectores.AliExpressScraperConnector;
import co.edu.upc.samp.servicios.conectores.AmazonScraperConnector;
import co.edu.upc.samp.servicios.conectores.CatalogFallbackConnector;
import co.edu.upc.samp.servicios.conectores.ConnectorSelector;
import co.edu.upc.samp.servicios.conectores.FalabellaScraperConnector;
import co.edu.upc.samp.servicios.conectores.MercadoLibreScraperConnector;
import co.edu.upc.samp.servicios.conectores.RobotsPolicy;
import co.edu.upc.samp.servicios.conectores.SuccessRatePolicy;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import co.edu.upc.samp.servicios.emparejamiento.BrandModelMatchStrategy;
import co.edu.upc.samp.servicios.emparejamiento.GtinMatchStrategy;
import co.edu.upc.samp.servicios.emparejamiento.ProductMatcher;
import co.edu.upc.samp.servicios.emparejamiento.TextSimilarityMatchStrategy;
import co.edu.upc.samp.servicios.ia.GeminiAiProvider;
import co.edu.upc.samp.servicios.ingesta.DataQualityValidator;
import co.edu.upc.samp.servicios.ingesta.OfferNormalizer;
import co.edu.upc.samp.servicios.ingesta.ScrapeOrchestrator;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas unitarias de la Prioridad 2: validación de calidad de datos, tasas de cambio dinámicas,
 * orquestador de ingesta ({@link ScrapeOrchestrator}) y decodificación real de códigos de barras
 * con ZXing ({@link BarcodeAndVisionService}).
 */
class IngestionAndScannerTest {

    @Test
    void dataQualityValidatorShouldComputeCompletenessAndDetectOutliersOrMissingFields() {
        DataQualityValidator validator = new DataQualityValidator();

        RawOffer complete = new RawOffer(
                "MERCADOLIBRE_CO", "MCO-1", "Sony WH-1000XM5", "https://www.mercadolibre.com.co/p/1",
                new BigDecimal("1349900"), "COP", BigDecimal.ZERO, true, BigDecimal.ZERO, true,
                "IN_STOCK", "Sony", "WH-1000XM5", "0027242923232", DataKind.DEMO,
                List.of("https://example.com/xm5.jpg"), Map.of(), Instant.now()
        );
        var okReport = validator.validate(complete);
        assertThat(okReport.acceptable()).isTrue();
        assertThat(okReport.parseStatus()).isEqualTo("OK");
        assertThat(okReport.completenessPct()).isEqualByComparingTo("100.00");
        assertThat(okReport.issues()).isEmpty();

        RawOffer partial = new RawOffer(
                "ALIEXPRESS_CO", "ALI-1", "Mouse G502", "https://es.aliexpress.com/item/1.html",
                new BigDecimal("36.50"), "USD", null, false, null, false,
                "IN_STOCK", "Logitech", "G502", null, DataKind.DEMO, List.of(), Map.of(), Instant.now()
        );
        var partialReport = validator.validate(partial);
        assertThat(partialReport.acceptable()).isTrue();
        assertThat(partialReport.parseStatus()).isEqualTo("PARTIAL");
        assertThat(partialReport.completenessPct().doubleValue()).isLessThan(80.0);
        assertThat(partialReport.issues()).hasSize(3);
        assertThat(partialReport.issues()).anyMatch(i -> "image_url".equals(i.field()) && "MISSING".equals(i.issueType()));

        RawOffer outlier = new RawOffer(
                "TEMU_CO", "T-9", "Precio absurdo", "https://www.temu.com/co/x",
                new BigDecimal("9999999999"), "COP", BigDecimal.ZERO, true, BigDecimal.ZERO, true,
                "IN_STOCK", null, null, null, DataKind.DEMO, List.of(), Map.of(), Instant.now()
        );
        var failedReport = validator.validate(outlier);
        assertThat(failedReport.acceptable()).isFalse();
        assertThat(failedReport.parseStatus()).isEqualTo("FAILED");
    }

    @Test
    void exchangeRateServiceShouldParseRatesAndFeedPriceCalculatorDynamically() {
        ExchangeRateService rateService = new ExchangeRateService();
        String mockApiJson = "{\"result\":\"success\",\"rates\":{\"COP\":4100.50,\"EUR\":0.92}}";

        var snapshot = rateService.parseAndPersistRates(mockApiJson, "open.er-api.com");
        assertThat(snapshot.rate()).isEqualByComparingTo("4100.500000");
        assertThat(snapshot.source()).isEqualTo("open.er-api.com");

        PriceCalculator calculator = new PriceCalculator(rateService);
        Money converted = calculator.convert(new Money(new BigDecimal("10.00"), "USD"), "COP", null);
        assertThat(converted.getAmount()).isEqualByComparingTo("41005.00");
    }

    @Test
    void scrapeOrchestratorShouldRunStoreWithFallbackAndRecordExecutionSummary() {
        ExchangeRateService rateService = new ExchangeRateService();
        PriceCalculator calculator = new PriceCalculator(rateService);
        CatalogFallbackConnector fallback = new CatalogFallbackConnector();
        ConnectorSelector selector = new ConnectorSelector(new SuccessRatePolicy(), List.of(), fallback, null);
        SearchService searchService = new SearchService(
                List.of(),
                fallback,
                calculator,
                new ProductMatcher(List.of(
                        new GtinMatchStrategy(),
                        new BrandModelMatchStrategy(),
                        new TextSimilarityMatchStrategy()
                )),
                new BuyOrWaitAdvisor()
        );

        ScrapeOrchestrator orchestrator = new ScrapeOrchestrator(
                selector,
                new DataQualityValidator(),
                new OfferNormalizer(calculator),
                rateService,
                searchService
        );

        Store meli = new Store("MERCADOLIBRE_CO", "CO", "Mercado Libre Colombia",
                "https://www.mercadolibre.com.co", "COP", DataKind.DEMO);
        var summary = orchestrator.runForStore(meli, List.of("Sony WH-1000XM5", "3017620422003"), "MANUAL", "LOCAL");

        assertThat(summary.status()).isEqualTo("SUCCESS");
        assertThat(summary.itemsFetched()).isGreaterThanOrEqualTo(2);
        assertThat(summary.completenessPct().doubleValue()).isGreaterThanOrEqualTo(80.0);
        assertThat(orchestrator.recentExecutions()).isNotEmpty();

        // Probar ingesta paralela asíncrona con progreso real (0 -> 100%)
        var initial = orchestrator.startAsyncRun(List.of("Sony WH-1000XM5"), "MANUAL", "LOCAL");
        assertThat(initial.jobId()).isNotBlank();
        assertThat(initial.totalSteps()).isEqualTo(6);

        long deadline = System.currentTimeMillis() + 10_000;
        ScrapeOrchestrator.IngestionProgress current = orchestrator.getCurrentProgress();
        while (current.running() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            current = orchestrator.getCurrentProgress();
        }
        assertThat(current.running()).isFalse();
        assertThat(current.status()).isEqualTo("COMPLETED");
        assertThat(current.percent()).isEqualTo(100);
        assertThat(current.stores()).hasSize(5);
    }

    @Test
    void barcodeAndVisionServiceShouldDecodeRealEan13ImageUsingZxing() throws Exception {
        CatalogFallbackConnector fallback = new CatalogFallbackConnector();
        SearchService searchService = new SearchService(
                List.of(new MercadoLibreScraperConnector(new RobotsPolicy(), "SAMPTest/1.0")),
                fallback,
                new PriceCalculator(),
                new ProductMatcher(List.of(new GtinMatchStrategy())),
                new BuyOrWaitAdvisor()
        );
        BarcodeAndVisionService service = new BarcodeAndVisionService(
                searchService, new GeminiAiProvider("", "gemini-3.1-flash-lite"));

        // Generar una imagen PNG real de código de barras EAN-13 (Nutella: 3017620422003)
        BitMatrix matrix = new MultiFormatWriter().encode("3017620422003", BarcodeFormat.EAN_13, 360, 140);
        BufferedImage barcodeImage = MatrixToImageWriter.toBufferedImage(matrix);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(barcodeImage, "png", baos);
        byte[] pngBytes = baos.toByteArray();

        assertThat(service.decodeBarcode(pngBytes)).contains("3017620422003");

        var visualResult = service.searchByPhoto(pngBytes, "image/png", "barcode.png", "COP");
        assertThat(visualResult.barcodeDetected()).isTrue();
        assertThat(visualResult.detectedCode()).isEqualTo("3017620422003");
        assertThat(visualResult.matches()).isNotEmpty();
        assertThat(visualResult.matches().getFirst().canonicalTitle()).containsIgnoringCase("Nutella");
    }

    @Test
    void storeParsersShouldExtractRealPricesBrandsAndHdImagesFromFalabellaAmazonAndAliExpress() throws Exception {
        RobotsPolicy robots = new RobotsPolicy();
        String ua = "SAMPTest/1.0";

        // 1. Falabella __NEXT_DATA__ JSON
        String falabellaHtml = """
                <html><body><script id="__NEXT_DATA__" type="application/json">
                {"props":{"pageProps":{"results":[
                  {"skuId":"71325049","displayName":"Audífonos Sony WH-1000XM5","brand":"SONY",
                   "url":"https://www.falabella.com.co/falabella-co/product/44561913/sony-xm5",
                   "mediaUrls":["https://media.falabella.com.co/falabellaCO/71325049_1/public"],
                   "prices":[{"type":"internetPrice","crossed":false,"price":["949.900"]},
                             {"type":"normalPrice","crossed":true,"price":["1.799.900"]}],
                   "sellerName":"Falabella"}
                ]}}}</script></body></html>
                """;
        var falParser = new FalabellaScraperConnector(robots, ua) {
            public List<RawOffer> testParse(Document doc, SearchQuery q) {
                return parseDocument(doc, q);
            }
        };
        List<RawOffer> falOffers = falParser.testParse(Jsoup.parse(falabellaHtml), SearchQuery.byText("Sony"));
        assertThat(falOffers).hasSize(1);
        assertThat(falOffers.getFirst().price()).isEqualByComparingTo("949900");
        assertThat(falOffers.getFirst().brand()).isEqualTo("SONY");
        assertThat(falOffers.getFirst().dataKind()).isEqualTo(DataKind.REAL);
        assertThat(falOffers.getFirst().imageUrls()).containsExactly("https://media.falabella.com.co/falabellaCO/71325049_1/public");

        // 2. Amazon DOM (a > h2 > span + s-image + a-price)
        String amazonHtml = """
                <html><body>
                <div data-component-type="s-search-result" data-asin="B07GBZ4Q68">
                  <img class="s-image" src="https://m.media-amazon.com/images/I/61ZCKIYRU6L._AC_UY218_.jpg"/>
                  <a class="a-link-normal" href="/Logitech-G502/dp/B07GBZ4Q68">
                    <h2><span>Logitech G502 HERO Gaming Mouse</span></h2>
                  </a>
                  <span class="a-price"><span class="a-offscreen">$39.99</span></span>
                </div>
                </body></html>
                """;
        var amzParser = new AmazonScraperConnector(robots, ua) {
            public List<RawOffer> testParse(Document doc, SearchQuery q) {
                return parseDocument(doc, q);
            }
        };
        List<RawOffer> amzOffers = amzParser.testParse(Jsoup.parse(amazonHtml, "https://www.amazon.com"), SearchQuery.byText("Logitech"));
        assertThat(amzOffers).hasSize(1);
        assertThat(amzOffers.getFirst().externalId()).isEqualTo("B07GBZ4Q68");
        assertThat(amzOffers.getFirst().price()).isEqualByComparingTo("39.99");
        assertThat(amzOffers.getFirst().currency()).isEqualTo("USD");
        assertThat(amzOffers.getFirst().imageUrls()).containsExactly("https://m.media-amazon.com/images/I/61ZCKIYRU6L._AC_UY218_.jpg");

        // 3. AliExpress _init_data_ JSON (con moneda COP y URL protocolo-relativa //)
        String aliHtml = """
                <html><body><script>
                window._dida_config_._init_data_ = {"data":{"root":{"fields":{"mods":{"itemList":{"content":[
                  {"productId":"1005007539842734",
                   "image":{"imgUrl":"//ae-pic-a1.aliexpress-media.com/kf/S03f27e919ec04bc08d82d6152d4ccc969.jpg"},
                   "title":{"displayTitle":"Logitech G502 HERO Mouse Gamer"},
                   "prices":{"salePrice":{"currencyCode":"COP","minPrice":122785,"formattedPrice":"COP 122,785.00"}}}
                ]}}}}}};
                </script></body></html>
                """;
        var aliParser = new AliExpressScraperConnector(robots, ua) {
            public List<RawOffer> testParse(Document doc, SearchQuery q) {
                return parseDocument(doc, q);
            }
        };
        List<RawOffer> aliOffers = aliParser.testParse(Jsoup.parse(aliHtml), SearchQuery.byText("Logitech"));
        assertThat(aliOffers).hasSize(1);
        assertThat(aliOffers.getFirst().price()).isEqualByComparingTo("122785");
        assertThat(aliOffers.getFirst().currency()).isEqualTo("COP");
        assertThat(aliOffers.getFirst().imageUrls()).containsExactly("https://ae-pic-a1.aliexpress-media.com/kf/S03f27e919ec04bc08d82d6152d4ccc969.jpg");
    }
}
