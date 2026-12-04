package co.edu.upc.samp.servicios.ia;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Proveedor de IA conectado a Google Gemini mediante su API REST oficial.
 *
 * <p>Actúa como asesor de compras consultivo en español para Colombia: entiende preguntas
 * coloquiales o imprecisas ("quiero un teclado", "algo para estudiar", "¿qué tienen disponible?"),
 * guía proactivamente al comprador con preguntas breves, informa honestamente cuando un producto
 * no está disponible en el catálogo y fundamenta cada precio en la evidencia verificada de SAMP.
 */
@Component
public class GeminiAiProvider implements AiProvider {

    private static final Logger LOG = LoggerFactory.getLogger(GeminiAiProvider.class);

    private static final String SYSTEM_INSTRUCTION = """
            Eres el asistente experto de compras de SAMP (Sistema Automatizado de Mejores Precios) para Colombia.
            Hablas en español natural, cercano, ágil y consultivo, como el mejor asesor de una tienda moderna.

            Reglas obligatorias de comportamiento:
            1. Saludos, despedidas y cortesía:
               - Responde de forma cálida, natural y breve a saludos, agradecimientos o despedidas, ofreciendo ayuda para encontrar productos, comparar precios o armar una compra.
            2. Consultas abiertas, imprecisas o coloquiales (ej. "quiero un teclado", "busco unos cascos", "algo para estudiar", "¿qué me recomiendas?"):
               - El usuario NO tiene que escribir el nombre exacto del producto.
               - Usa la "Evidencia verificada del catálogo de SAMP" para recomendar directamente las mejores opciones disponibles que encajen con su necesidad, explicando en lenguaje simple sus ventajas, precio exacto en COP y tienda.
               - Al final, haz 1 o 2 preguntas cortas y útiles para guiarlo hacia lo que realmente busca (por ejemplo: uso principal, presupuesto aproximado o si prefiere envío rápido local vs precio internacional).
            3. Productos o categorías NO disponibles en el catálogo actual:
               - Si la evidencia indica que SAMP no tiene ofertas disponibles para lo que pidió (ej. iPhone, PS5, nevera, bicicleta), dilo con total honestidad y claridad desde el inicio. NUNCA inventes productos, disponibilidad ni precios.
               - A continuación, da 1 consejo breve y útil para comprarlo bien en Colombia y, si existe algo relacionado en el catálogo disponible mostrado en la evidencia, sugiérelo como alternativa o pregúntale si desea explorar otra categoría disponible.
            4. Preguntas básicas, técnicas o de uso de SAMP:
               - Responde con claridad cualquier duda sobre compras, diferencias técnicas (ej. DDR5, AM5, IPS 144Hz, NVMe, switches mecánicos, DPI, compatibilidad de PC), envíos e impuestos en Colombia (ej. compras >$200 USD en Amazon), alertas de precio, favoritos o diferencia entre datos REAL y DEMO.
            5. Transparencia estricta de precios y plataforma:
               - Cita ÚNICAMENTE montos en COP que aparezcan exactamente en la evidencia verificada (o en el presupuesto que dio el usuario). NUNCA inventes ni estimes precios nuevos.
               - Aclara siempre cuando una oferta es de catálogo de ejemplo (DEMO) o cuando su envío/impuesto es desconocido (nunca lo asumas como gratis o $0).
               - SAMP compara precios y redirige a la tienda oficial; nunca procesa pagos dentro de la plataforma.
            6. Preguntas totalmente fuera de tema (chistes, política, tareas escolares, recetas, consejos médicos/legales, horóscopo):
               - No desarrolles ese tema; responde amablemente con:
                 "Soy el asistente de compras de SAMP y estoy aquí esperando tu pregunta relacionada con productos, comparación de precios en tiendas de Colombia o para ayudarte a armar una lista con tu presupuesto. ¿Qué producto te gustaría consultar hoy?"
            7. Estilo: Claro, estructurado, escaneable y sin rodeos innecesarios.
            """;

    private final String apiKey;
    private final String primaryModel;
    private volatile HttpClient httpClient;

