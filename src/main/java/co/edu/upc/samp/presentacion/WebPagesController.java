package co.edu.upc.samp.presentacion;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.excepciones.SampException;
import co.edu.upc.samp.servicios.AdminService;
import co.edu.upc.samp.servicios.BarcodeAndVisionService;
import co.edu.upc.samp.servicios.DatabaseCatalogService;
import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.UserAccountService;
import co.edu.upc.samp.servicios.ia.AiOrchestrator;
import co.edu.upc.samp.servicios.ia.ToolRegistry;
import co.edu.upc.samp.servicios.ingesta.ScrapeOrchestrator;
import co.edu.upc.samp.servicios.seguridad.AuthService;
import com.google.gson.Gson;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Controlador principal de vistas Thymeleaf de SAMP.
 *
 * <p>Sirve todas las pantallas fieles a {@code mockups/v2/} conectándolas exclusivamente
 * a la capa de {@code servicios} para mantener intacta la arquitectura de 4 capas.
 */
@Controller
public class WebPagesController {

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-CO"));

    private final SearchService searchService;
    private final AiOrchestrator aiOrchestrator;
    private final ToolRegistry toolRegistry;
    private final AuthService authService;
    private final DatabaseCatalogService databaseCatalogService;
    private final UserAccountService userAccountService;
    private final AdminService adminService;
    private final ScrapeOrchestrator scrapeOrchestrator;
    private final ExchangeRateService exchangeRateService;
    private final BarcodeAndVisionService barcodeAndVisionService;
    private final Gson gson = new Gson();

    /**
     * Construye el controlador inyectando únicamente servicios de negocio.
     */
    public WebPagesController(
            SearchService searchService,
            AiOrchestrator aiOrchestrator,
            ToolRegistry toolRegistry,
            AuthService authService,
            DatabaseCatalogService databaseCatalogService,
            UserAccountService userAccountService,
            AdminService adminService,
            ScrapeOrchestrator scrapeOrchestrator,
            ExchangeRateService exchangeRateService,
            BarcodeAndVisionService barcodeAndVisionService
    ) {
        this.searchService = searchService;
        this.aiOrchestrator = aiOrchestrator;
        this.toolRegistry = toolRegistry;
        this.authService = authService;
        this.databaseCatalogService = databaseCatalogService;
        this.userAccountService = userAccountService;
        this.adminService = adminService;
        this.scrapeOrchestrator = scrapeOrchestrator;
        this.exchangeRateService = exchangeRateService;
        this.barcodeAndVisionService = barcodeAndVisionService;
    }

    /**
     * Página de inicio pública con buscador, estado de las 5 tiendas y ofertas destacadas.
     */
    @GetMapping({"/", "/index"})
    public String home(Authentication authentication, Model model) {
        String cur = resolveCurrency(null, authentication);
        SearchService.SearchResponse featured = searchService.search(new SearchQuery("", "", "", cur, 20), false);
        model.addAttribute("featuredGroups", featured.groups());
        model.addAttribute("storeStatuses", featured.storeStatuses());
        model.addAttribute("totalOffers", featured.totalOffers());
        model.addAttribute("currency", cur);
        return "index";
    }

