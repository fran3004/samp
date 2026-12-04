package co.edu.upc.samp.servicios.ia;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Valida la respuesta generada por el proveedor de IA contra la evidencia real
 * obtenida por las herramientas de solo lectura antes de mostrarla al usuario.
 */
@Component
public class OutputValidator {

    private static final Pattern MONEY_PATTERN = Pattern.compile("\\$\\s*([0-9]{1,3}(?:[.,][0-9]{3})+|[0-9]{4,})");

    /**
     * Resultado de validación de salida de IA (corresponde a {@code ai_validation_results}).
     *
     * @param passed {@code true} si la respuesta cumple las reglas de transparencia
     * @param issues lista de observaciones encontradas
     */
    public record ValidationResult(boolean passed, List<String> issues) {
    }

    /**
     * Comprueba que la respuesta no esté vacía, no prometa pagos dentro de SAMP y que
     * los montos citados correspondan a la evidencia entregada por las herramientas.
     *
     * @param answer   texto generado por el proveedor
     * @param evidence evidencia de herramientas utilizada
     * @return resultado de validación
     */
    public ValidationResult validate(String answer, List<AiTool.ToolResult> evidence) {
        List<String> issues = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            issues.add("La respuesta del modelo llegó vacía.");
            return new ValidationResult(false, issues);
        }

        String lower = answer.toLowerCase();
        if (lower.contains("paga aquí") || lower.contains("procesar tu pago")) {
            issues.add("SAMP no procesa pagos ni checkout; debe redirigir a la tienda externa.");
        }

        if (evidence != null && !evidence.isEmpty()) {
            Set<String> evidenceAmounts = extractNormalizedAmounts(
                    evidence.stream().map(AiTool.ToolResult::summary).reduce("", (a, b) -> a + " " + b));
            Set<String> answerAmounts = extractNormalizedAmounts(answer);
            if (!evidenceAmounts.isEmpty()) {
                for (String cited : answerAmounts) {
                    if (!evidenceAmounts.contains(cited)) {
                        issues.add("Se detectó un monto ($" + cited + ") no respaldado por las herramientas del catálogo.");
                        break;
                    }
                }
            }
        }
        return new ValidationResult(issues.isEmpty(), issues);
    }

    private Set<String> extractNormalizedAmounts(String text) {
        Set<String> result = new HashSet<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        Matcher matcher = MONEY_PATTERN.matcher(text);
        while (matcher.find()) {
            String digits = matcher.group(1).replaceAll("[^0-9]", "");
            if (digits.length() >= 4) {
                result.add(digits);
            }
        }
        return result;
    }
}
