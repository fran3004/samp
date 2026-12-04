package co.edu.upc.samp;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pruebas integrales de la capa de presentación web (Thymeleaf, CSS/JS modulares, API REST
 * y control de acceso por roles en Spring Security) usando {@link MockMvc}.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration"
})
@AutoConfigureMockMvc
class WebPresentationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void publicPagesAndModularAssetsShouldRenderSuccessfully() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mercado Libre Colombia")))
                .andExpect(content().string(containsString("/css/pages/index.css")));

        mockMvc.perform(get("/resultados").param("q", "Sony"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sony WH-1000XM5")))
                .andExpect(content().string(containsString("class=\"pr-lbl\"")));

        mockMvc.perform(get("/producto/0027242923232"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/js/pages/producto.js")))
                .andExpect(content().string(containsString("class=\"crumb-cur\"")));

        mockMvc.perform(get("/asistente"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/js/pages/asistente.js")));

        mockMvc.perform(get("/escanear")).andExpect(status().isNotFound());
        mockMvc.perform(get("/comparar")).andExpect(status().isNotFound());

        mockMvc.perform(get("/css/base/tokens.css")).andExpect(status().isOk());
        mockMvc.perform(get("/css/samp-core.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("-webkit-line-clamp: 2")));
        mockMvc.perform(get("/css/pages/resultados.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("-webkit-line-clamp: 1")));
        mockMvc.perform(get("/js/core/icons-sprite.js")).andExpect(status().isOk());
        mockMvc.perform(get("/estados"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Estado de las tiendas")));
    }

    @Test
    void loginPageShouldHideDemoCredentialsByDefaultAndEmitSecurityHeaders() throws Exception {
        mockMvc.perform(get("/entrar"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("AdminSamp2026!"))))
                .andExpect(content().string(not(containsString("Comprador2026!"))))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("Referrer-Policy", containsString("strict-origin-when-cross-origin")))
                .andExpect(header().exists("Permissions-Policy"));
    }

    @Test
    void actuatorMetricsAndOpenApiShouldBeRestrictedToAdmin() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(username = "comprador@samp.co", roles = "REGISTERED")
    void registeredUserShouldReceiveForbiddenOnActuatorMetricsAndOpenApi() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isForbidden());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@samp.co", roles = "ADMIN")
    void adminUserCanAccessActuatorMetricsAndOpenApi() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "comprador@samp.co", roles = "REGISTERED")
    void showDemoPreferenceShouldActuallyFilterDemoOffersInResults() throws Exception {
        mockMvc.perform(post("/cuenta/preferencias")
                        .with(csrf())
                        .param("currencyCode", "COP")
                        .param("locale", "es-CO")
                        .param("showDemo", "false"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/resultados").param("q", "Sony"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ocultamos <b>3</b>")))
                .andExpect(content().string(not(containsString("class=\"pcard\""))));

        // Restaurar preferencia por defecto
        mockMvc.perform(post("/cuenta/preferencias")
                        .with(csrf())
                        .param("currencyCode", "COP")
                        .param("locale", "es-CO")
                        .param("showDemo", "true"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/resultados").param("q", "Sony"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sony WH-1000XM5")));
    }

    @Test
    void aiRestEndpointShouldReturnValidatedToolsResponse() throws Exception {
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Arma un kit de estudio\",\"mode\":\"BUILD\",\"budgetCop\":1500000,\"category\":\"ESTUDIO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validationPassed").value(true))
                .andExpect(jsonPath("$.providerUsed").value("mock"))
                .andExpect(jsonPath("$.toolsInvoked").isArray());
    }

    @Test
    void anonymousUserShouldBeRedirectedToLoginForProtectedRoutes() throws Exception {
        mockMvc.perform(get("/cuenta"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/entrar"));

        mockMvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/entrar"));
    }

    @Test
    @WithMockUser(username = "comprador@samp.co", roles = "REGISTERED")
    void registeredUserCanAccessAccountButNotAdmin() throws Exception {
        mockMvc.perform(get("/cuenta")).andExpect(status().isOk());
        mockMvc.perform(get("/admin")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@samp.co", roles = "ADMIN")
    void adminUserCanAccessAdminPanel() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Panel de Administración SAMP")));
    }

    @Test
    @WithMockUser(username = "comprador@samp.co", roles = "REGISTERED")
    void registeredUserCanPersistFavoritesAlertsBuildsAndPreferences() throws Exception {
        mockMvc.perform(post("/api/favoritos/toggle")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupKey\":\"0027242923232\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true));

        mockMvc.perform(post("/alertas")
                        .with(csrf())
                        .param("groupKey", "0097855141224")
                        .param("targetPrice", "400000")
                        .param("currency", "COP"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cuenta#alertas"));

        mockMvc.perform(post("/armados/guardar")
                        .with(csrf())
                        .param("name", "Kit Estudio Test")
                        .param("category", "ESTUDIO")
                        .param("budget", "2000000")
                        .param("currency", "COP"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cuenta#armados"));

        mockMvc.perform(post("/cuenta/preferencias")
                        .with(csrf())
                        .param("currencyCode", "USD")
                        .param("locale", "en-US")
                        .param("showDemo", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cuenta#preferencias"));

        mockMvc.perform(get("/cuenta"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sony WH-1000XM5")))
                .andExpect(content().string(containsString("Kit Estudio Test")));

        // Comprador NO puede ejecutar acciones administrativas
        mockMvc.perform(post("/admin/tiendas/TEMU_CO/estado").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@samp.co", roles = "ADMIN")
    void adminUserCanToggleStoreAndSwitchAiProvider() throws Exception {
        mockMvc.perform(post("/admin/tiendas/TEMU_CO/estado").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin#tiendas"));

        // Restaurar estado activo para no afectar otras pruebas
        mockMvc.perform(post("/admin/tiendas/TEMU_CO/estado").with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/admin/ia/proveedor")
                        .with(csrf())
                        .param("provider", "mock"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin#ia"));

        mockMvc.perform(get("/api/rates/usd-cop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseCurrency").value("USD"))
                .andExpect(jsonPath("$.quoteCurrency").value("COP"));

        mockMvc.perform(get("/api/admin/ingesta/progreso"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progress.status").exists());
    }
}
