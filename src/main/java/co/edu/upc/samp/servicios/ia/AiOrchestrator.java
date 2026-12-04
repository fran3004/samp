package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.servicios.SearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orquestador central del asistente de IA general de SAMP (chat conversacional + modo armar).
 *
 * <p>Ejecuta en orden: {@link AiGuardrails} -> clasificación inteligente de intención conversacional
 * (saludo, despedida, agradecimiento, compras/asesoría/guía del catálogo, armado o fuera de tema)
 * -> herramientas de solo lectura ({@link ToolRegistry}) con resolución de sinónimos y contexto
 * -> {@link AiProvider} configurado (Gemini con respaldo automático a {@link MockAiProvider})
 * -> {@link OutputValidator}.
 */
@Service
public class AiOrchestrator {

    private static final Logger LOG = LoggerFactory.getLogger(AiOrchestrator.class);

    private static final Pattern GREETING_PATTERN = Pattern.compile(
            "^(hola+|buenas?( tardes| noches| dias)?|buen dia|buenos dias|hey+|hello+|hi|saludos|que tal|que mas|como estas|como vas|quien eres|hola samp)[\\s!?.,]*$");
    private static final Pattern FAREWELL_PATTERN = Pattern.compile(
            "^(chao+|chau+|adios|hasta luego|hasta pronto|nos vemos|bye+|me voy|feliz dia|feliz tarde|feliz noche|hasta manana)[\\s!?.,]*$");
    private static final Pattern THANKS_PATTERN = Pattern.compile(
            "^(muchas )?gracias( por todo| totales)?|(te lo )?agradezco|perfecto gracias|ok gracias|vale gracias|excelente gracias[\\s!?.,]*$");

    private static final Pattern CLEAR_OFF_TOPIC_PATTERN = Pattern.compile(
            ".*\\b(chiste|chistes|cuentame un cuento|poema|poesia|adivinanza|horoscopo|astrologia|"
                    + "receta de cocina|como cocinar|presidente|elecciones|politica|partido de futbol|"
                    + "astronauta|astronautas|marte|planeta|capital de|tarea de historia|ecuacion diferencial|"
                    + "sintomas medicos|dolor de cabeza|abogado|demanda legal|traduce este poema|clima hoy)\\b.*");

    private static final List<String> SHOPPING_KEYWORDS = List.of(
            "precio", "precios", "barato", "barata", "baratos", "economico", "economica", "economicos",
            "cuesta", "vale", "valor", "comprar", "compra", "esperar", "historial", "baja", "sube",
            "oferta", "ofertas", "descuento", "comparar", "compara", "mejor", "mejores",
            "recomienda", "recomendacion", "recomiendame", "recomiendas", "sugiere", "sugieres", "sugerencia",
            "tienda", "tiendas", "mercado libre", "mercadolibre", "amazon", "temu", "falabella", "aliexpress",
            "envio", "envios", "impuesto", "impuestos", "arancel", "aduana", "garantia", "devolucion",
            "stock", "disponible", "disponibles", "alerta", "alertas", "favorito", "favoritos", "gtin", "codigo",
            "producto", "productos", "marca", "modelo", "catalogo", "especificaciones", "caracteristicas",
            "armar", "arma", "setup", "kit", "presupuesto", "combo", "lista", "regalo", "samp", "demo", "real",
            "ayuda", "ayudame", "como funciona", "puedo hacer", "elegir", "escoger", "opciones", "diferencia",
            "sirve", "compatible", "compatibilidad", "confiable", "seguro", "demora", "llega", "pago", "pagar",
            "quiero", "busco", "necesito", "tienes", "tienen", "venden", "vendes", "muestrame", "ensename",
            "me alcanza", "millon", "millones", "pesos", "cop", "usd", "dolares", "gama", "calidad",
            "sony", "wh-1000xm5", "audifono", "audifonos", "auricular", "auriculares", "cascos", "diadema", "headset",
            "logitech", "g502", "mouse", "raton", "teclado", "teclados", "keyboard", "monitor", "monitores", "pantalla",
            "portatil", "laptop", "computador", "pc", "celular", "telefono", "smartphone", "iphone", "samsung",
            "xiaomi", "apple", "macbook", "ipad", "airpods", "tablet", "reloj", "smartwatch", "parlante", "camara",
            "consola", "playstation", "ps5", "xbox", "nintendo", "ninja", "freidora", "airfryer", "air fryer",
            "licuadora", "cafetera", "nevera", "lavadora", "microondas", "televisor", "tv", "proyector", "impresora",
            "router", "wifi", "hub", "usb", "adaptador", "cargador", "cable", "ssd", "disco", "ram", "memoria",
            "grafica", "gpu", "video", "procesador", "cpu", "silla", "escritorio", "microfono", "nutella",
            "ryzen", "amd", "msi", "b650", "corsair", "vengeance", "ddr5", "ddr4", "am5", "am4", "asus", "rtx", "4060",
            "kingston", "nv3", "nvme", "cx650", "fuente", "psu", "nzxt", "gabinete", "chasis", "deepcool",
            "ak400", "disipador", "cooler", "ultragear", "keychron", "placa", "motherboard", "board", "torre",
            "ips", "144hz", "dpi", "bluetooth", "inalambrico", "mecanico", "rgb", "bicicleta", "moto",
            "tenis", "zapatos", "ropa", "mochila", "bolso", "perfume", "colchon", "hogar", "cocina",
            "gaming", "gamer", "jugar", "estudio", "estudiar", "universidad", "oficina", "trabajo", "trabajar"
    );

