package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

/**
 * Regla de potencia que verifica un margen mínimo del 25 % en la fuente de poder ({@code psu_watts})
 * sobre el consumo TDP acumulado ({@code tdp_watts}) de los componentes elegidos.
 */
@Component
public class PowerMarginCompatibilityRule implements CompatibilityRule {

    private static final double RECOMMENDED_HEADROOM = 1.25;

    @Override
    public String code() {
        return "PSU_POWER_MARGIN";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.WARNING;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        int totalTdp = 0;
        Integer psuWatts = null;

        for (var item : proposal.items()) {
            Integer tdp = parsePositiveInt(item.attributes().get("tdp_watts"));
            if (tdp != null) {
                totalTdp += tdp;
            }
            Integer psu = parsePositiveInt(item.attributes().get("psu_watts"));
            if (psu != null) {
                psuWatts = psuWatts == null ? psu : Math.max(psuWatts, psu);
            }
        }

        if (psuWatts != null && totalTdp > 0) {
            int required = (int) Math.ceil(totalTdp * RECOMMENDED_HEADROOM);
            if (psuWatts < required) {
                return new RuleEvaluation(code(), severity(), false,
                        "Fuente de " + psuWatts + "W justa para un TDP acumulado de " + totalTdp
                                + "W (se recomiendan al menos " + required + "W).");
            }
        }
        return new RuleEvaluation(code(), severity(), true,
                "Margen eléctrico adecuado para los componentes seleccionados.");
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
