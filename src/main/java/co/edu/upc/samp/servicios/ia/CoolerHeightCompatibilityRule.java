package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

/**
 * Regla física que verifica que la altura del disipador ({@code cooler_height_mm})
 * no exceda la altura máxima admitida por el gabinete ({@code case_max_cooler_mm}).
 */
@Component
public class CoolerHeightCompatibilityRule implements CompatibilityRule {

    @Override
    public String code() {
        return "COOLER_CASE_HEIGHT";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.ERROR;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        Integer coolerHeight = null;
        Integer caseMaxCooler = null;

        for (var item : proposal.items()) {
            Integer parsedCooler = parsePositiveInt(item.attributes().get("cooler_height_mm"));
            if (parsedCooler != null) {
                coolerHeight = coolerHeight == null ? parsedCooler : Math.max(coolerHeight, parsedCooler);
            }
            Integer parsedCase = parsePositiveInt(item.attributes().get("case_max_cooler_mm"));
            if (parsedCase != null) {
                caseMaxCooler = caseMaxCooler == null ? parsedCase : Math.min(caseMaxCooler, parsedCase);
            }
        }

        if (coolerHeight != null && caseMaxCooler != null && coolerHeight > caseMaxCooler) {
            return new RuleEvaluation(code(), severity(), false,
                    "El disipador mide " + coolerHeight + " mm y supera la altura máxima del gabinete (" + caseMaxCooler + " mm).");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Altura de disipador compatible con el gabinete.");
    }

    private Integer parsePositiveInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int n = Integer.parseInt(value.replaceAll("[^0-9]", ""));
            return n > 0 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
