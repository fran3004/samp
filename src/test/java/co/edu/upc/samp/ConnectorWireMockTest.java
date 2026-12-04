package co.edu.upc.samp;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.excepciones.ConnectorException;
import co.edu.upc.samp.servicios.conectores.AliExpressScraperConnector;
import co.edu.upc.samp.servicios.conectores.AmazonScraperConnector;
import co.edu.upc.samp.servicios.conectores.FalabellaScraperConnector;
import co.edu.upc.samp.servicios.conectores.MercadoLibreScraperConnector;
import co.edu.upc.samp.servicios.conectores.RobotsPolicy;
import co.edu.upc.samp.servicios.conectores.ScrapingStoreConnector;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de integración HTTP con WireMock para los conectores de scraping de SAMP.
 *
 * <p>Verifica el flujo completo sin depender de Internet: verificación de {@code robots.txt},
 * envío de {@code User-Agent} identificable, extracción estructurada con imágenes HD para
 * Falabella ({@code __NEXT_DATA__}), Amazon (DOM), Mercado Libre y AliExpress ({@code _init_data_} y DOM),
 * normalización de precios reales y comportamiento ético ante {@code Disallow}, desafíos JS en
 * {@code robots.txt}, HTTP 403/429 y captchas (sin evasión).
 */
class ConnectorWireMockTest {

    private static final String TEST_UA = "SAMPBot-Test/1.0";
    private WireMockServer wireMock;

    @BeforeEach
    void setUp() {
        wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        wireMock.start();
    }

    @AfterEach
    void tearDown() {
        if (wireMock != null) {
            wireMock.stop();
        }
    }

    @Test
    void falabellaParsesNextDataJsonPreferringPublicPriceOverCmrCardOnly() {
        stubPermissiveRobots();
        String falabellaHtml = """
                <!DOCTYPE html>
                <html><body>
                <script id="__NEXT_DATA__" type="application/json">
                {
                  "props": {
                    "pageProps": {
                      "results": [
                        {
                          "displayName": "SSD Kingston NV3 1TB NVMe PCIe 4.0",
                          "skuId": "12345678",
                          "brand": "KINGSTON",
                          "url": "/falabella-co/product/12345678/ssd-kingston-nv3-1tb",
                          "sellerName": "Falabella",
                          "rating": "4.8",
                          "prices": [
                            {"type": "normalPrice", "price": ["459.900"], "crossed": true},
                            {"type": "cmrPrice", "price": ["359.900"], "crossed": false},
                            {"type": "internetPrice", "price": ["389.900"], "crossed": false}
                          ],
                          "mediaUrls": [
                            "https://media.falabella.com.co/falabellaCO/12345678_1/public",
                            "https://media.falabella.com.co/falabellaCO/12345678_2/public"
                          ],
                          "availability": {
                            "pickUpFromStoreShipping": "Retiro en tienda disponible"
                          }
                        }
                      ]
                    }
                  }
                }
                </script>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/falabella-co/search"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(falabellaHtml)));

        FalabellaScraperConnector connector = new FalabellaScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/falabella-co/search?Ntt=ssd";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byText("ssd"));

        assertEquals(1, offers.size());
        RawOffer offer = offers.get(0);
        assertEquals("FALABELLA_CO", offer.storeCode());
        assertEquals("FAL-12345678", offer.externalId());
        assertEquals(new BigDecimal("389900"), offer.price());
        assertEquals("COP", offer.currency());
        assertTrue(offer.shippingKnown());
        assertEquals(BigDecimal.ZERO, offer.shippingCost());
        assertEquals(DataKind.REAL, offer.dataKind());
        assertEquals(2, offer.imageUrls().size());
        assertTrue(offer.imageUrls().get(0).startsWith("https://media.falabella.com.co/"));
        assertTrue(offer.productUrl().startsWith("https://www.falabella.com.co/falabella-co/product/"));

        wireMock.verify(getRequestedFor(urlPathEqualTo("/robots.txt"))
                .withHeader("User-Agent", equalTo(TEST_UA)));
        wireMock.verify(getRequestedFor(urlPathEqualTo("/falabella-co/search"))
                .withHeader("User-Agent", equalTo(TEST_UA)));
    }

    @Test
    void amazonParsesHtmlSearchResultsWithUsdFreeShippingAndHdImage() {
        stubPermissiveRobots();
        String amazonHtml = """
                <!DOCTYPE html>
                <html><body>
                <div data-component-type="s-search-result" data-asin="B07GBZ4Q68">
                  <img class="s-image" src="https://m.media-amazon.com/images/I/61mpMH5TzkL._AC_UY218_.jpg" />
                  <h5 class="s-line-clamp-1"><span>Logitech</span></h5>
                  <h2><span>Logitech G502 HERO High Performance Wired Gaming Mouse</span></h2>
                  <a class="a-link-normal" href="/dp/B07GBZ4Q68">Ver producto</a>
                  <span class="a-price a-text-price"><span class="a-offscreen">$79.99</span></span>
                  <span class="a-price"><span class="a-offscreen">$39.99</span></span>
                </div>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/s"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(amazonHtml)));

        AmazonScraperConnector connector = new AmazonScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/s?k=mouse";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byText("mouse"));

        assertEquals(1, offers.size());
        RawOffer offer = offers.get(0);
        assertEquals("AMAZON_CO", offer.storeCode());
        assertEquals("B07GBZ4Q68", offer.externalId());
        assertEquals(new BigDecimal("39.99"), offer.price());
        assertEquals("USD", offer.currency());
        assertTrue(offer.shippingKnown());
        assertEquals(BigDecimal.ZERO, offer.shippingCost());
        assertEquals("Logitech", offer.brand());
        assertEquals(DataKind.REAL, offer.dataKind());
        assertFalse(offer.imageUrls().isEmpty());
        assertTrue(offer.imageUrls().get(0).contains("m.media-amazon.com"));
    }