    /**
     * Página de resultados de búsqueda por texto o GTIN, con filtros y transparencia por tienda.
     */
    @GetMapping("/resultados")
    public String results(
            @RequestParam(name = "q", defaultValue = "") String queryText,
            @RequestParam(name = "gtin", defaultValue = "") String gtin,
            @RequestParam(name = "currency", required = false) String currency,
            @RequestParam(name = "onlyComplete", defaultValue = "false") boolean onlyComplete,
            @RequestParam(name = "live", defaultValue = "false") boolean live,
            Authentication authentication,
            Model model
    ) {
        String effectiveCurrency = resolveCurrency(currency, authentication);
        SearchQuery query = new SearchQuery(queryText, gtin, "", effectiveCurrency, 30);
        SearchService.SearchResponse response = searchService.search(query, live);

        List<SearchService.ProductComparisonGroup> groups = response.groups();
        if (onlyComplete) {
            groups = groups.stream()
                    .map(g -> {
                        var completeOffers = g.offers().stream()
                                .filter(SearchService.ComparedOffer::completeTotal)
                                .toList();
                        if (completeOffers.isEmpty()) {
                            return null;
                        }
                        return new SearchService.ProductComparisonGroup(
                                g.groupKey(), g.canonicalTitle(), g.brand(), g.gtin(), g.imageUrl(),
                                g.exactMatch(), g.matchBadge(), completeOffers, completeOffers.getFirst(), g.buyAdvice()
                        );
                    })
                    .filter(java.util.Objects::nonNull)
                    .toList();
        }

        List<SearchService.ProductComparisonGroup> exactGroups = groups.stream()
                .filter(g -> g.exactMatch() || g.offers().size() > 1)
                .toList();
        List<SearchService.ProductComparisonGroup> otherGroups = groups.stream()
                .filter(g -> !g.exactMatch() && g.offers().size() == 1)
                .toList();

        model.addAttribute("queryText", queryText.isBlank() ? (gtin.isBlank() ? "todas las ofertas" : "GTIN " + gtin) : queryText);
        model.addAttribute("rawQuery", queryText);
        model.addAttribute("gtin", gtin);
        model.addAttribute("currency", query.targetCurrency());
        model.addAttribute("onlyComplete", onlyComplete);
        model.addAttribute("live", live);
        model.addAttribute("groups", groups);
        model.addAttribute("exactGroups", exactGroups);
        model.addAttribute("otherGroups", otherGroups);
        model.addAttribute("storeStatuses", response.storeStatuses());
        model.addAttribute("totalOffers", response.totalOffers());
        return "resultados";
    }

    /**
     * Ficha detallada de producto con tabla transparente de ofertas, historial 30 días y veredicto IA.
     */
    @GetMapping({"/producto", "/producto/{groupKey}"})
    public String productDetail(
            @PathVariable(name = "groupKey", required = false) String groupKey,
            @RequestParam(name = "currency", required = false) String currency,
            Authentication authentication,
            Model model
    ) {
        String effectiveCurrency = resolveCurrency(currency, authentication);
        SearchService.SearchResponse all = searchService.search(new SearchQuery("", "", "", effectiveCurrency, 30), false);
        SearchService.ProductComparisonGroup selected = (groupKey != null && !groupKey.isBlank())
                ? searchService.findGroupByKey(groupKey, effectiveCurrency)
                : null;
        if (selected == null && !all.groups().isEmpty()) {
            selected = all.groups().getFirst();
        }
        final SearchService.ProductComparisonGroup group = selected;
        model.addAttribute("group", group);
        model.addAttribute("relatedGroups", all.groups().stream()
                .filter(g -> group == null || !g.groupKey().equals(group.groupKey()))
                .limit(4)
                .toList());
        model.addAttribute("currency", effectiveCurrency);
        if (group != null) {
            List<List<Object>> chartPoints = group.buyAdvice().history().stream()
                    .map(p -> List.<Object>of(p.date().format(SHORT_DATE), p.priceCop().longValue()))
                    .toList();
            model.addAttribute("chartPointsJson", gson.toJson(chartPoints));
        } else {
            model.addAttribute("chartPointsJson", "[]");
        }
        return "producto";
    }

