package co.edu.upc.samp.servicios.ia;

import co.edu.upc.samp.entidades.RuleSeverity;
import org.springframework.stereotype.Component;

/**
 * Regla de almacenamiento que verifica que las unidades M.2/SATA seleccionadas
 * no excedan las ranuras disponibles en la placa base ({@code storage_slots_available}).
 */
@Component
public class StorageSlotsCompatibilityRule implements CompatibilityRule {

    @Override
    public String code() {
        return "STORAGE_SLOTS";
    }

    @Override
    public RuleSeverity severity() {
        return RuleSeverity.WARNING;
    }

    @Override
    public RuleEvaluation check(BuildProposal proposal) {
        int requiredDrives = 0;
        Integer availableSlots = null;

        for (var item : proposal.items()) {
            String driveType = item.attributes().get("storage_interface");
            if (driveType != null && !driveType.isBlank()) {
                requiredDrives++;
            }
            Integer slots = parsePositiveInt(item.attributes().get("storage_slots_available"));
            if (slots != null) {
                availableSlots = availableSlots == null ? slots : Math.max(availableSlots, slots);
            }
        }

        if (availableSlots != null && requiredDrives > availableSlots) {
            return new RuleEvaluation(code(), severity(), false,
                    "Seleccionaste " + requiredDrives + " unidades de almacenamiento y solo hay "
                            + availableSlots + " ranura(s) disponibles.");
        }
        return new RuleEvaluation(code(), severity(), true,
                "Ranuras de almacenamiento suficientes para las unidades elegidas.");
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
