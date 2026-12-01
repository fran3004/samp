package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Regla técnica que verifica compatibilidad de tipo de memoria RAM ({@code DDR4}/{@code DDR5})
 * entre placa base y módulos de memoria seleccionados.
 */
@Component
public class MemoryTypeCompatibilityRule implements CompatibilityRule {

    @Override
    public String code() {
        return "RAM_MB_TYPE";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.ERROR;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        Set<String> memoryTypes = proposal.items().stream()
                .map(i -> i.attributes().get("memory_type"))
                .filter(Objects::nonNull)
                .map(s -> s.trim().toUpperCase())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());

        if (memoryTypes.size() > 1) {
            return new RuleEvaluation(code(), severity(), false,
                    "Incompatibilidad de memoria RAM: se mezclaron tipos distintos " + memoryTypes + ".");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Tipo de memoria RAM compatible entre los componentes.");
    }
}
