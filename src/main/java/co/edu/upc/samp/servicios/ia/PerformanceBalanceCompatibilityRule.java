package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

/**
 * Regla de equilibrio de rendimiento que advierte un posible cuello de botella cuando
 * la diferencia de gama ({@code cpu_tier} vs {@code gpu_tier}, escala 1–5) supera 2 niveles.
 */
@Component
public class PerformanceBalanceCompatibilityRule implements CompatibilityRule {

    @Override
    public String code() {
        return "BALANCE_PERFORMANCE";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.WARNING;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        Integer cpuTier = null;
        Integer gpuTier = null;

        for (var item : proposal.items()) {
            Integer cpu = parseTier(item.attributes().get("cpu_tier"));
            if (cpu != null) {
                cpuTier = cpu;
            }
            Integer gpu = parseTier(item.attributes().get("gpu_tier"));
            if (gpu != null) {
                gpuTier = gpu;
            }
        }

        if (cpuTier != null && gpuTier != null && Math.abs(cpuTier - gpuTier) >= 2) {
            return new RuleEvaluation(code(), severity(), false,
                    "Posible cuello de botella: CPU nivel " + cpuTier + " frente a GPU nivel " + gpuTier
                            + ". Conviene equilibrar ambos componentes.");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Equilibrio adecuado entre los componentes principales.");
    }

    private Integer parseTier(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int n = Integer.parseInt(value.trim());
            return (n >= 1 && n <= 5) ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
