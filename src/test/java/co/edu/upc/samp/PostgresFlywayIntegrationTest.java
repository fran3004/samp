package co.edu.upc.samp;

import co.edu.upc.samp.datos.jpa.FavoriteJpaRepository;
import co.edu.upc.samp.datos.jpa.NotificationJpaRepository;
import co.edu.upc.samp.datos.jpa.OfferJpaRepository;
import co.edu.upc.samp.datos.jpa.PriceAlertJpaRepository;
import co.edu.upc.samp.datos.jpa.PriceHistoryJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductAttributeJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreProductImageJpaRepository;
import co.edu.upc.samp.datos.jpa.UserJpaRepository;
import co.edu.upc.samp.datos.jpa.UserPreferenceJpaRepository;
import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.Offer;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.StoreProductImage;
import co.edu.upc.samp.entidades.User;
import co.edu.upc.samp.entidades.UserPreference;
import co.edu.upc.samp.servicios.UserAccountService;
import co.edu.upc.samp.servicios.ingesta.OfferNormalizer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de integración contra PostgreSQL 17 + {@code pgvector} reales usando Testcontainers.
 *
 * <p>Ejecuta las migraciones Flyway {@code V1..V5} desde cero sobre una base limpia, valida todas
 * las entidades JPA con {@code spring.jpa.hibernate.ddl-auto=validate} y verifica operaciones
 * persistentes reales de cuenta de usuario y normalización append-only de ofertas e imágenes.
 * Si Docker no está activo en el entorno local, la clase se omite limpiamente gracias a
 * {@code disabledWithoutDocker = true}.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class PostgresFlywayIntegrationTest {

    private static final DockerImageName PGVECTOR_IMAGE = DockerImageName
            .parse("pgvector/pgvector:pg17")
            .asCompatibleSubstituteFor("postgres");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PGVECTOR_IMAGE)
            .withDatabaseName("samp_integration")
            .withUsername("samp")
            .withPassword("samp_integration_test");

    @DynamicPropertySource
    static void registerDataSourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.baseline-on-migrate", () -> "false");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("samp.ai.provider", () -> "mock");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StoreJpaRepository storeJpaRepository;

    @Autowired
    private ProductJpaRepository productJpaRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private OfferJpaRepository offerJpaRepository;

    @Autowired
    private PriceHistoryJpaRepository priceHistoryJpaRepository;

    @Autowired
    private FavoriteJpaRepository favoriteJpaRepository;

    @Autowired
    private PriceAlertJpaRepository priceAlertJpaRepository;

    @Autowired
    private NotificationJpaRepository notificationJpaRepository;

    @Autowired
    private UserPreferenceJpaRepository userPreferenceJpaRepository;

    @Autowired
    private StoreProductImageJpaRepository storeProductImageJpaRepository;

    @Autowired
    private ProductAttributeJpaRepository productAttributeJpaRepository;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private OfferNormalizer offerNormalizer;

    @Test
    void flywayV1ToV8AndSeedDataLoadCleanlyAndMatchJpaSchema() {
        Integer appliedMigrations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE", Integer.class);
        assertNotNull(appliedMigrations);
        assertEquals(8, appliedMigrations);

        assertEquals(5, storeJpaRepository.count());
        assertTrue(productJpaRepository.count() >= 15);
        assertTrue(userJpaRepository.findByEmailIgnoreCase("admin@samp.co").isPresent());
        assertTrue(userJpaRepository.findByEmailIgnoreCase("comprador@samp.co").isPresent());
        assertTrue(offerJpaRepository.findByCurrentTrueOrderByFinalPriceRefAsc().size() >= 34);
        assertTrue(priceHistoryJpaRepository.count() >= 1020);

        var ryzen = productJpaRepository.findByIdentifierValue("0730143314572").orElseThrow();
        var socketAttr = productAttributeJpaRepository.findByProductIdAndNameIgnoreCase(ryzen.getId(), "socket");
        assertTrue(socketAttr.isPresent());
        assertEquals("AM5", socketAttr.get().getValue());
    }

    @Test
    void userAccountServicePersistsFavoritesAlertsNotificationsAndPreferencesInPostgres() {
        String email = "comprador@samp.co";
        String gtin = "0027242923232"; // Sony WH-1000XM5
        User buyer = userJpaRepository.findByEmailIgnoreCase(email).orElseThrow();

        // 1. Favorito en tabla favorites
        boolean savedFav = userAccountService.toggleFavorite(email, gtin);
        assertTrue(savedFav);
        assertFalse(favoriteJpaRepository.findByUserIdOrderByCreatedAtDesc(buyer.getId()).isEmpty());

        // 2. Alerta con precio objetivo alto -> dispara notificación persistente inmediata
        UserAccountService.AlertView alert = userAccountService.createAlert(
                email, gtin, new BigDecimal("5000000"), "COP");
        assertNotNull(alert.id());
        assertTrue(alert.triggered());
        assertTrue(priceAlertJpaRepository.findByIdAndUserId(alert.id(), buyer.getId()).isPresent());

        List<UserAccountService.NotificationView> notifications = userAccountService.listNotifications(email);
        assertFalse(notifications.isEmpty());
        Long notifId = notifications.get(0).id();
        assertTrue(notificationJpaRepository.findByIdAndUserId(notifId, buyer.getId()).isPresent());

        userAccountService.markNotificationRead(email, notifId);
        assertTrue(notificationJpaRepository.findByIdAndUserId(notifId, buyer.getId()).orElseThrow().isRead());

        // 3. Preferencias en user_preferences
        userAccountService.updatePreferences(email, "USD", "en-US", true);
        UserPreference persistedPref = userPreferenceJpaRepository.findById(buyer.getId()).orElseThrow();
        assertEquals("USD", persistedPref.getCurrencyCode());
        assertEquals("en-US", persistedPref.getLocale());

        // Limpieza para no alterar otros tests
        userAccountService.deleteAlert(email, alert.id());
        assertFalse(userAccountService.toggleFavorite(email, gtin));
        userAccountService.updatePreferences(email, "COP", "es-CO", true);
    }

    @Test
    void offerNormalizerPersistsAppendOnlyOffersAndStoreProductImagesInPostgres() {
        RawOffer firstObservation = new RawOffer(
                "FALABELLA_CO",
                "IT-FAL-NVME-1TB",
                "SSD Kingston NV3 1TB NVMe Integración",
                "https://www.falabella.com.co/falabella-co/product/it-nvme-1tb",
                new BigDecimal("399900"),
                "COP",
                BigDecimal.ZERO,
                true,
                BigDecimal.ZERO,
                true,
                "IN_STOCK",
                "Kingston",
                "NV3-1TB",
                null,
                DataKind.REAL,
                List.of("https://media.falabella.com.co/falabellaCO/it_nvme_1/public"),
                Map.of("categoria", "Almacenamiento"),
                Instant.now().minusSeconds(60)
        );

        OfferNormalizer.NormalizeResult r1 = offerNormalizer.normalizeAndPersist(firstObservation, null);
        assertTrue(r1.persistedToDb());
        assertTrue(r1.createdStoreProduct());
        assertNotNull(r1.storeProductId());
        assertNotNull(r1.offerId());

        RawOffer secondObservation = new RawOffer(
                "FALABELLA_CO",
                "IT-FAL-NVME-1TB",
                "SSD Kingston NV3 1TB NVMe Integración",
                "https://www.falabella.com.co/falabella-co/product/it-nvme-1tb",
                new BigDecimal("369900"),
                "COP",
                BigDecimal.ZERO,
                true,
                BigDecimal.ZERO,
                true,
                "IN_STOCK",
                "Kingston",
                "NV3-1TB",
                null,
                DataKind.REAL,
                List.of(
                        "https://media.falabella.com.co/falabellaCO/it_nvme_1/public",
                        "https://media.falabella.com.co/falabellaCO/it_nvme_2/public"
                ),
                Map.of("categoria", "Almacenamiento"),
                Instant.now()
        );

        OfferNormalizer.NormalizeResult r2 = offerNormalizer.normalizeAndPersist(secondObservation, null);
        assertTrue(r2.persistedToDb());
        assertFalse(r2.createdStoreProduct());
        assertEquals(r1.storeProductId(), r2.storeProductId());
        assertNotEquals(r1.offerId(), r2.offerId());

        // Verificar append-only: la primera oferta fue marcada is_current = false y la segunda está vigente
        Offer firstStored = offerJpaRepository.findById(r1.offerId()).orElseThrow();
        Offer secondStored = offerJpaRepository.findById(r2.offerId()).orElseThrow();
        assertFalse(firstStored.isCurrent());
        assertTrue(secondStored.isCurrent());
        assertEquals(0, new BigDecimal("369900").compareTo(secondStored.getPriceAmount()));

        // Verificar imágenes reales persistidas en store_product_images
        List<StoreProductImage> images = storeProductImageJpaRepository
                .findByStoreProductIdOrderByPositionAsc(r1.storeProductId());
        assertEquals(2, images.size());
        assertEquals("https://media.falabella.com.co/falabellaCO/it_nvme_1/public", images.get(0).getUrl());

        // Verificar que ambas observaciones se registraron en price_history
        Integer historyCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM price_history WHERE store_product_id = ?",
                Integer.class,
                r1.storeProductId());
        assertNotNull(historyCount);
        assertEquals(2, historyCount);
    }
}