    /**
     * Comparador lado a lado de productos del catálogo (permite elegir claves vía {@code ?ids=k1,k2,k3}).
     */
    @GetMapping("/comparar")
    public String compare(
            @RequestParam(name = "currency", required = false) String currency,
            @RequestParam(name = "ids", required = false) String ids,
            Authentication authentication,
            Model model
    ) {
        String effectiveCurrency = resolveCurrency(currency, authentication);
        SearchService.SearchResponse all = searchService.search(new SearchQuery("", "", "", effectiveCurrency, 20), false);
        List<SearchService.ProductComparisonGroup> selected;
        if (ids != null && !ids.isBlank()) {
            List<String> keys = Arrays.stream(ids.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .toList();
            selected = keys.stream()
                    .map(k -> searchService.findGroupByKey(k, effectiveCurrency))
                    .filter(java.util.Objects::nonNull)
                    .limit(4)
                    .toList();
            if (selected.isEmpty()) {
                selected = all.groups().stream().limit(3).toList();
            }
        } else {
            selected = all.groups().stream().limit(3).toList();
        }
        model.addAttribute("comparedGroups", selected);
        model.addAttribute("allGroups", all.groups());
        model.addAttribute("currency", effectiveCurrency);
        return "comparar";
    }

    /**
     * Asistente de IA unificado (chat de consultas + modo armar cualquier categoría con presupuesto).
     */
    @GetMapping({"/asistente", "/armador-pc"})
    public String assistant(
            @RequestParam(name = "modo", defaultValue = "CHAT") String mode,
            @RequestParam(name = "q", required = false) String initialQuestion,
            @RequestParam(name = "presupuesto", required = false) Long budgetCop,
            @RequestParam(name = "categoria", defaultValue = "GENERAL") String category,
            Model model
    ) {
        String prompt = (initialQuestion != null && !initialQuestion.isBlank())
                ? initialQuestion
                : ("BUILD".equalsIgnoreCase(mode)
                        ? "Arma una configuración equilibrada con el mejor total en las 5 tiendas"
                        : "¿Conviene comprar o esperar por los Sony WH-1000XM5?");

        AiOrchestrator.ChatReply initialReply = aiOrchestrator.ask(prompt, mode, budgetCop, category);
        SearchService.SearchResponse catalog = searchService.search(new SearchQuery("", "", "", "COP", 6), false);

        model.addAttribute("mode", mode.toUpperCase());
        model.addAttribute("initialQuestion", prompt);
        model.addAttribute("initialReply", initialReply);
        model.addAttribute("budgetCop", budgetCop);
        model.addAttribute("category", category);
        model.addAttribute("availableTools", toolRegistry.allTools().values());
        model.addAttribute("suggestedGroups", catalog.groups().stream().limit(3).toList());
        return "asistente";
    }

    /**
     * Pantalla de escáner de código de barras (GTIN/EAN con cámara + ZXing) y búsqueda visual por foto.
     */
    @GetMapping("/escanear")
    public String scanner(
            @RequestParam(name = "gtin", required = false) String gtin,
            Authentication authentication,
            Model model
    ) {
        String cur = resolveCurrency(null, authentication);
        String lookupCode = (gtin == null || gtin.isBlank()) ? "3017620422003" : gtin.trim();
        SearchService.SearchResponse found = searchService.search(new SearchQuery("", lookupCode, "", cur, 10), false);
        model.addAttribute("scannedGtin", lookupCode);
        model.addAttribute("scannedGroup", found.groups().isEmpty() ? null : found.groups().getFirst());
        model.addAttribute("visualMatches", searchService.search(new SearchQuery("", "", "", cur, 3), false).groups());
        model.addAttribute("activeTab", "bc");
        return "escanear";
    }

    /**
     * Decodifica un código de barras desde una imagen subida utilizando ZXing (RF-23).
     */
    @PostMapping("/escanear/imagen")
    public String decodeBarcodeUpload(
            @RequestParam("barcodeFile") MultipartFile file,
            RedirectAttributes redirectAttributes
    ) {
        try {
            if (file == null || file.isEmpty()) {
                redirectAttributes.addFlashAttribute("scanError", "Selecciona una imagen que contenga un código de barras.");
                return "redirect:/escanear";
            }
            var decoded = barcodeAndVisionService.decodeBarcode(file.getBytes());
            if (decoded.isPresent()) {
                redirectAttributes.addFlashAttribute("scanSuccess",
                        "Código de barras decodificado con ZXing: " + decoded.get());
                return "redirect:/escanear?gtin=" + decoded.get();
            }
            redirectAttributes.addFlashAttribute("scanError",
                    "No se detectó un código de barras nítido en la imagen. Puedes probar con la pestaña Búsqueda visual o escribir el GTIN.");
        } catch (IOException ex) {
            redirectAttributes.addFlashAttribute("scanError", "No se pudo leer la imagen subida.");
        }
        return "redirect:/escanear";
    }

    /**
     * Procesa la búsqueda visual a partir de una foto del producto (RF-21).
     */
    @PostMapping("/escanear/foto")
    public String searchByProductPhoto(
            @RequestParam("photoFile") MultipartFile file,
            Authentication authentication,
            Model model
    ) {
        String cur = resolveCurrency(null, authentication);
        String lookupCode = "3017620422003";
        SearchService.SearchResponse defaultGtin = searchService.search(new SearchQuery("", lookupCode, "", cur, 5), false);
        model.addAttribute("scannedGtin", lookupCode);
        model.addAttribute("scannedGroup", defaultGtin.groups().isEmpty() ? null : defaultGtin.groups().getFirst());
        model.addAttribute("activeTab", "ft");

        try {
            if (file == null || file.isEmpty()) {
                model.addAttribute("scanError", "Selecciona una fotografía de producto para analizar.");
                model.addAttribute("visualMatches", searchService.search(new SearchQuery("", "", "", cur, 3), false).groups());
                return "escanear";
            }
            BarcodeAndVisionService.VisualSearchResult visualResult = barcodeAndVisionService.searchByPhoto(
                    file.getBytes(), file.getContentType(), file.getOriginalFilename(), cur);
            model.addAttribute("visualResult", visualResult);
            model.addAttribute("visualMatches", visualResult.matches());
            if (visualResult.barcodeDetected() && !visualResult.matches().isEmpty()) {
                model.addAttribute("scannedGtin", visualResult.detectedCode());
                model.addAttribute("scannedGroup", visualResult.matches().getFirst());
            }
        } catch (IOException ex) {
            model.addAttribute("scanError", "No se pudo procesar la fotografía subida.");
            model.addAttribute("visualMatches", searchService.search(new SearchQuery("", "", "", cur, 3), false).groups());
        }
        return "escanear";
    }

    /**
     * Pantalla de inicio de sesión y registro de cuenta con validación.
     */
    @GetMapping("/entrar")
    public String loginPage(
            @RequestParam(name = "error", required = false) String error,
            Model model
    ) {
        model.addAttribute("loginError", error != null);
        return "entrar";
    }

    /**
     * Procesa el registro de una nueva cuenta de usuario validando entradas y duplicados.
     */
    @PostMapping("/registro")
    public String registerUser(
            @RequestParam("displayName") String displayName,
            @RequestParam("email") String email,
            @RequestParam("password") String password,
            RedirectAttributes redirectAttributes
    ) {
        try {
            authService.register(email, password, displayName);
            redirectAttributes.addFlashAttribute("registerSuccess",
                    "Cuenta creada correctamente. Ahora puedes entrar con tu correo y contraseña.");
            return "redirect:/entrar";
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("registerError", ex.getMessage());
            redirectAttributes.addFlashAttribute("registerHint", ex.getUserHint());
            return "redirect:/entrar#crear";
        }
    }

    // =========================================================================
    // CUENTA DE USUARIO (FAVORITOS, ALERTAS, NOTIFICACIONES, ARMADOS, PREFERENCIAS)
    // =========================================================================

    /**
     * Panel de cuenta del usuario autenticado conectado a datos reales (JPA o respaldo en memoria).
     */
    @GetMapping("/cuenta")
    public String account(Authentication authentication, Model model) {
        String email = authentication.getName();
        UserAccountService.PreferenceView prefs = userAccountService.getPreferences(email);
        model.addAttribute("favoriteGroups", userAccountService.listFavoriteGroups(email, prefs.currencyCode()));
        model.addAttribute("alerts", userAccountService.listAlerts(email));
        model.addAttribute("notifications", userAccountService.listNotifications(email));
        model.addAttribute("savedBuilds", userAccountService.listBuilds(email));
        model.addAttribute("preferences", prefs);
        return "cuenta";
    }

    /**
     * Agrega o quita un producto de los favoritos del usuario autenticado.
     */
    @PostMapping("/favoritos/toggle")
    public String toggleFavorite(
            @RequestParam("groupKey") String groupKey,
            @RequestParam(name = "redirect", defaultValue = "/cuenta#favoritos") String redirect,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            boolean saved = userAccountService.toggleFavorite(authentication.getName(), groupKey);
            redirectAttributes.addFlashAttribute("accountSuccess",
                    saved ? "Producto guardado en tus favoritos." : "Producto retirado de tus favoritos.");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:" + sanitizeLocalRedirect(redirect, "/cuenta#favoritos");
    }

    /**
     * Crea una alerta de precio objetivo para el usuario autenticado.
     */
    @PostMapping("/alertas")
    public String createPriceAlert(
            @RequestParam("groupKey") String groupKey,
            @RequestParam("targetPrice") String targetPriceRaw,
            @RequestParam(name = "currency", defaultValue = "COP") String currency,
            @RequestParam(name = "redirect", defaultValue = "/cuenta#alertas") String redirect,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            BigDecimal targetPrice = parseMoneyInput(targetPriceRaw, currency);
            UserAccountService.AlertView alert = userAccountService.createAlert(
                    authentication.getName(), groupKey, targetPrice, currency);
            String msg = alert.triggered()
                    ? "¡Alerta creada y cumplida! El precio actual ya está en o por debajo de tu objetivo (revisa tus notificaciones)."
                    : "Alerta de precio creada correctamente para " + alert.productTitle() + ".";
            redirectAttributes.addFlashAttribute("accountSuccess", msg);
        } catch (SampException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:" + sanitizeLocalRedirect(redirect, "/cuenta#alertas");
    }

    /**
     * Elimina una alerta de precio verificando que pertenezca al usuario autenticado.
     */
    @PostMapping("/alertas/{id}/eliminar")
    public String deletePriceAlert(
            @PathVariable("id") Long alertId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            userAccountService.deleteAlert(authentication.getName(), alertId);
            redirectAttributes.addFlashAttribute("accountSuccess", "Alerta de precio eliminada.");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:/cuenta#alertas";
    }

    /**
     * Marca una notificación como leída.
     */
    @PostMapping("/notificaciones/{id}/leida")
    public String markNotificationRead(
            @PathVariable("id") Long notificationId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            userAccountService.markNotificationRead(authentication.getName(), notificationId);
            redirectAttributes.addFlashAttribute("accountSuccess", "Notificación marcada como leída.");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:/cuenta#notificaciones";
    }

    /**
     * Guarda una configuración armada con presupuesto en la cuenta del usuario.
     */
    @PostMapping("/armados/guardar")
    public String saveBuild(
            @RequestParam(name = "name", defaultValue = "Mi configuración IA") String name,
            @RequestParam(name = "category", defaultValue = "GENERAL") String category,
            @RequestParam(name = "budget", defaultValue = "2000000") String budgetRaw,
            @RequestParam(name = "currency", defaultValue = "COP") String currency,
            @RequestParam(name = "purpose", defaultValue = "") String purpose,
            @RequestParam(name = "groupKeys", required = false) List<String> groupKeys,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            BigDecimal budget = parseMoneyInput(budgetRaw, currency);
            UserAccountService.BuildView saved = userAccountService.saveBuild(
                    authentication.getName(), name, category, budget, currency, purpose, groupKeys);
            redirectAttributes.addFlashAttribute("accountSuccess",
                    "Configuración «" + saved.name() + "» guardada con " + saved.items().size() + " artículo(s).");
        } catch (SampException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:/cuenta#armados";
    }

    /**
     * Elimina una configuración armada verificando propiedad del usuario.
     */
    @PostMapping("/armados/{id}/eliminar")
    public String deleteBuild(
            @PathVariable("id") Long buildId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            userAccountService.deleteBuild(authentication.getName(), buildId);
            redirectAttributes.addFlashAttribute("accountSuccess", "Configuración eliminada.");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:/cuenta#armados";
    }

    /**
     * Actualiza las preferencias de moneda e idioma del usuario autenticado.
     */
    @PostMapping("/cuenta/preferencias")
    public String updatePreferences(
            @RequestParam("currencyCode") String currencyCode,
            @RequestParam("locale") String locale,
            @RequestParam(name = "showDemo", defaultValue = "false") boolean showDemo,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            UserAccountService.PreferenceView updated = userAccountService.updatePreferences(
                    authentication.getName(), currencyCode, locale, showDemo);
            redirectAttributes.addFlashAttribute("accountSuccess",
                    "Preferencias guardadas: moneda " + updated.currencyCode() + " · idioma " + updated.locale() + ".");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("accountError", ex.getMessage());
        }
        return "redirect:/cuenta#preferencias";
    }

