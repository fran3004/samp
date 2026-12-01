package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

/**
 * Regla física que verifica que la longitud de la tarjeta gráfica ({@code gpu_length_mm})
 * no supere el espacio máximo permitido por el gabinete ({@code case_max_gpu_mm}).
 */
@Component
public class GpuLengthCompatibilityRule implements CompatibilityRule {

    @Override
    public String code() {
        return "GPU_CASE_LENGTH";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.ERROR;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        Integer gpuLen = null;
        Integer caseMaxGpu = null;

        for (var item : proposal.items()) {
            Integer parsedGpu = parsePositiveInt(item.attributes().get("gpu_length_mm"));
            if (parsedGpu != null) {
                gpuLen = gpuLen == null ? parsedGpu : Math.max(gpuLen, parsedGpu);
            }
            Integer parsedCase = parsePositiveInt(item.attributes().get("case_max_gpu_mm"));
            if (parsedCase != null) {
                caseMaxGpu = caseMaxGpu == null ? parsedCase : Math.min(caseMaxGpu, parsedCase);
            }
        }

        if (gpuLen != null && caseMaxGpu != null && gpuLen > caseMaxGpu) {
            return new RuleEvaluation(code(), severity(), false,
                    "La GPU mide " + gpuLen + " mm y excede el máximo del gabinete (" + caseMaxGpu + " mm).");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Longitud de tarjeta gráfica compatible con el gabinete.");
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