    @Test
    void mercadoLibreSkipsCrossedOutPreviousPriceAndExtractsCurrentSalePrice() {
        stubPermissiveRobots();
        String meliHtml = """
                <!DOCTYPE html>
                <html><body>
                <div class="poly-card">
                  <img src="https://http2.mlstatic.com/D_Q_NP_2X_12345-MCO.webp" />
                  <a class="poly-component__title" href="https://www.mercadolibre.com.co/mouse-logitech-g502-hero/p/MCO15192341#polycard_client=search">Mouse Gamer Logitech G502 HERO</a>
                  <s class="andes-money-amount andes-money-amount--previous">
                    <span class="andes-money-amount__fraction">398.438</span>
                  </s>
                  <div class="poly-price__current">
                    <span class="andes-money-amount">
                      <span class="andes-money-amount__fraction">179.385</span>
                    </span>
                  </div>
                  <span class="poly-price__installments">en 12x <span class="andes-money-amount__fraction">14.948</span></span>
                  <span>Envío gratis</span>
                </div>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/logitech-g502"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(meliHtml)));

        MercadoLibreScraperConnector connector = new MercadoLibreScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/logitech-g502";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byText("Logitech G502"));
        assertEquals(1, offers.size());
        RawOffer offer = offers.get(0);
        assertEquals(new BigDecimal("179385"), offer.price());
        assertEquals("COP", offer.currency());
        assertEquals("MCO15192341", offer.externalId());
        assertTrue(offer.shippingKnown());
    }

    @Test
    void aliExpressParsesInitDataJsonWithCopSkipsWelcomeDealAndSendsColombianCookie() {
        stubPermissiveRobots();
        String aliHtml = """
                <!DOCTYPE html>
                <html><body>
                <script>
                window._dida_config_._init_data_ = {
                  "data": {
                    "root": {
                      "fields": {
                        "mods": {
                          "itemList": {
                            "content": [
                              {
                                "productId": "100500111222",
                                "title": {"displayTitle": "Hub USB-C Señuelo Bienvenida"},
                                "prices": {
                                  "originalPrice": {"minPrice": 45000, "currencyCode": "COP"},
                                  "salePrice": {"minPrice": 3893, "currencyCode": "COP", "formattedPrice": "COP3,893"}
                                },
                                "image": {"imgUrl": "//ae01.alicdn.com/kf/Swelcome.jpg"}
                              },
                              {
                                "productId": "100500777888",
                                "title": {"displayTitle": "Ugreen Hub USB-C 7 en 1 HDMI 4K"},
                                "prices": {
                                  "salePrice": {
                                    "minPrice": 89900,
                                    "currencyCode": "COP",
                                    "formattedPrice": "COP89,900"
                                  }
                                },
                                "image": {
                                  "imgUrl": "//ae01.alicdn.com/kf/S1234567890.jpg_480x480q75.jpg"
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  }
                };
                </script>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/w/wholesale-hub.html"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(aliHtml)));

        AliExpressScraperConnector connector = new AliExpressScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/w/wholesale-hub.html";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byText("hub"));

        assertEquals(1, offers.size());
        RawOffer offer = offers.get(0);
        assertEquals("ALIEXPRESS_CO", offer.storeCode());
        assertEquals("ALI-100500777888", offer.externalId());
        assertEquals(new BigDecimal("89900"), offer.price());
        assertEquals("COP", offer.currency());
        assertEquals(DataKind.REAL, offer.dataKind());
        assertEquals(List.of("https://ae01.alicdn.com/kf/S1234567890.jpg_480x480q75.jpg"), offer.imageUrls());

        wireMock.verify(getRequestedFor(urlPathEqualTo("/w/wholesale-hub.html"))
                .withHeader("Cookie", containing("c_tp=COP")));
    }

    @Test
    void aliExpressDomFallbackExtractsRealPriceInsteadOfConcatenated5050AndNormalizesUsUrl() {
        stubPermissiveRobots();
        String aliDomUsHtml = """
                <!DOCTYPE html>
                <html><body>
                <a class="search-card-item" href="https://www.aliexpress.us/item/3256813219165002.html?pdp_npi=6%40dis%21USD%21116.01%2150.00%21%21%21768.30%21331.17%21&amp;utparam-url=scene%3Asearch%7Cx_object_id%3A1005013405479754">
                  <img src="//ae01.alicdn.com/kf/Sg502hero.jpg" />
                  <h3>Logitech G502 HERO Wired Gaming Mouse</h3>
                  <div class="multi--price-sale--U-S0jtj"><span>$50</span><span>$50</span></div>
                </a>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/w/wholesale-g502.html"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(aliDomUsHtml)));

        AliExpressScraperConnector connector = new AliExpressScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/w/wholesale-g502.html";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byText("Logitech G502"));
        assertEquals(1, offers.size());
        RawOffer offer = offers.get(0);
        assertEquals(0, new BigDecimal("50.00").compareTo(offer.price()));
        assertEquals("USD", offer.currency());
        assertEquals("ALI-1005013405479754", offer.externalId());
        assertEquals("https://es.aliexpress.com/item/1005013405479754.html", offer.productUrl());
    }

    @Test
    void scrapersNeverInheritQueriedGtinOntoUnverifiedSearchResults() {
        stubPermissiveRobots();
        String aliHtml = """
                <!DOCTYPE html>
                <html><body>
                <script>
                window._dida_config_._init_data_ = {
                  "data": {
                    "root": {
                      "fields": {
                        "mods": {
                          "itemList": {
                            "content": [
                              {
                                "productId": "100500999111",
                                "title": {"displayTitle": "Crema hidratante facial generica"},
                                "prices": {
                                  "salePrice": {
                                    "minPrice": 35000,
                                    "currencyCode": "COP"
                                  }
                                },
                                "image": {
                                  "imgUrl": "//ae01.alicdn.com/kf/S999.jpg"
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  }
                };
                </script>
                </body></html>
                """;
        wireMock.stubFor(get(urlPathEqualTo("/w/wholesale-gtin.html"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody(aliHtml)));

        AliExpressScraperConnector connector = new AliExpressScraperConnector(new RobotsPolicy(), TEST_UA) {
            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + "/w/wholesale-gtin.html";
            }
        };

        List<RawOffer> offers = connector.search(SearchQuery.byGtin("3017620422003"));
        assertEquals(1, offers.size());
        assertNull(offers.get(0).gtin());
    }

    @Test
    void robotsTxtDisallowBlocksRequestWithoutHittingSearchEndpoint() {
        wireMock.stubFor(get(urlPathEqualTo("/robots.txt"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/plain")
                        .withBody("User-agent: *\nDisallow: /search\n")));
        wireMock.stubFor(get(urlPathEqualTo("/search"))
                .willReturn(aResponse().withStatus(200).withBody("<html><body>OK</body></html>")));

        ScrapingStoreConnector connector = stubConnector("/search?q=laptop");

        ConnectorException ex = assertThrows(ConnectorException.class,
                () -> connector.search(SearchQuery.byText("laptop")));
        assertTrue(ex.getMessage().contains("robots.txt"));

        wireMock.verify(1, getRequestedFor(urlPathEqualTo("/robots.txt")));
        wireMock.verify(0, getRequestedFor(urlPathEqualTo("/search")));
    }

    @Test
    void robotsTxtHtmlAntiBotChallengeBlocksRequestEthically() {
        wireMock.stubFor(get(urlPathEqualTo("/robots.txt"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html")
                        .withBody("<!DOCTYPE html><html><head><script>window.challenge=1;</script></head></html>")));
        wireMock.stubFor(get(urlPathEqualTo("/search"))
                .willReturn(aResponse().withStatus(200).withBody("<html><body>OK</body></html>")));

        ScrapingStoreConnector connector = stubConnector("/search?q=mouse");

        ConnectorException ex = assertThrows(ConnectorException.class,
                () -> connector.search(SearchQuery.byText("mouse")));
        assertTrue(ex.getMessage().contains("robots.txt"));

        wireMock.verify(0, getRequestedFor(urlPathEqualTo("/search")));
    }

    @Test
    void http403And429ThrowConnectorExceptionWithoutBypass() {
        stubPermissiveRobots();
        wireMock.stubFor(get(urlPathEqualTo("/forbidden"))
                .willReturn(aResponse().withStatus(403).withBody("Forbidden")));
        wireMock.stubFor(get(urlPathEqualTo("/ratelimited"))
                .willReturn(aResponse().withStatus(429).withBody("Too Many Requests")));

        ScrapingStoreConnector forbiddenConnector = stubConnector("/forbidden");
        ConnectorException ex403 = assertThrows(ConnectorException.class,
                () -> forbiddenConnector.search(SearchQuery.byText("monitor")));
        assertTrue(ex403.getMessage().contains("403"));

        ScrapingStoreConnector rateLimitedConnector = stubConnector("/ratelimited");
        ConnectorException ex429 = assertThrows(ConnectorException.class,
                () -> rateLimitedConnector.search(SearchQuery.byText("monitor")));
        assertTrue(ex429.getMessage().contains("429"));
    }

    @Test
    void captchaInResponseBodyIsDetectedAndNeverBypassed() {
        stubPermissiveRobots();
        wireMock.stubFor(get(urlPathEqualTo("/captcha-page"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/html; charset=UTF-8")
                        .withBody("<html><body><h1>Robot Check</h1><p>Please verify you are human</p></body></html>")));

        ScrapingStoreConnector connector = stubConnector("/captcha-page");

        ConnectorException ex = assertThrows(ConnectorException.class,
                () -> connector.search(SearchQuery.byText("audifonos")));
        assertTrue(ex.getMessage().toLowerCase().contains("anti-bot"));
    }

    private void stubPermissiveRobots() {
        wireMock.stubFor(get(urlPathEqualTo("/robots.txt"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/plain")
                        .withBody("User-agent: *\nDisallow:\n")));
    }

    private ScrapingStoreConnector stubConnector(String path) {
        return new ScrapingStoreConnector(new RobotsPolicy(), TEST_UA, 0L, 0L) {
            @Override
            public String storeCode() {
                return "TEST_STORE";
            }

            @Override
            protected String buildSearchUrl(SearchQuery query) {
                return wireMock.baseUrl() + path;
            }

            @Override
            protected List<RawOffer> parseDocument(Document document, SearchQuery query) {
                return List.of();
            }
        };
    }
}