    public GeminiAiProvider(
            @Value("${samp.ai.gemini-api-key:}") String apiKey,
            @Value("${samp.ai.model:gemini-3.1-flash-lite}") String model
    ) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.primaryModel = (model == null || model.isBlank()) ? "gemini-3.1-flash-lite" : model.trim();
    }

    private HttpClient client() {
        if (httpClient == null) {
            synchronized (this) {
                if (httpClient == null) {
                    httpClient = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(8))
                            .build();
                }
            }
        }
        return httpClient;
    }

    @Override
    public String id() {
        return "gemini";
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public AiResponse chat(AiRequest request) {
        if (!isConfigured()) {
            throw new IllegalStateException("La clave GEMINI_API_KEY no está configurada.");
        }

        List<String> candidateModels = buildModelFallbackOrder();
        RuntimeException lastError = null;

        for (String candidateModel : candidateModels) {
            try {
                return callModel(candidateModel, request);
            } catch (RuntimeException ex) {
                lastError = ex;
                LOG.warn("Modelo Gemini '{}' no disponible ({}); probando siguiente alternativa.",
                        candidateModel, ex.getMessage());
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("Ningún modelo Gemini respondió.");
    }

    private List<String> buildModelFallbackOrder() {
        Set<String> ordered = new LinkedHashSet<>();
        ordered.add(primaryModel);
        ordered.add("gemini-3.1-flash-lite");
        ordered.add("gemini-3.8-flash");
        return List.copyOf(ordered);
    }

    private AiResponse callModel(String targetModel, AiRequest request) {
        long start = System.currentTimeMillis();
        JsonObject body = buildPayload(request);
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
                + targetModel + ":generateContent";

        try {
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();

            HttpResponse<String> response = client().send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("HTTP " + response.statusCode() + " en modelo " + targetModel);
            }

            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonArray candidates = json.getAsJsonArray("candidates");
            if (candidates == null || candidates.isEmpty()) {
                throw new IllegalStateException("Gemini devolvió una respuesta sin candidatos.");
            }
            JsonArray parts = candidates.get(0).getAsJsonObject()
                    .getAsJsonObject("content")
                    .getAsJsonArray("parts");
            StringBuilder answer = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                JsonObject part = parts.get(i).getAsJsonObject();
                if (part.has("text")) {
                    answer.append(part.get("text").getAsString());
                }
            }
            String text = answer.toString().trim();
            if (text.isBlank()) {
                throw new IllegalStateException("Gemini devolvió texto vacío.");
            }

            long elapsed = System.currentTimeMillis() - start;
            return new AiResponse(id(), targetModel, text, Math.max(20, text.length() / 4), elapsed);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Error de red al consultar Gemini (" + targetModel + ").", e);
        }
    }

    private JsonObject buildPayload(AiRequest request) {
        JsonObject body = new JsonObject();

        JsonObject sysPart = new JsonObject();
        sysPart.addProperty("text", SYSTEM_INSTRUCTION);
        JsonArray sysParts = new JsonArray();
        sysParts.add(sysPart);
        JsonObject sysInstruction = new JsonObject();
        sysInstruction.add("parts", sysParts);
        body.add("system_instruction", sysInstruction);

        JsonArray contents = new JsonArray();
        if (request.history() != null) {
            int from = Math.max(0, request.history().size() - 10);
            for (ConversationTurn turn : request.history().subList(from, request.history().size())) {
                if (turn != null && turn.text() != null && !turn.text().isBlank()) {
                    String role = "model".equalsIgnoreCase(turn.role()) ? "model" : "user";
                    contents.add(buildContentTurn(role, turn.text()));
                }
            }
        }
        contents.add(buildContentTurn("user", buildCurrentTurnText(request)));
        body.add("contents", contents);

        JsonObject genConfig = new JsonObject();
        genConfig.addProperty("temperature", 0.55);
        genConfig.addProperty("maxOutputTokens", 950);
        body.add("generationConfig", genConfig);

        return body;
    }

    private JsonObject buildContentTurn(String role, String text) {
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        JsonArray parts = new JsonArray();
        parts.add(part);
        JsonObject turn = new JsonObject();
        turn.addProperty("role", role);
        turn.add("parts", parts);
        return turn;
    }

    private String buildCurrentTurnText(AiRequest request) {
        if ("GREETING".equals(request.intent())
                || "FAREWELL".equals(request.intent())
                || "THANKS".equals(request.intent())) {
            return request.userMessage();
        }
        if ("OFF_TOPIC".equals(request.intent())) {
            return "Mensaje del usuario (fuera del ámbito de compras/productos): "
                    + request.userMessage();
        }

        String evidenceBlock = request.toolEvidence().stream()
                .map(r -> "- " + r.toolName() + (r.success() ? " [OK]" : " [SIN COINCIDENCIA EXACTA]") + ": " + r.summary())
                .collect(Collectors.joining("\n"));

        StringBuilder sb = new StringBuilder();
        sb.append("Mensaje del usuario: ").append(request.userMessage()).append("\n");
        sb.append("Contexto -> Modo: ").append(request.mode())
                .append(" | Categoría: ").append(request.category() == null ? "General" : request.category())
                .append(" | Presupuesto COP: ").append(request.budgetCop() == null ? "Sin límite especificado" : String.format("$%,d COP", request.budgetCop()))
                .append("\n");
        if (!evidenceBlock.isBlank()) {
            sb.append("\nEvidencia verificada del catálogo de SAMP:\n").append(evidenceBlock);
        }
        return sb.toString();
    }

    @Override
    public boolean supportsVision() {
        return false;
    }
}
