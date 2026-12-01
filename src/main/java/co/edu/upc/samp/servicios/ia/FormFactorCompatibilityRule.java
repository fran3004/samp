package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Regla técnica que comprueba que el factor de forma de la placa base (ATX, Micro-ATX, Mini-ITX)
 * quepa dentro del gabinete seleccionado.
 */
@Component
public class FormFactorCompatibilityRule implements CompatibilityRule {

    private static final Map<String, Integer> FORM_RANK = Map.of(
            "MINI-ITX", 1,
            "MICRO-ATX", 2,
            "MATX", 2,
            "ATX", 3,
            "E-ATX", 4
    );

    @Override
    public String code() {
        return "CASE_MB_FORMFACTOR";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.ERROR;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        Integer mbRank = null;
        String mbLabel = null;
        Integer caseMaxRank = null;
        String caseLabel = null;

        for (var item : proposal.items()) {
            String mbFf = item.attributes().get("mb_form_factor");
            if (mbFf != null && FORM_RANK.containsKey(mbFf.trim().toUpperCase())) {
                mbLabel = mbFf.trim().toUpperCase();
                mbRank = FORM_RANK.get(mbLabel);
            }
            String caseFf = item.attributes().get("case_max_form_factor");
            if (caseFf != null && FORM_RANK.containsKey(caseFf.trim().toUpperCase())) {
                caseLabel = caseFf.trim().toUpperCase();
                caseMaxRank = FORM_RANK.get(caseLabel);
            }
        }

        if (mbRank != null && caseMaxRank != null && mbRank > caseMaxRank) {
            return new RuleEvaluation(code(), severity(), false,
                    "La placa base " + mbLabel + " excede el factor de forma máximo del gabinete (" + caseLabel + ").");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Factor de forma compatible entre placa base y gabinete.");
    }
}
