package co.edu.upc.samp;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.excepciones.EntityNotFoundException;
import co.edu.upc.samp.entidades.excepciones.ValidationException;
import co.edu.upc.samp.servicios.AdminService;
import co.edu.upc.samp.servicios.BuyOrWaitAdvisor;
import co.edu.upc.samp.servicios.PriceCalculator;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.UserAccountService;
import co.edu.upc.samp.servicios.conectores.AliExpressScraperConnector;
import co.edu.upc.samp.servicios.conectores.AmazonScraperConnector;
import co.edu.upc.samp.servicios.conectores.CatalogFallbackConnector;
import co.edu.upc.samp.servicios.conectores.FalabellaScraperConnector;
import co.edu.upc.samp.servicios.conectores.MercadoLibreScraperConnector;
import co.edu.upc.samp.servicios.conectores.RobotsPolicy;
import co.edu.upc.samp.servicios.conectores.TemuScraperConnector;
import co.edu.upc.samp.servicios.emparejamiento.BrandModelMatchStrategy;
import co.edu.upc.samp.servicios.emparejamiento.GtinMatchStrategy;
import co.edu.upc.samp.servicios.emparejamiento.ProductMatcher;
import co.edu.upc.samp.servicios.emparejamiento.TextSimilarityMatchStrategy;
import co.edu.upc.samp.servicios.ia.AiGuardrails;
import co.edu.upc.samp.servicios.ia.AiOrchestrator;
import co.edu.upc.samp.servicios.ia.BudgetCompatibilityRule;
import co.edu.upc.samp.servicios.ia.BuildValidationService;
import co.edu.upc.samp.servicios.ia.GeminiAiProvider;
import co.edu.upc.samp.servicios.ia.MockAiProvider;
import co.edu.upc.samp.servicios.ia.OutputValidator;
import co.edu.upc.samp.servicios.ia.TechnicalAttributeCompatibilityRule;
import co.edu.upc.samp.servicios.ia.ToolRegistry;
import co.edu.upc.samp.servicios.ia.UnknownShippingCompatibilityRule;
import co.edu.upc.samp.servicios.ia.herramientas.CatalogAiToolsConfig;
import co.edu.upc.samp.servicios.seguridad.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pruebas unitarias de cuenta personal (favoritos, alertas, notificaciones, armados y preferencias),
 * aislamiento estricto entre usuarios y operaciones administrativas.
 */
class UserAccountAndAdminServiceTest {

    private AuthService authService;
    private SearchService searchService;
    private UserAccountService userAccountService;
    private AdminService adminService;

    @BeforeEach
    void setUp() {
        this.authService = new AuthService(new BCryptPasswordEncoder());
        this.authService.register("otro@samp.co", "ClaveSegura2026!", "Otro Comprador");

        RobotsPolicy robots = new RobotsPolicy();
        String ua = "SAMPTest/1.0";
        var scrapers = List.of(
                new MercadoLibreScraperConnector(robots, ua),
                new AmazonScraperConnector(robots, ua),
                new TemuScraperConnector(robots, ua),
                new FalabellaScraperConnector(robots, ua),
                new AliExpressScraperConnector(robots, ua)
        );
        var priceCalculator = new PriceCalculator();
        this.searchService = new SearchService(
                scrapers,
                new CatalogFallbackConnector(),
                priceCalculator,
                new ProductMatcher(List.of(
                        new GtinMatchStrategy(),
                        new BrandModelMatchStrategy(),
                        new TextSimilarityMatchStrategy()
                )),
                new BuyOrWaitAdvisor()
        );
        var buildValidation = new BuildValidationService(List.of(
                new BudgetCompatibilityRule(),
                new UnknownShippingCompatibilityRule(),
                new TechnicalAttributeCompatibilityRule()
        ));
        var toolsConfig = new CatalogAiToolsConfig();
        var toolRegistry = new ToolRegistry(List.of(
                toolsConfig.searchProductsTool(searchService),
                toolsConfig.getProductTool(searchService),
                toolsConfig.compareOffersTool(searchService),
                toolsConfig.priceHistoryTool(searchService),
                toolsConfig.buyOrWaitTool(searchService),
                toolsConfig.listStoresTool(),
                toolsConfig.searchBuildItemsTool(searchService),
                toolsConfig.validateBuildTool(buildValidation),
                toolsConfig.calculateTotalTool(buildValidation),
                toolsConfig.helpKnowledgeTool()
        ));
        var aiOrchestrator = new AiOrchestrator(
                new MockAiProvider(),
                new GeminiAiProvider("", "gemini-3.1-flash-lite"),
                toolRegistry,
                new AiGuardrails(),
                new OutputValidator(),
                "mock"
        );
        this.userAccountService = new UserAccountService(authService, searchService, priceCalculator);
        this.adminService = new AdminService(authService, searchService, aiOrchestrator);
    }