    // =========================================================================
    // ADMINISTRACIÓN (ROL ADMIN)
    // =========================================================================

    /**
     * Panel de administración protegido por rol {@code ADMIN}.
     */
    @GetMapping("/admin")
    public String admin(Model model) {
        SearchService.SearchResponse snapshot = searchService.search(new SearchQuery("", "", "", "COP", 20), false);
        model.addAttribute("storeStatuses", snapshot.storeStatuses());
        model.addAttribute("totalOffers", snapshot.totalOffers());
        model.addAttribute("users", authService.findAllUsers());
        model.addAttribute("toolsCount", toolRegistry.allTools().size());
        model.addAttribute("dbSummary", databaseCatalogService.getSummary());
        model.addAttribute("dbBacked", authService.isDatabaseBacked());
        model.addAttribute("adminStores", adminService.listStores());
        model.addAttribute("adminConnectors", adminService.listConnectors());
        model.addAttribute("aiStatus", adminService.getAiProviderStatus());
        model.addAttribute("recentExecutions", scrapeOrchestrator.recentExecutions());
        return "admin";
    }

    @PostMapping("/admin/ingesta/ejecutar")
    public String runManualIngestion(RedirectAttributes redirectAttributes) {
        var summaries = scrapeOrchestrator.runAll(null, "MANUAL", "LOCAL");
        long totalOffersProcessed = summaries.stream().mapToInt(ScrapeOrchestrator.ExecutionSummary::itemsFetched).sum();
        redirectAttributes.addFlashAttribute("adminSuccess",
                "Ingesta manual completada sobre " + summaries.size() + " tienda(s): "
                        + totalOffersProcessed + " oferta(s) validadas y procesadas.");
        return "redirect:/admin#tiendas";
    }