    private static final List<String> KNOWN_PRODUCT_TERMS = List.of(
            "ryzen 5 7600", "ryzen", "7600", "b650m", "b650", "vengeance", "ddr5", "rtx 4060", "4060",
            "kingston", "nv3", "cx650", "h5 flow", "nzxt", "ak400", "deepcool",
            "ultragear", "24gn65r", "keychron", "k2 v2", "k2", "wh-1000xm5", "sony", "g502", "logitech",
            "ninja", "af161", "freidora", "airfryer", "air fryer", "ugreen", "hub", "usb", "nutella",
            "monitor", "monitores", "pantalla", "teclado", "teclados", "procesador", "procesadores", "cpu",
            "tarjeta grafica", "tarjeta de video", "grafica", "gpu", "tarjeta madre", "placa base", "motherboard", "board",
            "fuente de poder", "fuente", "psu", "gabinete", "chasis", "disipador", "cooler",
            "audifonos", "audifono", "auriculares", "auricular", "cascos", "diadema",
            "mouse", "raton", "ssd", "nvme", "disco duro", "disco", "ram", "memoria",
            "cocina", "hogar", "almacenamiento", "perifericos", "audio", "gaming", "gamer",
            "escritorio", "estudio", "oficina", "pc", "computador", "regalo"
    );

    private static final Set<String> QUERY_FILLER_WORDS = Set.copyOf(List.of(
            "hola", "buenas", "buenos", "dias", "tardes", "noches", "por", "favor", "porfa",
            "quiero", "quisiera", "busco", "necesito", "deseo", "dame", "muestrame", "ensename",
            "recomienda", "recomiendame", "recomiendas", "sugiere", "sugieres", "ayudame", "ayuda",
            "tienes", "tienen", "hay", "venden", "vendes", "puedes", "puede", "puedo", "me", "te",
            "un", "una", "unos", "unas", "el", "la", "los", "las", "de", "del", "al", "a", "en",
            "con", "sin", "para", "sobre", "entre", "que", "cual", "cuales", "como", "donde",
            "cuando", "cuanto", "cuanta", "porque", "es", "son", "esta", "estan", "ese", "esa",
            "eso", "este", "esto", "otro", "otra", "otros", "otras", "primero", "segundo", "tercero",
            "vale", "cuesta", "precio", "precios", "barato", "barata", "baratos", "economico", "economica",
            "caro", "cara", "mejor", "mejores", "bueno", "buena", "algo", "alguna", "alguno",
            "comprar", "compra", "comprarlo", "comprarla", "comparar", "compara", "esperar", "conviene",
            "hoy", "ahora", "ver", "saber", "decir", "hacer", "mas", "menos", "muy", "mi", "tu", "su",
            "colombia", "pesos", "cop", "usd", "mil", "millon", "millones", "samp", "tienda", "tiendas",
            "disponible", "disponibles", "producto", "productos", "opcion", "opciones", "catalogo",
            "todo", "todos", "toda", "todas", "activas", "activo", "activos", "envian", "envia", "envio",
            "envios", "gratis", "impuesto", "impuestos", "funciona", "sirve", "diferencia", "significa",
            "real", "reales", "demo", "ejemplo", "ejemplos", "pagar", "pago", "pagos", "confiable",
            "seguro", "garantia", "demora", "llega", "tarda", "tengo", "alcanza", "aqui", "solo",
            "si", "no", "ok", "listo", "tambien", "pero", "momento", "historial", "baja", "sube", "oferta", "ofertas"
    ));