    @Test
    void favoritesAlertsNotificationsBuildsAndPreferencesShouldBeIsolatedPerUser() {
        String userA = "comprador@samp.co";
        String userB = "otro@samp.co";

        // Favoritos aislados por usuario
        assertThat(userAccountService.toggleFavorite(userA, "0027242923232")).isTrue();
        assertThat(userAccountService.listFavoriteKeys(userA)).contains("0027242923232");
        assertThat(userAccountService.listFavoriteKeys(userB)).isEmpty();

        // Alerta de precio que se cumple inmediatamente genera notificación
        var triggeredAlert = userAccountService.createAlert(userA, "0097855141224", new BigDecimal("500000"), "COP");
        assertThat(triggeredAlert.triggered()).isTrue();
        var notificationsA = userAccountService.listNotifications(userA);
        assertThat(notificationsA).hasSize(1);
        assertThat(notificationsA.getFirst().read()).isFalse();
        assertThat(userAccountService.listNotifications(userB)).isEmpty();

        // Usuario B NO puede borrar la alerta ni marcar leída la notificación de Usuario A
        assertThatThrownBy(() -> userAccountService.deleteAlert(userB, triggeredAlert.id()))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> userAccountService.markNotificationRead(userB, notificationsA.getFirst().id()))
                .isInstanceOf(EntityNotFoundException.class);

        userAccountService.markNotificationRead(userA, notificationsA.getFirst().id());
        assertThat(userAccountService.listNotifications(userA).getFirst().read()).isTrue();

        // Armado guardado aislado por usuario
        var buildA = userAccountService.saveBuild(userA, "Setup Estudio", "ESTUDIO",
                new BigDecimal("2000000"), "COP", "Trabajo diario", List.of("0027242923232", "0097855141224"));
        assertThat(buildA.items()).hasSize(2);
        assertThat(userAccountService.listBuilds(userA)).hasSize(1);
        assertThat(userAccountService.listBuilds(userB)).isEmpty();
        assertThatThrownBy(() -> userAccountService.deleteBuild(userB, buildA.id()))
                .isInstanceOf(EntityNotFoundException.class);

        // Preferencias persistidas por usuario
        var prefs = userAccountService.updatePreferences(userA, "USD", "en-US", false);
        assertThat(prefs.currencyCode()).isEqualTo("USD");
        assertThat(userAccountService.getPreferences(userA).currencyCode()).isEqualTo("USD");
        assertThat(userAccountService.getPreferences(userB).currencyCode()).isEqualTo("COP");
    }

    @Test
    void adminServiceShouldManageStoresUsersAndAiProviderSafely() {
        // Pausar una tienda afecta inmediatamente las búsquedas
        var paused = adminService.toggleStoreActive("TEMU_CO");
        assertThat(paused.active()).isFalse();
        var searchAfterPause = searchService.search(SearchQuery.byText("Hub"), false);
        assertThat(searchAfterPause.storeStatuses())
                .anyMatch(st -> "TEMU_CO".equals(st.storeCode()) && st.itemCount() == 0 && st.note().contains("pausada"));

        // Cambiar origen DEMO -> REAL
        var updatedKind = adminService.updateStoreDataKind("MERCADOLIBRE_CO", DataKind.REAL);
        assertThat(updatedKind.dataKind()).isEqualTo(DataKind.REAL);

        // El administrador no puede desactivarse a sí mismo
        var adminUser = authService.findByEmail("admin@samp.co").orElseThrow();
        assertThatThrownBy(() -> adminService.toggleUserEnabled(adminUser.getId(), "admin@samp.co"))
                .isInstanceOf(ValidationException.class);

        // Sí puede desactivar y reactivar a otro usuario
        var buyer = authService.findByEmail("comprador@samp.co").orElseThrow();
        assertThat(adminService.toggleUserEnabled(buyer.getId(), "admin@samp.co").isEnabled()).isFalse();
        assertThat(adminService.toggleUserEnabled(buyer.getId(), "admin@samp.co").isEnabled()).isTrue();

        // No permite activar Gemini sin GEMINI_API_KEY
        assertThatThrownBy(() -> adminService.updateAiProvider("gemini", "admin@samp.co"))
                .isInstanceOf(ValidationException.class);
        assertThat(adminService.updateAiProvider("mock", "admin@samp.co").activeProvider()).isEqualTo("mock");
    }
}
