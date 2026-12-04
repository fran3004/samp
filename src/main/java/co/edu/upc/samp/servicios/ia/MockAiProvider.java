package co.edu.upc.samp.servicios.ia;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Proveedor de IA local y determinístico ({@code mock}) para desarrollo, pruebas y respaldo
 * cuando no hay clave o conectividad con Gemini. Maneja saludos, despedidas, preguntas abiertas
 * o imprecisas, productos no disponibles, guía conversacional y armados con presupuesto.
 */
@Component
public class MockAiProvider implements AiProvider {

    public static final String OFF_TOPIC_REPLY =
            "Soy el asistente de compras de SAMP y estoy aquí esperando tu pregunta relacionada con productos, "
                    + "comparación de precios en tiendas de Colombia o para ayudarte a armar una lista con tu presupuesto. "
                    + "¿Qué producto te gustaría consultar hoy?";

    @Override
    public String id() {
        return "mock";
    }

    @Override
    public AiResponse chat(AiRequest request) {
        long start = System.currentTimeMillis();
        String answerText = switch (request.intent()) {
            case "GREETING" -> "¡Hola! Qué gusto saludarte. Soy el asistente de compras de SAMP. "
                    + "No necesitas saber el nombre exacto del producto: dime qué buscas (por ejemplo, «quiero un teclado», "
                    + "«algo para estudiar» o «arma un PC gamer») y te recomiendo las mejores opciones disponibles en las 5 tiendas de Colombia. "
                    + "¿Qué te gustaría buscar hoy?";
            case "FAREWELL" -> "¡Hasta luego! Que tengas un excelente día. "
                    + "Cuando vuelvas a necesitar comparar precios o armar una compra inteligente, aquí estaré.";
            case "THANKS" -> "¡Con mucho gusto! Si quieres comparar otro producto, ajustar tu presupuesto o explorar otra categoría, solo escríbeme.";
            case "OFF_TOPIC" -> OFF_TOPIC_REPLY;
            default -> buildCatalogAnswer(request);
        };

        long elapsed = Math.max(1L, System.currentTimeMillis() - start);
        int tokens = Math.max(25, answerText.length() / 4);
        return new AiResponse(id(), "samp-mock-v1", answerText, tokens, elapsed);
    }

    private String buildCatalogAnswer(AiRequest request) {
        List<AiTool.ToolResult> evidence = request.toolEvidence() == null ? List.of() : request.toolEvidence();
        boolean hasSuccess = evidence.stream().anyMatch(AiTool.ToolResult::success);
        boolean searchFailed = evidence.stream()
                .anyMatch(r -> "buscar_productos".equals(r.toolName()) && !r.success());

        StringBuilder answer = new StringBuilder();
        if ("BUILD".equalsIgnoreCase(request.mode())) {
            String categoryLabel = (request.category() == null || request.category().isBlank())
                    ? "configuración personalizada"
                    : request.category();
            answer.append("Propuesta armada por SAMP para tu ").append(categoryLabel);
            if (request.budgetCop() != null && request.budgetCop() > 0) {
                answer.append(" con presupuesto objetivo de $")
                        .append(String.format("%,d", request.budgetCop())).append(" COP");
            }
            answer.append(":\n\n");
        } else if (searchFailed && !hasSuccess) {
            answer.append("En este momento no tenemos ofertas disponibles para lo que buscas en el catálogo actual de SAMP:\n\n");
        } else {
            answer.append("Estas son las mejores opciones y datos verificados que encontré en el catálogo de SAMP:\n\n");
        }

        if (evidence.isEmpty()) {
            answer.append("No encontré productos coincidentes en las 5 tiendas para «")
                    .append(request.userMessage())
                    .append("». Cuéntame para qué uso lo necesitas o tu presupuesto y te guío con lo que tenemos disponible.");
            return answer.toString();
        }

        String summary = evidence.stream()
                .filter(r -> r.success() || "buscar_productos".equals(r.toolName()) || "buscar_componentes".equals(r.toolName()))
                .map(r -> "• " + r.summary().replace(" -> ", ": ").replace(" || ", "\n  • ").replace(" | ", "\n  • "))
                .collect(Collectors.joining("\n"));
        if (summary.isBlank()) {
            summary = evidence.stream()
                    .map(r -> "• " + r.summary())
                    .collect(Collectors.joining("\n"));
        }
        answer.append(summary);

        if (searchFailed) {
            answer.append("\n\n¿Te gustaría que revisemos alguna de las categorías disponibles arriba o que te arme una recomendación según tu presupuesto?");
        } else if (!"BUILD".equalsIgnoreCase(request.mode())) {
            answer.append("\n\n¿Quieres que comparemos estas opciones por envío rápido vs. menor precio, o tienes un presupuesto aproximado para afinar la recomendación?");
        }
        answer.append("\n\nNota de transparencia: los datos marcados como DEMO son de referencia, los costos desconocidos nunca se asumen como $0 y la compra se realiza directamente en la tienda externa.");
        return answer.toString();
    }

    @Override
    public boolean supportsVision() {
        return false;
    }
}