    private static final Pattern GTIN_EXTRACT_PATTERN = Pattern.compile("\\b(\\d{8,14})\\b");
    private static final Pattern MILLIONS_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:millon(?:es)?|m\\b)");
    private static final Pattern THOUSANDS_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:mil\\b|k\\b)");
    private static final Pattern RAW_COP_PATTERN = Pattern.compile("(?:\\$\\s*|presupuesto\\s*(?:de\\s*)?|con\\s+|hasta\\s+)(\\d{1,3}(?:[.,]\\d{3})+|[1-9]\\d{4,7})\\b");

    private final MockAiProvider mockProvider;
    private final GeminiAiProvider geminiProvider;
    private final ToolRegistry toolRegistry;
    private final AiGuardrails guardrails;
    private final OutputValidator outputValidator;
    private volatile String configuredProvider;

    public AiOrchestrator(
            MockAiProvider mockProvider,
            GeminiAiProvider geminiProvider,
            ToolRegistry toolRegistry,
            AiGuardrails guardrails,
            OutputValidator outputValidator,
            @Value("${samp.ai.provider:mock}") String configuredProvider
    ) {
        this.mockProvider = mockProvider;
        this.geminiProvider = geminiProvider;
        this.toolRegistry = toolRegistry;
        this.guardrails = guardrails;
        this.outputValidator = outputValidator;
        this.configuredProvider = configuredProvider;
    }

    public record ChatReply(
            String answer,
            String providerUsed,
            String modelUsed,
            List<String> toolsInvoked,
            boolean validationPassed,
            long latencyMs,
            List<String> recommendedGroupKeys
    ) {
        public ChatReply(
                String answer,
                String providerUsed,
                String modelUsed,
                List<String> toolsInvoked,
                boolean validationPassed,
                long latencyMs
        ) {
            this(answer, providerUsed, modelUsed, toolsInvoked, validationPassed, latencyMs, List.of());
        }
    }

    public ChatReply ask(String rawMessage, String mode, Long budgetCop, String category) {
        return ask(rawMessage, mode, budgetCop, category, List.of());
    }

    public ChatReply ask(
            String rawMessage,
            String mode,
            Long budgetCop,
            String category,
            List<AiProvider.ConversationTurn> history
    ) {
        AiGuardrails.GuardResult guard = guardrails.screen(rawMessage);
        if (!guard.allowed()) {
            return new ChatReply(guard.reason(), "guardrails", "policy", List.of(), false, 1L);
        }

        String sanitized = guard.sanitized();
        Long effectiveBudget = (budgetCop != null && budgetCop > 0) ? budgetCop : extractBudgetFromText(sanitized);
        String intent = classifyIntent(sanitized, mode, history);
        boolean buildMode = "BUILD".equals(intent);

        List<AiTool.ToolResult> evidence = ("SHOPPING".equals(intent) || buildMode)
                ? collectEvidence(sanitized, buildMode, effectiveBudget, category, history)
                : List.of();
        List<String> toolsInvoked = evidence.stream().map(AiTool.ToolResult::toolName).toList();

        AiProvider.AiRequest request = new AiProvider.AiRequest(
                sanitized,
                buildMode ? "BUILD" : "CHAT",
                intent,
                effectiveBudget,
                category,
                evidence,
                history
        );

        AiProvider.AiResponse response = invokeWithFallback(request);
        String userAllowedContext = buildUserAllowedMoneyContext(sanitized, effectiveBudget, history);
        OutputValidator.ValidationResult validation = outputValidator.validate(response.answer(), evidence, userAllowedContext);

        String finalAnswer = validation.passed()
                ? response.answer()
                : mockProvider.chat(request).answer();
        List<String> recommendedKeys = extractRecommendedGroupKeys(evidence);

        return new ChatReply(
                finalAnswer,
                response.providerId(),
                response.model(),
                toolsInvoked,
                validation.passed(),
                response.latencyMs(),
                recommendedKeys
        );
    }

    private String buildUserAllowedMoneyContext(
            String sanitized,
            Long effectiveBudget,
            List<AiProvider.ConversationTurn> history
    ) {
        StringBuilder sb = new StringBuilder();
        if (sanitized != null) {
            sb.append(sanitized).append(' ');
        }
        if (effectiveBudget != null && effectiveBudget > 0) {
            sb.append('$').append(effectiveBudget).append(' ');
        }
        if (history != null) {
            int from = Math.max(0, history.size() - 6);
            for (AiProvider.ConversationTurn turn : history.subList(from, history.size())) {
                if (turn != null && turn.text() != null) {
                    sb.append(turn.text()).append(' ');
                }
            }
        }
        return sb.toString();
    }

    private List<String> extractRecommendedGroupKeys(List<AiTool.ToolResult> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (AiTool.ToolResult r : evidence) {
            if ("buscar_componentes".equals(r.toolName()) && r.data() instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof SearchService.ComparedOffer o) {
                        String key = (o.gtin() != null && !o.gtin().isBlank()) ? o.gtin() : o.storeCode() + "-" + o.id();
                        keys.add(key);
                    }
                }
            } else if ("buscar_productos".equals(r.toolName()) && r.data() instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof SearchService.ProductComparisonGroup g && keys.size() < 4) {
                        keys.add(g.groupKey());
                    }
                }
            }
        }
        return List.copyOf(keys);
    }

    private String classifyIntent(String message, String mode, List<AiProvider.ConversationTurn> history) {
        String normalized = normalizeAscii(message);

        if (GREETING_PATTERN.matcher(normalized).matches()) {
            return "GREETING";
        }
        if (FAREWELL_PATTERN.matcher(normalized).matches()) {
            return "FAREWELL";
        }
        if (THANKS_PATTERN.matcher(normalized).matches()) {
            return "THANKS";
        }
        if (CLEAR_OFF_TOPIC_PATTERN.matcher(normalized).matches()) {
            return "OFF_TOPIC";
        }
        if ("BUILD".equalsIgnoreCase(mode) || looksLikeBuildIntent(normalized)) {
            return "BUILD";
        }
        if (normalized.matches(".*\\b\\d{8,14}\\b.*")) {
            return "SHOPPING";
        }
        for (String kw : SHOPPING_KEYWORDS) {
            if (normalized.contains(kw)) {
                return "SHOPPING";
            }
        }
        // Continuidad conversacional: si ya hay historial activo y el mensaje no es fuera de tema,
        // mantener la guía fluida sobre compras (respuestas cortas como "sí", "para gaming", "el primero", etc.).
        if (history != null && !history.isEmpty() && normalized.length() <= 140) {
            return "SHOPPING";
        }
        return "OFF_TOPIC";
    }

    public String getConfiguredProvider() {
        return configuredProvider;
    }

    public boolean isGeminiConfigured() {
        return geminiProvider.isConfigured();
    }

    public void setConfiguredProvider(String provider) {
        if ("gemini".equalsIgnoreCase(provider)) {
            this.configuredProvider = "gemini";
        } else {
            this.configuredProvider = "mock";
        }
    }

    private AiProvider.AiResponse invokeWithFallback(AiProvider.AiRequest request) {
        if ("gemini".equalsIgnoreCase(configuredProvider) && geminiProvider.isConfigured()) {
            try {
                return geminiProvider.chat(request);
            } catch (RuntimeException ex) {
                LOG.warn("Fallo al invocar Gemini ({}); usando respaldo MockAiProvider.", ex.getMessage());
                return mockProvider.chat(request);
            }
        }
        return mockProvider.chat(request);
    }

    @SuppressWarnings("unchecked")
    private List<AiTool.ToolResult> collectEvidence(
            String query,
            boolean buildMode,
            Long budgetCop,
            String category,
            List<AiProvider.ConversationTurn> history
    ) {
        List<AiTool.ToolResult> results = new ArrayList<>();
        String lower = normalizeAscii(query);

        if (lower.contains("tienda") || lower.contains("envio") || lower.contains("impuesto")
                || lower.contains("aduana") || lower.contains("arancel") || lower.contains("demora")
                || lower.contains("llega") || lower.contains("confiable") || lower.contains("garantia")) {
            toolRegistry.find("listar_tiendas").ifPresent(t -> results.add(t.execute(Map.of())));
        }
        if (lower.contains("como funciona") || lower.contains("ayuda") || lower.contains("demo")
                || lower.contains("puedo hacer") || lower.contains("pagar") || lower.contains("pago")
                || lower.contains("alerta") || lower.contains("favorito") || lower.contains("samp")) {
            toolRegistry.find("consultar_ayuda").ifPresent(t -> results.add(t.execute(Map.of())));
        }

        if (buildMode) {
            long effectiveBudget = (budgetCop != null && budgetCop > 0) ? budgetCop : 3_000_000L;
            String effectiveCategory = inferBuildCategory(lower, category);
            String buildKeyword = extractKeyword(query, history);
            var itemsResult = toolRegistry.find("buscar_componentes")
                    .map(t -> t.execute(Map.of(
                            "query", "*".equals(buildKeyword) ? "" : buildKeyword,
                            "budgetCop", effectiveBudget,
                            "category", effectiveCategory)))
                    .orElse(null);
            if (itemsResult != null) {
                results.add(itemsResult);
                List<SearchService.ComparedOffer> items = itemsResult.data() instanceof List<?> l
                        ? (List<SearchService.ComparedOffer>) l
                        : List.of();
                toolRegistry.find("calcular_total")
                        .ifPresent(t -> results.add(t.execute(Map.of("items", items))));
                toolRegistry.find("validar_compatibilidad")
                        .ifPresent(t -> results.add(t.execute(Map.of(
                                "category", effectiveCategory,
                                "budgetCop", effectiveBudget,
                                "items", items))));
            }
            return results;
        }

        String keyword = extractKeyword(query, history);
        boolean isBrowseAll = "*".equals(keyword);

        // Si ya obtuvimos respuesta de tiendas/ayuda y el usuario NO mencionó un producto concreto ni pidió explorar catálogo,
        // no ensuciar la evidencia con una búsqueda vacía innecesaria.
        boolean purePlatformInfoQuestion = !results.isEmpty() && isBrowseAll
                && !lower.contains("producto") && !lower.contains("catalogo")
                && !lower.contains("disponible") && !lower.contains("recomiend")
                && !lower.contains("quiero") && !lower.contains("busco") && !lower.contains("venden");
        if (purePlatformInfoQuestion) {
            return results;
        }

        AiTool.ToolResult searchResult = toolRegistry.find("buscar_productos")
                .map(t -> t.execute(Map.of("query", keyword)))
                .orElse(null);
        if (searchResult != null) {
            results.add(searchResult);
        }

        boolean foundMatches = searchResult != null && searchResult.success();

        if (foundMatches && !isBrowseAll) {
            toolRegistry.find("comparar_ofertas").ifPresent(t -> results.add(t.execute(Map.of("query", keyword))));
        } else if (!foundMatches && !isBrowseAll) {
            // Registrar intento de comparación solo si se pidió explícitamente comparar o un GTIN
            if (lower.contains("compar") || GTIN_EXTRACT_PATTERN.matcher(query).find()) {
                toolRegistry.find("comparar_ofertas").ifPresent(t -> results.add(t.execute(Map.of("query", keyword))));
            }
        }

        if (foundMatches && !isBrowseAll && (lower.contains("esperar") || lower.contains("comprar")
                || lower.contains("historial") || lower.contains("baj") || lower.contains("conviene")
                || lower.contains("momento") || lower.contains("recomiend"))) {
            toolRegistry.find("historial_precios").ifPresent(t -> results.add(t.execute(Map.of("query", keyword))));
            toolRegistry.find("prediccion_compra").ifPresent(t -> results.add(t.execute(Map.of("query", keyword))));
        }
        return results;
    }

    private String inferBuildCategory(String lower, String explicitCategory) {
        if (explicitCategory != null && !explicitCategory.isBlank() && !"GENERAL".equalsIgnoreCase(explicitCategory)) {
            return explicitCategory.trim();
        }
        if (lower.contains("pc") || lower.contains("computador") || lower.contains("torre")
                || lower.contains("ryzen") || lower.contains("rtx") || lower.contains("am5")) {
            return "PC";
        }
        if (lower.contains("hogar") || lower.contains("cocina") || lower.contains("freidora")) {
            return "HOGAR";
        }
        if (lower.contains("gaming") || lower.contains("gamer")) {
            return "GAMING";
        }
        if (lower.contains("estudio") || lower.contains("oficina") || lower.contains("escritorio")) {
            return "ESTUDIO";
        }
        return "GENERAL";
    }

    private boolean looksLikeBuildIntent(String normalized) {
        return normalized.contains("armar") || normalized.contains("arma ")
                || normalized.contains("armame") || normalized.contains("setup")
                || normalized.contains("kit") || normalized.contains("combo")
                || (normalized.contains("presupuesto") && (normalized.contains("lista")
                || normalized.contains("pc") || normalized.contains("computador")
                || normalized.contains("torre") || normalized.contains("todo")));
    }

    private Long extractBudgetFromText(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String norm = normalizeAscii(message);
        Matcher mMill = MILLIONS_PATTERN.matcher(norm);
        if (mMill.find()) {
            try {
                double val = Double.parseDouble(mMill.group(1).replace(',', '.'));
                long cop = Math.round(val * 1_000_000d);
                if (cop >= 100_000L && cop <= 100_000_000L) {
                    return cop;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        Matcher mThou = THOUSANDS_PATTERN.matcher(norm);
        if (mThou.find()) {
            try {
                double val = Double.parseDouble(mThou.group(1).replace(',', '.'));
                long cop = Math.round(val * 1_000d);
                if (cop >= 10_000L && cop <= 50_000_000L) {
                    return cop;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        Matcher mRaw = RAW_COP_PATTERN.matcher(norm);
        if (mRaw.find()) {
            String digits = mRaw.group(1).replaceAll("[^0-9]", "");
            if (digits.length() >= 5 && digits.length() <= 8) {
                try {
                    return Long.parseLong(digits);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    private String extractKeyword(String message, List<AiProvider.ConversationTurn> history) {
        var gtinMatcher = GTIN_EXTRACT_PATTERN.matcher(message);
        if (gtinMatcher.find()) {
            return gtinMatcher.group(1);
        }

        String norm = normalizeAscii(message);

        // 1. Coincidencia directa con términos conocidos del catálogo o categorías/sinónimos
        for (String known : KNOWN_PRODUCT_TERMS) {
            if (norm.contains(known)) {
                return known;
            }
        }

        // 2. Limpiar palabras de relleno para rescatar el sustantivo que busca el cliente (ej. "tienen iPhone 16 Pro?" -> "iphone 16 pro")
        String cleaned = extractNonFillerPhrase(norm);
        if (!cleaned.isBlank()) {
            return cleaned;
        }

        // 3. Si el mensaje es de seguimiento sin producto explícito ("¿cuál es más barato?", "¿conviene hoy?"),
        // heredar el último tema mencionado en el historial de la conversación.
        if (history != null && !history.isEmpty()) {
            for (int i = history.size() - 1; i >= 0; i--) {
                var turn = history.get(i);
                if (turn == null || turn.text() == null || turn.text().isBlank()) {
                    continue;
                }
                var histGtin = GTIN_EXTRACT_PATTERN.matcher(turn.text());
                if (histGtin.find()) {
                    return histGtin.group(1);
                }
                String histNorm = normalizeAscii(turn.text());
                for (String known : KNOWN_PRODUCT_TERMS) {
                    if (histNorm.contains(known)) {
                        return known;
                    }
                }
            }
        }

        // 4. Consulta exploratoria general ("¿qué tienen disponible?", "¿qué me recomiendas?", "no sé qué comprar")
        return "*";
    }

    private String extractNonFillerPhrase(String norm) {
        String stripped = norm.replaceAll("[^a-z0-9\\s-]", " ");
        List<String> kept = new ArrayList<>();
        for (String tok : stripped.split("\\s+")) {
            if (tok.length() >= 2 && !QUERY_FILLER_WORDS.contains(tok) && !tok.matches("\\d{1,3}")) {
                kept.add(tok);
            }
        }
        if (kept.isEmpty()) {
            return "";
        }
        String joined = String.join(" ", kept);
        return joined.length() > 45 ? joined.substring(0, 45).trim() : joined;
    }

    private String normalizeAscii(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").replaceAll("\\s+", " ");
    }
}