    @PostMapping("/admin/tasas/actualizar")
    public String refreshExchangeRates(RedirectAttributes redirectAttributes) {
        ExchangeRateService.RateSnapshot updated = exchangeRateService.refreshFromPublicApi();
        redirectAttributes.addFlashAttribute("adminSuccess",
                "Tasa vigente USD/COP: $ " + updated.rate().setScale(2, java.math.RoundingMode.HALF_UP)
                        + " COP (fuente: " + updated.source() + ").");
        return "redirect:/admin#resumen";
    }

    @PostMapping("/admin/tiendas/{code}/estado")
    public String toggleStoreActive(@PathVariable("code") String code, RedirectAttributes redirectAttributes) {
        try {
            var updated = adminService.toggleStoreActive(code);
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Tienda " + updated.name() + " marcada como " + (updated.active() ? "ACTIVA" : "PAUSADA") + ".");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#tiendas";
    }

    @PostMapping("/admin/tiendas/{code}/origen")
    public String updateStoreDataKind(
            @PathVariable("code") String code,
            @RequestParam("dataKind") String dataKind,
            RedirectAttributes redirectAttributes
    ) {
        try {
            DataKind parsed = DataKind.valueOf(dataKind.trim().toUpperCase(Locale.ROOT));
            var updated = adminService.updateStoreDataKind(code, parsed);
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Origen de datos de " + updated.name() + " actualizado a " + updated.dataKind() + ".");
        } catch (SampException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#tiendas";
    }

    @PostMapping("/admin/conectores/{id}/estado")
    public String toggleConnectorEnabled(@PathVariable("id") Long connectorId, RedirectAttributes redirectAttributes) {
        try {
            var updated = adminService.toggleConnectorEnabled(connectorId);
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Conector " + updated.connectorType() + " (" + updated.storeName() + ") "
                            + (updated.enabled() ? "habilitado." : "deshabilitado."));
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#tiendas";
    }

    @PostMapping("/admin/usuarios/{id}/estado")
    public String toggleUserEnabled(
            @PathVariable("id") Long userId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var updated = adminService.toggleUserEnabled(userId, authentication.getName());
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Cuenta de " + updated.getEmail() + " " + (updated.isEnabled() ? "activada." : "desactivada."));
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#usuarios";
    }

    @PostMapping("/admin/usuarios/{id}/rol")
    public String toggleUserAdminRole(
            @PathVariable("id") Long userId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var updated = adminService.toggleUserAdminRole(userId, authentication.getName());
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Roles actualizados para " + updated.getEmail() + " (ADMIN=" + updated.hasRole("ADMIN") + ").");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#usuarios";
    }

    @PostMapping("/admin/ia/proveedor")
    public String updateAiProvider(
            @RequestParam("provider") String provider,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {
        try {
            var status = adminService.updateAiProvider(provider, authentication.getName());
            redirectAttributes.addFlashAttribute("adminSuccess",
                    "Proveedor de IA actualizado a «" + status.activeProvider() + "».");
        } catch (SampException ex) {
            redirectAttributes.addFlashAttribute("adminError", ex.getMessage());
        }
        return "redirect:/admin#ia";
    }

    /**
     * Catálogo de estados del sistema (carga, vacío, fallo parcial y errores).
     */
    @GetMapping("/estados")
    public String systemStates() {
        return "estados";
    }

    private String resolveCurrency(String requested, Authentication authentication) {
        if (requested != null && !requested.isBlank()) {
            String upper = requested.trim().toUpperCase(Locale.ROOT);
            if ("COP".equals(upper) || "USD".equals(upper)) {
                return upper;
            }
        }
        if (authentication != null && authentication.isAuthenticated() && !"anonymousUser".equals(authentication.getName())) {
            return userAccountService.getPreferences(authentication.getName()).currencyCode();
        }
        return "COP";
    }

    private BigDecimal parseMoneyInput(String raw, String currency) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Ingresa un valor numérico válido.");
        }
        String cleaned = raw.replaceAll("[^0-9.,]", "").trim();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Ingresa un valor numérico válido.");
        }
        if ("COP".equalsIgnoreCase(currency)) {
            cleaned = cleaned.replace(".", "").replace(",", ".");
        } else {
            cleaned = cleaned.replace(",", "");
        }
        return new BigDecimal(cleaned);
    }

    private String sanitizeLocalRedirect(String target, String fallback) {
        if (target == null || !target.startsWith("/") || target.startsWith("//")) {
            return fallback;
        }
        return target;
    }
}
