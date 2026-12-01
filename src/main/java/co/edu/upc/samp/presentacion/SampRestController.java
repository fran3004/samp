package co.edu.upc.samp.presentacion;

import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.servicios.BarcodeAndVisionService;
import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.UserAccountService;
import co.edu.upc.samp.servicios.ia.AiOrchestrator;
import co.edu.upc.samp.servicios.ia.AiProvider;
import co.edu.upc.samp.servicios.ingesta.ScrapeOrchestrator;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Controlador REST de SAMP documentado con OpenAPI para búsquedas en JSON,
 * consultas interactivas al asistente de IA general, favoritos, escáner ZXing y verificación de estado.
 */
@RestController
@RequestMapping("/api")
public class SampRestController {

    private final SearchService searchService;
    private final AiOrchestrator aiOrchestrator;
    private final UserAccountService userAccountService;
    private final BarcodeAndVisionService barcodeAndVisionService;
    private final ExchangeRateService exchangeRateService;
    private final ScrapeOrchestrator scrapeOrchestrator;

    /**
     * Construye el controlador REST inyectando únicamente servicios de negocio.
     */
    public SampRestController(
            SearchService searchService,
            AiOrchestrator aiOrchestrator,
            UserAccountService userAccountService,
            BarcodeAndVisionService barcodeAndVisionService,
            ExchangeRateService exchangeRateService,
            ScrapeOrchestrator scrapeOrchestrator
    ) {
        this.searchService = searchService;
        this.aiOrchestrator = aiOrchestrator;
        this.userAccountService = userAccountService;
        this.barcodeAndVisionService = barcodeAndVisionService;
        this.exchangeRateService = exchangeRateService;
        this.scrapeOrchestrator = scrapeOrchestrator;
    }

    /**
     * Cuerpo para alternar un producto en los favoritos del usuario autenticado.
     *
     * @param groupKey clave o GTIN del producto
     */
    public record FavoriteToggleRequest(String groupKey) {
    }

    /**
     * Cuerpo de solicitud para conversar o armar una lista con el asistente de IA.
     *
     * @param message   mensaje del comprador
     * @param mode      {@code CHAT} o {@code BUILD}
     * @param budgetCop presupuesto opcional en COP
     * @param category  categoría libre opcional
     * @param history   turnos recientes de la conversación para mantener contexto
     */
    public record AiChatRequest(
            String message,
            String mode,
            Long budgetCop,
            String category,
            List<AiProvider.ConversationTurn> history
    ) {
    }

    /**
     * Ejecuta una búsqueda comparativa sobre las 5 tiendas de Colombia.
     *
     * @param q        texto libre
     * @param gtin     código GTIN opcional
     * @param currency moneda de visualización ({@code COP} o {@code USD})
     * @param live     habilita consulta en vivo respetando {@code robots.txt}
     * @return respuesta completa con grupos y estado por tienda
     */
    @GetMapping("/search")
    public SearchService.SearchResponse search(
            @RequestParam(name = "q", defaultValue = "") String q,
            @RequestParam(name = "gtin", defaultValue = "") String gtin,
            @RequestParam(name = "currency", defaultValue = "COP") String currency,
            @RequestParam(name = "live", defaultValue = "false") boolean live
    ) {
        return searchService.search(new SearchQuery(q, gtin, "", currency, 20), live);
    }

    /**
     * Procesa una pregunta o solicitud de armado en el asistente de IA general.
     *
     * @param body datos de la consulta
     * @return respuesta trazable con herramientas invocadas y validación
     */
    @PostMapping("/ai/chat")
    public AiOrchestrator.ChatReply chat(@RequestBody AiChatRequest body) {
        String msg = body == null ? "" : body.message();
        String mode = (body == null || body.mode() == null) ? "CHAT" : body.mode();
        Long budget = body == null ? null : body.budgetCop();
        String category = body == null ? "GENERAL" : body.category();
        List<AiProvider.ConversationTurn> history = (body == null || body.history() == null) ? List.of() : body.history();
        return aiOrchestrator.ask(msg, mode, budget, category, history);
    }

    /**
     * Alterna un producto en los favoritos del usuario autenticado (protegido por sesión + CSRF).
     *
     * @param body           clave o GTIN del producto
     * @param authentication usuario autenticado
     * @return estado actualizado del favorito
     */
    @PostMapping("/favoritos/toggle")
    public Map<String, Object> toggleFavorite(
            @RequestBody FavoriteToggleRequest body,
            Authentication authentication
    ) {
        String key = body == null ? "" : body.groupKey();
        boolean saved = userAccountService.toggleFavorite(authentication.getName(), key);
        return Map.of("saved", saved, "groupKey", key);
    }

    /**
     * Decodifica un código de barras desde un fotograma o imagen enviada por cámara/archivo usando ZXing.
     */
    @PostMapping("/escanear/codigo")
    public Map<String, Object> decodeBarcodeImage(@RequestParam("image") MultipartFile image) throws IOException {
        if (image == null || image.isEmpty()) {
            return Map.of("found", false, "message", "No se recibió ninguna imagen.");
        }
        return barcodeAndVisionService.decodeBarcode(image.getBytes())
                .<Map<String, Object>>map(code -> Map.of(
                        "found", true,
                        "code", code,
                        "redirectUrl", "/escanear?gtin=" + code))
                .orElseGet(() -> Map.of("found", false, "message", "No se detectó ningún código de barras en la imagen."));
    }

    /**
     * Devuelve la tasa de cambio USD/COP vigente con su fuente y fecha.
     */
    @GetMapping("/rates/usd-cop")
    public ExchangeRateService.RateSnapshot currentUsdCopRate() {
        return exchangeRateService.getUsdToCop();
    }

    /**
     * Inicia una ingesta paralela en segundo plano (exclusivo {@code ADMIN} con CSRF)
     * devolviendo inmediatamente la instantánea inicial para la barra de progreso visual.
     */
    @PostMapping("/admin/ingesta/iniciar")
    public ScrapeOrchestrator.IngestionProgress startAsyncIngestion() {
        return scrapeOrchestrator.startAsyncRun(null, "MANUAL", "LOCAL");
    }

    /**
     * Consulta el progreso real de la ingesta en curso y las ejecuciones recientes (exclusivo {@code ADMIN}).
     */
    @GetMapping("/admin/ingesta/progreso")
    public Map<String, Object> ingestionProgress() {
        return Map.of(
                "progress", scrapeOrchestrator.getCurrentProgress(),
                "recentExecutions", scrapeOrchestrator.recentExecutions()
        );
    }

    /**
     * Endpoint ligero de salud para monitoreo en Render y pruebas automatizadas.
     *
     * @return mapa de estado actual
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "app", "SAMP - Sistema Automatizado de Mejores Precios",
                "timestamp", Instant.now().toString()
        );
    }
}
