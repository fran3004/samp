package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import co.edu.upc.samp.servicios.SearchService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Servicio general de armado y validación de configuraciones en cualquier categoría.
 * Aplica polimórficamente todas las implementaciones de {@link CompatibilityRule}.
 */
@Service
public class BuildValidationService {

    private final List<CompatibilityRule> rules;

    /**
     * Crea el validador inyectando todas las reglas activas en el contexto de Spring.
     *
     * @param rules reglas de compatibilidad y presupuesto
     */
    public BuildValidationService(List<CompatibilityRule> rules) {
        this.rules = rules;
    }

    private static final java.util.Set<String> PC_ONLY_RULE_CODES = java.util.Set.of(
            "CPU_MB_SOCKET", "RAM_MB_TYPE", "CASE_MB_FORMFACTOR",
            "GPU_CASE_LENGTH", "COOLER_CASE_HEIGHT", "PSU_POWER_MARGIN",
            "STORAGE_SLOTS", "BALANCE_PERFORMANCE"
    );

    private static final java.util.Set<String> PC_HARDWARE_ATTRS = java.util.Set.of(
            "socket", "memory_type", "mb_form_factor", "case_max_form_factor",
            "gpu_length_mm", "case_max_gpu_mm", "cooler_height_mm", "case_max_cooler_mm",
            "psu_watts", "tdp_watts", "storage_interface", "storage_slots_available", "cpu_tier", "gpu_tier"
    );

    /**
     * Ejecuta las reglas de validación aplicables a la categoría de la propuesta.
     * Las reglas específicas de hardware PC solo se aplican cuando la categoría es PC
     * o existen componentes con atributos técnicos de computador, evitando falsos positivos
     * sobre categorías generales (hogar, audio, alimentos, accesorios).
     *
     * @param proposal configuración a validar
     * @return lista de resultados por regla aplicable
     */
    public List<CompatibilityRule.RuleEvaluation> validate(CompatibilityRule.BuildProposal proposal) {
        boolean applyPcRules = isPcBuild(proposal);
        List<CompatibilityRule.RuleEvaluation> results = new ArrayList<>();
        for (CompatibilityRule rule : rules) {
            if (!applyPcRules && PC_ONLY_RULE_CODES.contains(rule.code())) {
                continue;
            }
            results.add(rule.check(proposal));
        }
        return results;
    }

    private boolean isPcBuild(CompatibilityRule.BuildProposal proposal) {
        if (proposal == null) {
            return false;
        }
        String cat = proposal.category() == null ? "" : proposal.category().trim().toUpperCase();
        if ("PC".equals(cat) || cat.contains("COMPUTADOR") || cat.contains("TORRE") || cat.contains("HARDWARE")) {
            return true;
        }
        if (proposal.items() == null) {
            return false;
        }
        return proposal.items().stream()
                .anyMatch(item -> item.attributes() != null
                        && item.attributes().keySet().stream().anyMatch(PC_HARDWARE_ATTRS::contains));
    }

    /**
     * Calcula el total acumulado conocido de una lista de ofertas seleccionadas.
     *
     * @param items ofertas de la configuración
     * @return suma total conocida en la moneda destino
     */
    public BigDecimal calculateTotal(List<SearchService.ComparedOffer> items) {
        if (items == null || items.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return items.stream()
                .map(i -> i.totalInTarget().getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Indica si la configuración pasó todas las reglas con severidad {@link RuleSeverity#ERROR}.
     *
     * @param evaluations resultados de validación
     * @return {@code true} si no existen errores bloqueantes
     */
    public boolean isValid(List<CompatibilityRule.RuleEvaluation> evaluations) {
        return evaluations.stream()
                .noneMatch(e -> !e.passed() && e.severity() == RuleSeverity.ERROR);
    }
}
