package co.edu.upc.samp.servicios.ia.herramientas;

import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.servicios.BuyOrWaitAdvisor;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.ia.AiTool;
import co.edu.upc.samp.servicios.ia.BuildValidationService;
import co.edu.upc.samp.servicios.ia.CompatibilityRule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Registro de las 10 herramientas de solo lectura ({@link AiTool}) exigidas en la especificación v2.0
 * para que el asistente de IA consulte todo el catálogo de SAMP, entienda consultas coloquiales o
 * imprecisas en español, compare múltiples opciones, revise historiales y arme configuraciones
 * de cualquier categoría sin inventar datos.
 */
@Configuration
public class CatalogAiToolsConfig {

    private static final Set<String> STOPWORDS = Set.copyOf(List.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "al", "a", "en",
            "con", "sin", "por", "para", "sobre", "entre", "que", "cual", "cuales", "como", "donde",
            "cuando", "cuanto", "cuanta", "cuantos", "quiero", "busco", "necesito", "deseo", "quisiera",
            "dame", "muestrame", "ensename", "recomienda", "recomiendame", "recomiendas", "sugieres",
            "sugiere", "ayudame", "ayuda", "puedes", "puede", "tienes", "tienen", "hay", "venden",
            "vendes", "tengo", "algo", "alguna", "alguno", "algunos", "mejor", "mejores", "bueno",
            "buena", "buenos", "buenas", "barato", "barata", "baratos", "economico", "economica",
            "economicos", "caro", "precio", "precios", "vale", "cuesta", "comprar", "compra",
            "producto", "productos", "opcion", "opciones", "ver", "mas", "menos", "muy", "mi", "tu",
            "su", "me", "te", "se", "lo", "le", "les", "nos", "este", "esta", "ese", "esa", "eso",
            "aqui", "alla", "hoy", "ahora", "porfa", "favor", "hola", "colombia", "pesos",
            "cop", "usd", "mil", "millon", "millones", "samp", "tienda", "tiendas", "catalogo",
            "disponible", "disponibles", "sirve", "conviene", "esperar", "comparar", "compara"
    ));

    private static final Set<String> GENERIC_MODIFIERS = Set.of(
            "pro", "max", "plus", "mini", "ultra", "lite", "air", "xl", "v2", "gen", "nuevo", "nueva", "original"
    );

    private static final Map<String, List<String>> SYNONYMS = Map.ofEntries(
            Map.entry("cascos", List.of("audifono", "sony", "audio")),
            Map.entry("auricular", List.of("audifono", "sony", "audio")),
            Map.entry("auriculares", List.of("audifono", "sony", "audio")),
            Map.entry("diadema", List.of("audifono", "sony", "audio")),
            Map.entry("headset", List.of("audifono", "sony", "audio")),
            Map.entry("musica", List.of("audifono", "sony", "audio")),
            Map.entry("sonido", List.of("audifono", "sony", "audio")),
            Map.entry("raton", List.of("mouse", "logitech", "g502")),
            Map.entry("ratones", List.of("mouse", "logitech", "g502")),
            Map.entry("mouses", List.of("mouse", "logitech")),
            Map.entry("teclados", List.of("teclado", "keychron")),
            Map.entry("keyboard", List.of("teclado", "keychron")),
            Map.entry("pantalla", List.of("monitor", "ultragear", "lg")),
            Map.entry("pantallas", List.of("monitor", "ultragear", "lg")),
            Map.entry("monitores", List.of("monitor", "ultragear", "lg")),
            Map.entry("video", List.of("rtx", "grafica", "gpu", "4060")),
            Map.entry("grafica", List.of("rtx", "4060", "gpu", "asus")),
            Map.entry("gpu", List.of("rtx", "4060", "grafica", "asus")),
            Map.entry("proce", List.of("procesador", "ryzen", "cpu")),
            Map.entry("procesadores", List.of("procesador", "ryzen", "cpu")),
            Map.entry("cpu", List.of("procesador", "ryzen", "7600")),
            Map.entry("placa", List.of("madre", "b650", "msi", "board")),
            Map.entry("motherboard", List.of("madre", "b650", "msi", "board")),
            Map.entry("board", List.of("madre", "b650", "msi")),
            Map.entry("memoria", List.of("ram", "ddr5", "corsair", "vengeance")),
            Map.entry("memorias", List.of("ram", "ddr5", "corsair")),
            Map.entry("disco", List.of("ssd", "nvme", "kingston", "nv3", "almacenamiento")),
            Map.entry("discos", List.of("ssd", "nvme", "kingston", "almacenamiento")),
            Map.entry("duro", List.of("ssd", "nvme", "kingston", "almacenamiento")),
            Map.entry("solido", List.of("ssd", "nvme", "kingston")),
            Map.entry("fuentes", List.of("fuente", "cx650", "psu", "corsair")),
            Map.entry("psu", List.of("fuente", "cx650", "corsair")),
            Map.entry("poder", List.of("fuente", "cx650", "corsair")),
            Map.entry("chasis", List.of("gabinete", "nzxt", "h5")),
            Map.entry("caja", List.of("gabinete", "nzxt", "h5")),
            Map.entry("case", List.of("gabinete", "nzxt", "h5")),
            Map.entry("torre", List.of("gabinete", "nzxt", "ryzen", "rtx")),
            Map.entry("ventilador", List.of("disipador", "cooler", "deepcool", "ak400")),
            Map.entry("refrigeracion", List.of("disipador", "cooler", "deepcool", "ak400")),
            Map.entry("cooler", List.of("disipador", "deepcool", "ak400")),
            Map.entry("cocina", List.of("freidora", "ninja", "hogar")),
            Map.entry("airfryer", List.of("freidora", "ninja")),
            Map.entry("air", List.of("freidora", "ninja")),
            Map.entry("fryer", List.of("freidora", "ninja")),
            Map.entry("electrodomestico", List.of("freidora", "ninja", "hogar")),
            Map.entry("electrodomesticos", List.of("freidora", "ninja", "hogar")),
            Map.entry("adaptador", List.of("hub", "usb", "ugreen")),
            Map.entry("multipuerto", List.of("hub", "usb", "ugreen")),
            Map.entry("puertos", List.of("hub", "usb", "ugreen")),
            Map.entry("crema", List.of("nutella", "avellana", "alimento")),
            Map.entry("chocolate", List.of("nutella", "avellana", "alimento")),
            Map.entry("dulce", List.of("nutella", "alimento")),
            Map.entry("comida", List.of("nutella", "alimento")),
            Map.entry("mercado", List.of("nutella", "alimento")),
            Map.entry("gaming", List.of("gamer", "mouse", "teclado", "monitor", "rtx", "ryzen")),
            Map.entry("gamer", List.of("gaming", "mouse", "teclado", "monitor", "rtx", "ryzen")),
            Map.entry("jugar", List.of("gamer", "mouse", "teclado", "monitor", "rtx", "ryzen")),
            Map.entry("videojuegos", List.of("gamer", "mouse", "teclado", "monitor", "rtx", "ryzen")),
            Map.entry("estudiar", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("estudio", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("universidad", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("oficina", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("trabajo", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("trabajar", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("escritorio", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("setup", List.of("monitor", "teclado", "mouse", "hub", "audifono")),
            Map.entry("pc", List.of("ryzen", "b650", "ddr5", "rtx", "ssd", "fuente", "gabinete", "disipador")),
            Map.entry("computador", List.of("ryzen", "b650", "ddr5", "rtx", "ssd", "fuente", "gabinete", "disipador")),
            Map.entry("regalo", List.of("audifono", "mouse", "teclado", "freidora", "nutella"))
    );

    private SearchQuery buildQuery(String q) {
        String clean = q == null ? "" : q.trim();
        if (clean.matches("\\d{8,14}")) {
            return SearchQuery.byGtin(clean);
        }
        if (clean.isBlank() || "*".equals(clean)) {
            return new SearchQuery("", "", "", "COP", 60);
        }
        return new SearchQuery(clean, "", "", "COP", 40);
    }

    /**
     * Búsqueda inteligente tolerante a lenguaje natural, sinónimos en español, tildes y plurales.
     * Si la consulta es amplia/exploratoria devuelve el catálogo completo; si no hay coincidencia literal
     * intenta expandir sinónimos y puntuar relevancia sobre el catálogo completo.
     */
    private List<SearchService.ProductComparisonGroup> smartSearchGroups(SearchService searchService, String rawQuery) {
        String clean = rawQuery == null ? "" : rawQuery.trim();
        if (clean.matches("\\d{8,14}")) {
            return searchService.search(SearchQuery.byGtin(clean), false).groups();
        }
        if (clean.isBlank() || "*".equals(clean)) {
            return searchService.search(new SearchQuery("", "", "", "COP", 60), false).groups();
        }

        // 1. Intento directo
        var direct = searchService.search(buildQuery(clean), false).groups();
        if (!direct.isEmpty()) {
            return direct;
        }

        // 2. Búsqueda semántica/sinónimos sobre el catálogo completo
        List<String> meaningfulTokens = extractMeaningfulTokens(clean);
        if (meaningfulTokens.isEmpty()) {
            return searchService.search(new SearchQuery("", "", "", "COP", 60), false).groups();
        }

        // Si el usuario buscó un sustantivo/marca principal más modificadores genéricos ("iphone pro"),
        // filtrar los modificadores genéricos para que "pro" nunca empareje productos ajenos como "MSI PRO".
        List<String> coreTokens = meaningfulTokens.stream()
                .filter(t -> !GENERIC_MODIFIERS.contains(t))
                .toList();
        List<String> effectiveTokens = coreTokens.isEmpty() ? meaningfulTokens : coreTokens;

        Set<String> expanded = new LinkedHashSet<>();
        for (String tok : effectiveTokens) {
            expanded.add(tok);
            if (tok.length() > 4 && tok.endsWith("es")) {
                expanded.add(tok.substring(0, tok.length() - 2));
            } else if (tok.length() > 3 && tok.endsWith("s")) {
                expanded.add(tok.substring(0, tok.length() - 1));
            }
            List<String> syns = SYNONYMS.get(tok);
            if (syns != null) {
                expanded.addAll(syns);
            }
        }

        List<SearchService.ProductComparisonGroup> allGroups = searchService
                .search(new SearchQuery("", "", "", "COP", 60), false).groups();

        record ScoredGroup(SearchService.ProductComparisonGroup group, int score) {}
        List<ScoredGroup> scored = new ArrayList<>();
        for (var group : allGroups) {
            String haystack = normalizeAscii(buildGroupSearchableText(group));
            int score = 0;
            for (String tok : expanded) {
                if (tok.length() >= 2 && containsWordOrTerm(haystack, tok)) {
                    score += effectiveTokens.contains(tok) ? 3 : 1;
                }
            }
            if (score > 0) {
                scored.add(new ScoredGroup(group, score));
            }
        }
        return scored.stream()
                .sorted(Comparator.comparingInt(ScoredGroup::score).reversed()
                        .thenComparing(sg -> sg.group().bestOffer().totalInTarget().getAmount()))
                .map(ScoredGroup::group)
                .toList();
    }

    private boolean containsWordOrTerm(String haystack, String token) {
        if (token.length() <= 3) {
            return haystack.matches(".*\\b" + java.util.regex.Pattern.quote(token) + "\\b.*");
        }
        return haystack.contains(token);
    }

    private String buildGroupSearchableText(SearchService.ProductComparisonGroup group) {
        StringBuilder sb = new StringBuilder();
        sb.append(group.canonicalTitle()).append(' ');
        if (group.brand() != null) sb.append(group.brand()).append(' ');
        if (group.gtin() != null) sb.append(group.gtin()).append(' ');
        var best = group.bestOffer();
        if (best != null) {
            sb.append(best.storeName()).append(' ');
            best.attributes().forEach((k, v) -> sb.append(k).append(' ').append(v).append(' '));
        }
        return sb.toString();
    }

    private List<String> extractMeaningfulTokens(String raw) {
        String norm = normalizeAscii(raw).replaceAll("[^a-z0-9\\s-]", " ");
        List<String> out = new ArrayList<>();
        for (String tok : norm.split("\\s+")) {
            if (tok.length() >= 2 && !STOPWORDS.contains(tok) && !tok.matches("\\d{1,3}")) {
                out.add(tok);
            }
        }
        return out;
    }

    private String formatGroupBrief(SearchService.ProductComparisonGroup g) {
        var best = g.bestOffer();
        String cat = best.attributes().getOrDefault("categoria", "General");
        String specs = best.attributes().entrySet().stream()
                .filter(e -> !Set.of("categoria", "fuente", "componente", "cpu_tier", "gpu_tier").contains(e.getKey()))
                .limit(3)
                .map(e -> e.getKey() + ": " + e.getValue())
                .collect(Collectors.joining(", "));
        String specSuffix = specs.isBlank() ? "" : " [" + specs + "]";
        return String.format("%s (%s) — desde $%,.0f COP en %s (%s, %s, %d oferta%s)%s",
                g.canonicalTitle(),
                cat,
                best.totalInTarget().getAmount(),
                best.storeName(),
                best.dataKind(),
                best.completeTotal() ? "total completo" : "costos pendientes",
                g.offers().size(),
                g.offers().size() == 1 ? "" : "s",
                specSuffix);
    }

    private String buildCatalogSnapshotSummary(SearchService searchService) {
        List<SearchService.ProductComparisonGroup> allGroups = searchService
                .search(new SearchQuery("", "", "", "COP", 60), false).groups();
        if (allGroups.isEmpty()) {
            return "Catálogo sin ofertas activas en este momento.";
        }
        Map<String, List<SearchService.ProductComparisonGroup>> byCat = new LinkedHashMap<>();
        for (var g : allGroups) {
            String cat = g.bestOffer().attributes().getOrDefault("categoria", "General");
            byCat.computeIfAbsent(cat, k -> new ArrayList<>()).add(g);
        }
        StringBuilder sb = new StringBuilder("Catálogo disponible actualmente en SAMP (")
                .append(allGroups.size()).append(" productos en ").append(byCat.size()).append(" categorías): ");
        List<String> catLines = new ArrayList<>();
        for (var entry : byCat.entrySet()) {
            String items = entry.getValue().stream()
                    .limit(3)
                    .map(g -> String.format("%s ($%,.0f COP)", g.canonicalTitle(), g.bestOffer().totalInTarget().getAmount()))
                    .collect(Collectors.joining(", "));
            catLines.add(entry.getKey() + ": " + items);
        }
        sb.append(String.join(" | ", catLines));
        return sb.toString();
    }

    private String normalizeAscii(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").replaceAll("\\s+", " ");
    }

    @Bean
    public AiTool searchProductsTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "buscar_productos";
            }

            @Override
            public String description() {
                return "Busca productos en todo el catálogo de las 5 tiendas para Colombia por texto natural, sinónimos, categoría o GTIN.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String q = String.valueOf(args.getOrDefault("query", "")).trim();
                boolean browseAll = q.isBlank() || "*".equals(q);
                List<SearchService.ProductComparisonGroup> groups = smartSearchGroups(searchService, q);

                if (groups.isEmpty()) {
                    String snapshot = buildCatalogSnapshotSummary(searchService);
                    return new ToolResult(
                            name(),
                            false,
                            "No hay ofertas disponibles actualmente en el catálogo de SAMP para «" + q + "». " + snapshot,
                            List.of()
                    );
                }

                int maxItems = browseAll ? 15 : 10;
                String prefix = browseAll
                        ? "Panorama del catálogo actual (" + groups.size() + " productos disponibles): "
                        : "Encontrados " + groups.size() + " producto(s) para «" + q + "»: ";
                String summary = prefix + groups.stream()
                        .limit(maxItems)
                        .map(CatalogAiToolsConfig.this::formatGroupBrief)
                        .collect(Collectors.joining("; "));
                return new ToolResult(name(), true, summary, groups);
            }
        };
    }

    @Bean
    public AiTool getProductTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "obtener_producto";
            }

            @Override
            public String description() {
                return "Obtiene ficha detallada y atributos verificados de un producto por su clave o GTIN.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String key = String.valueOf(args.getOrDefault("key", ""));
                var group = searchService.findGroupByKey(key, "COP");
                if (group == null) {
                    return new ToolResult(name(), false, "No se encontró ficha para " + key, null);
                }
                String attrs = group.bestOffer().attributes().entrySet().stream()
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .collect(Collectors.joining(", "));
                String summary = String.format("%s (%s) | GTIN: %s | %d oferta(s) activas | Atributos: %s",
                        group.canonicalTitle(), group.brand(),
                        group.gtin() == null ? "Sin GTIN" : group.gtin(),
                        group.offers().size(),
                        attrs.isBlank() ? "Sin atributos extra" : attrs);
                return new ToolResult(name(), true, summary, group);
            }
        };
    }

    @Bean
    public AiTool compareOffersTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "comparar_ofertas";
            }

            @Override
            public String description() {
                return "Compara todas las ofertas equivalentes de los mejores productos coincidentes ordenadas por total estimado.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String q = String.valueOf(args.getOrDefault("query", "")).trim();
                List<SearchService.ProductComparisonGroup> groups = smartSearchGroups(searchService, q);
                if (groups.isEmpty()) {
                    return new ToolResult(name(), false, "Sin ofertas directas para comparar para «" + q + "».", List.of());
                }
                List<String> comparisons = new ArrayList<>();
                List<SearchService.ComparedOffer> allOffers = new ArrayList<>();
                for (var group : groups.stream().limit(3).toList()) {
                    String lines = group.offers().stream()
                            .map(o -> String.format("%s: $%,.0f COP (%s, envío: %s, impuestos: %s, dato %s)",
                                    o.storeName(),
                                    o.totalInTarget().getAmount(),
                                    o.comparisonLabel(),
                                    o.shippingKnown() ? (o.shippingCost() == null || o.shippingCost().isZero() ? "Gratis" : o.shippingCost()) : "Desconocido",
                                    o.taxKnown() ? (o.taxAmount() == null || o.taxAmount().isZero() ? "Incluidos/$0" : o.taxAmount()) : "Desconocidos",
                                    o.dataKind()))
                            .collect(Collectors.joining(" | "));
                    comparisons.add(group.canonicalTitle() + " -> " + lines);
                    allOffers.addAll(group.offers());
                }
                return new ToolResult(name(), true, String.join(" || ", comparisons), allOffers);
            }
        };
    }

    @Bean
    public AiTool priceHistoryTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "historial_precios";
            }

            @Override
            public String description() {
                return "Consulta el comportamiento histórico de los últimos 30 días de un producto.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String q = String.valueOf(args.getOrDefault("query", ""));
                var groups = smartSearchGroups(searchService, q);
                if (groups.isEmpty()) {
                    return new ToolResult(name(), false, "Sin historial disponible para «" + q + "».", List.of());
                }
                var top = groups.getFirst();
                BuyOrWaitAdvisor.BuyAdvice advice = top.buyAdvice();
                String summary = String.format("%s — últimos %d días (%s): mínimo $%,.0f COP, promedio $%,.0f COP, máximo $%,.0f COP.",
                        top.canonicalTitle(),
                        advice.history().size(),
                        top.bestOffer().dataKind(),
                        advice.min30dCop(), advice.avg30dCop(), advice.max30dCop());
                return new ToolResult(name(), true, summary, advice.history());
            }
        };
    }

    @Bean
    public AiTool buyOrWaitTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "prediccion_compra";
            }

            @Override
            public String description() {
                return "Emite la recomendación transparente Comprar o Esperar (RF-22) basada en 30 días.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String q = String.valueOf(args.getOrDefault("query", ""));
                var groups = smartSearchGroups(searchService, q);
                if (groups.isEmpty()) {
                    return new ToolResult(name(), false, "No hay suficiente historial para recomendar sobre «" + q + "».", null);
                }
                var top = groups.getFirst();
                BuyOrWaitAdvisor.BuyAdvice advice = top.buyAdvice();
                return new ToolResult(name(), true,
                        top.canonicalTitle() + " -> " + advice.recommendation() + ": " + advice.reason(), advice);
            }
        };
    }

    @Bean
    public AiTool listStoresTool() {
        return new AiTool() {
            @Override
            public String name() {
                return "listar_tiendas";
            }

            @Override
            public String description() {
                return "Lista las 5 tiendas configuradas para Colombia con sus fortalezas y políticas.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String summary = "Tiendas activas en Colombia: Falabella Colombia (catálogo REAL en vivo, retiro gratis en tienda y garantías locales), "
                        + "AliExpress Choice (catálogo REAL en vivo, 10-15 días, envíos/impuestos según vendedor), "
                        + "Mercado Libre Colombia (catálogo DEMO de referencia, 24-48h, Mercado Pago), "
                        + "Amazon con envío a Colombia (catálogo DEMO de referencia, envío gratis >$35 USD, depósito de importación claro >$200 USD) y "
                        + "Temu Colombia (catálogo DEMO de referencia, envío estándar gratis 1-2 semanas).";
                return new ToolResult(name(), true, summary, List.of(
                        "FALABELLA_CO", "ALIEXPRESS_CO", "MERCADOLIBRE_CO", "AMAZON_CO", "TEMU_CO"));
            }
        };
    }

    @Bean
    public AiTool searchBuildItemsTool(SearchService searchService) {
        return new AiTool() {
            @Override
            public String name() {
                return "buscar_componentes";
            }

            @Override
            public String description() {
                return "Selecciona artículos del catálogo para armar cualquier lista o configuración dentro del presupuesto.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String q = normalizeAscii(String.valueOf(args.getOrDefault("query", "")));
                String requestedCategory = normalizeAscii(String.valueOf(args.getOrDefault("category", "GENERAL")));
                String combined = (q + " " + requestedCategory).trim();
                long budget = args.get("budgetCop") instanceof Number n ? n.longValue() : Long.MAX_VALUE;
                var response = searchService.search(new SearchQuery("", "", "", "COP", 60), false);
                var candidates = response.groups().stream()
                        .map(SearchService.ProductComparisonGroup::bestOffer)
                        .filter(o -> o.totalInTarget().getAmount().longValue() <= budget)
                        .toList();

                boolean pcIntent = combined.contains("pc") || combined.contains("computador") || combined.contains("torre")
                        || combined.contains("hardware") || combined.contains("ryzen") || combined.contains("rtx")
                        || combined.contains("motherboard") || combined.contains("placa") || combined.contains("am5");
                boolean techIntent = combined.contains("escritorio") || combined.contains("setup")
                        || combined.contains("estudio") || combined.contains("oficina") || combined.contains("trabajo")
                        || combined.contains("audio") || combined.contains("gaming") || combined.contains("gamer")
                        || combined.contains("perifer") || combined.contains("tecnolog")
                        || combined.contains("monitor") || combined.contains("teclado") || combined.contains("mouse");
                boolean homeIntent = combined.contains("hogar") || combined.contains("cocina") || combined.contains("freidora")
                        || combined.contains("electrodom") || combined.contains("casa");
                boolean foodIntent = combined.contains("mercado") || combined.contains("alimento") || combined.contains("nutella");

                List<SearchService.ComparedOffer> selected = new ArrayList<>();
                if (pcIntent) {
                    List<String> pcOrder = List.of("CPU", "MOTHERBOARD", "RAM", "GPU", "STORAGE", "PSU", "CASE", "COOLER");
                    long running = 0L;
                    for (String role : pcOrder) {
                        var matchOpt = candidates.stream()
                                .filter(o -> role.equalsIgnoreCase(o.attributes().getOrDefault("componente", "")))
                                .findFirst();
                        if (matchOpt.isPresent()) {
                            var item = matchOpt.get();
                            long cost = item.totalInTarget().getAmount().longValue();
                            if (running + cost <= budget) {
                                selected.add(item);
                                running += cost;
                            }
                        }
                    }
                }

                if (selected.isEmpty()) {
                    List<SearchService.ComparedOffer> prioritized = candidates.stream()
                            .filter(o -> {
                                String cat = normalizeAscii(o.attributes().getOrDefault("categoria", ""));
                                String title = normalizeAscii(o.title());
                                if (pcIntent) {
                                    return cat.contains("componente") || cat.contains("almacenamiento")
                                            || o.attributes().containsKey("componente");
                                }
                                if (techIntent) {
                                    return cat.contains("audio") || cat.contains("perifer")
                                            || cat.contains("accesorio") || cat.contains("monitor") || cat.contains("almacenamiento")
                                            || title.contains("mouse") || title.contains("audifono")
                                            || title.contains("hub") || title.contains("usb")
                                            || title.contains("sony") || title.contains("logitech")
                                            || title.contains("monitor") || title.contains("teclado") || title.contains("ssd");
                                }
                                if (homeIntent) {
                                    return cat.contains("hogar") || title.contains("freidora") || title.contains("horno");
                                }
                                if (foodIntent) {
                                    return cat.contains("alimento") || title.contains("nutella");
                                }
                                if (!"general".equals(requestedCategory) && !requestedCategory.isBlank()) {
                                    return cat.contains(requestedCategory) || title.contains(requestedCategory);
                                }
                                return q.isBlank() || "*".equals(q) || title.contains(q) || cat.contains(q);
                            })
                            .toList();

                    boolean specificCategoryRequested = pcIntent || techIntent || homeIntent || foodIntent
                            || (!"general".equals(requestedCategory) && !requestedCategory.isBlank());
                    List<SearchService.ComparedOffer> pool = prioritized.isEmpty()
                            ? (specificCategoryRequested ? List.of() : candidates)
                            : prioritized;

                    long running = 0L;
                    for (var item : pool) {
                        long cost = item.totalInTarget().getAmount().longValue();
                        if (running + cost <= budget && selected.size() < 4) {
                            selected.add(item);
                            running += cost;
                        }
                    }
                }
                if (selected.isEmpty()) {
                    String snapshot = buildCatalogSnapshotSummary(searchService);
                    return new ToolResult(name(), false,
                            "No encontramos artículos disponibles de esa categoría dentro del presupuesto indicado. " + snapshot,
                            List.of());
                }
                String summary = selected.stream()
                        .map(o -> String.format("%s ($%,.0f COP en %s)",
                                o.title(), o.totalInTarget().getAmount(), o.storeName()))
                        .collect(Collectors.joining(" + "));
                return new ToolResult(name(), true, "Artículos seleccionados: " + summary, selected);
            }
        };
    }

    @Bean
    public AiTool validateBuildTool(BuildValidationService validationService) {
        return new AiTool() {
            @Override
            public String name() {
                return "validar_compatibilidad";
            }

            @Override
            public String description() {
                return "Valida presupuesto, costos desconocidos y compatibilidad técnica de una lista armada.";
            }

            @Override
            @SuppressWarnings("unchecked")
            public ToolResult execute(Map<String, Object> args) {
                String category = String.valueOf(args.getOrDefault("category", "GENERAL"));
                BigDecimal budget = args.get("budgetCop") instanceof Number n
                        ? BigDecimal.valueOf(n.longValue())
                        : BigDecimal.ZERO;
                List<SearchService.ComparedOffer> items = args.get("items") instanceof List<?> list
                        ? (List<SearchService.ComparedOffer>) list
                        : List.of();
                var evals = validationService.validate(new CompatibilityRule.BuildProposal(category, budget, items));
                String summary = evals.stream()
                        .map(e -> (e.passed() ? "[OK] " : "[" + e.severity() + "] ") + e.message())
                        .collect(Collectors.joining(" | "));
                return new ToolResult(name(), true, summary, evals);
            }
        };
    }

    @Bean
    public AiTool calculateTotalTool(BuildValidationService validationService) {
        return new AiTool() {
            @Override
            public String name() {
                return "calcular_total";
            }

            @Override
            public String description() {
                return "Suma el total estimado en COP de los artículos elegidos indicando si faltan costos.";
            }

            @Override
            @SuppressWarnings("unchecked")
            public ToolResult execute(Map<String, Object> args) {
                List<SearchService.ComparedOffer> items = args.get("items") instanceof List<?> list
                        ? (List<SearchService.ComparedOffer>) list
                        : List.of();
                BigDecimal total = validationService.calculateTotal(items);
                boolean allComplete = items.stream().allMatch(SearchService.ComparedOffer::completeTotal);
                String summary = String.format("Total estimado de %d artículo(s): $%,.0f COP (%s).",
                        items.size(), total, allComplete ? "costos completos" : "total incompleto por envíos/impuestos pendientes");
                return new ToolResult(name(), true, summary, total);
            }
        };
    }

    @Bean
    public AiTool helpKnowledgeTool() {
        return new AiTool() {
            @Override
            public String name() {
                return "consultar_ayuda";
            }

            @Override
            public String description() {
                return "Explica cómo funciona SAMP, su transparencia de precios, alertas, favoritos y la diferencia entre REAL y DEMO.";
            }

            @Override
            public ToolResult execute(Map<String, Object> args) {
                String summary = "SAMP (Sistema Automatizado de Mejores Precios) compara ofertas en tiempo real y de referencia entre "
                        + "Falabella Colombia (REAL), AliExpress Choice (REAL), Mercado Libre, Amazon con envío a Colombia y Temu (DEMO). "
                        + "Muestra siempre precios unificados en COP, moneda original, fecha de consulta y señala explícitamente como 'Desconocido' "
                        + "cualquier envío o impuesto no confirmado (nunca lo asume como $0). En la ficha de cada producto puedes ver el historial de 30 días "
                        + "con recomendación Comprar/Esperar, guardar favoritos, crear alertas de precio objetivo y guardar listas armadas por IA. "
                        + "SAMP no procesa pagos ni vende directo: cada botón te lleva a la tienda oficial correspondiente.";
                return new ToolResult(name(), true, summary, null);
            }
        };
    }
}
