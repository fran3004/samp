package co.edu.upc.samp;

import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.Money;
import co.edu.upc.samp.servicios.SearchService;
import co.edu.upc.samp.servicios.ia.BudgetCompatibilityRule;
import co.edu.upc.samp.servicios.ia.BuildValidationService;
import co.edu.upc.samp.servicios.ia.CompatibilityRule;
import co.edu.upc.samp.servicios.ia.CoolerHeightCompatibilityRule;
import co.edu.upc.samp.servicios.ia.FormFactorCompatibilityRule;
import co.edu.upc.samp.servicios.ia.GpuLengthCompatibilityRule;
import co.edu.upc.samp.servicios.ia.MemoryTypeCompatibilityRule;
import co.edu.upc.samp.servicios.ia.PerformanceBalanceCompatibilityRule;
import co.edu.upc.samp.servicios.ia.PowerMarginCompatibilityRule;
import co.edu.upc.samp.servicios.ia.StorageSlotsCompatibilityRule;
import co.edu.upc.samp.servicios.ia.TechnicalAttributeCompatibilityRule;
import co.edu.upc.samp.servicios.ia.UnknownShippingCompatibilityRule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica polimórficamente las 10 implementaciones de {@link CompatibilityRule}
 * exigidas en la especificación v2.0 y sembradas en {@code compat_rules}.
 */
class CompatibilityRulesTest {

    private final List<CompatibilityRule> allTenRules = List.of(
            new BudgetCompatibilityRule(),
            new UnknownShippingCompatibilityRule(),
            new TechnicalAttributeCompatibilityRule(),
            new MemoryTypeCompatibilityRule(),
            new FormFactorCompatibilityRule(),
            new GpuLengthCompatibilityRule(),
            new CoolerHeightCompatibilityRule(),
            new PowerMarginCompatibilityRule(),
            new StorageSlotsCompatibilityRule(),
            new PerformanceBalanceCompatibilityRule()
    );

    private final BuildValidationService validationService = new BuildValidationService(allTenRules);

    @Test
    void allTenRulesShouldPassForValidBalancedPcBuild() {
        List<SearchService.ComparedOffer> items = List.of(
                offer("CPU Ryzen 7", 1200000, true, Map.of("socket", "AM5", "tdp_watts", "105", "cpu_tier", "4")),
                offer("Board B650", 850000, true, Map.of("socket", "AM5", "memory_type", "DDR5", "mb_form_factor", "ATX", "storage_slots_available", "3")),
                offer("RAM 32GB DDR5", 480000, true, Map.of("memory_type", "DDR5")),
                offer("GPU RTX 4070", 2400000, true, Map.of("gpu_length_mm", "285", "tdp_watts", "200", "gpu_tier", "4")),
                offer("Cooler Torre", 220000, true, Map.of("cooler_height_mm", "155")),
                offer("Gabinete ATX", 350000, true, Map.of("case_max_form_factor", "ATX", "case_max_gpu_mm", "340", "case_max_cooler_mm", "165")),
                offer("Fuente 750W", 420000, true, Map.of("psu_watts", "750")),
                offer("SSD NVMe 1TB", 280000, true, Map.of("storage_interface", "M.2"))
        );

        var evaluations = validationService.validate(
                new CompatibilityRule.BuildProposal("PC", new BigDecimal("7000000"), items));

        assertThat(evaluations).hasSize(10);
        assertThat(evaluations).allMatch(CompatibilityRule.RuleEvaluation::passed);
        assertThat(validationService.isValid(evaluations)).isTrue();
    }

    @Test
    void allTenRulesShouldDetectTheirSpecificIncompatibilitiesAndWarnings() {
        List<SearchService.ComparedOffer> brokenItems = List.of(
                offer("CPU Intel", 1500000, true, Map.of("socket", "LGA1700", "tdp_watts", "125", "cpu_tier", "1")),
                offer("Board AM5", 900000, true, Map.of("socket", "AM5", "memory_type", "DDR5", "mb_form_factor", "ATX", "storage_slots_available", "1")),
                offer("RAM DDR4", 300000, true, Map.of("memory_type", "DDR4")),
                offer("GPU Gigante", 3200000, false, Map.of("gpu_length_mm", "360", "tdp_watts", "350", "gpu_tier", "5")),
                offer("Cooler Alto", 250000, true, Map.of("cooler_height_mm", "175")),
                offer("Gabinete Mini", 280000, true, Map.of("case_max_form_factor", "MINI-ITX", "case_max_gpu_mm", "280", "case_max_cooler_mm", "150")),
                offer("Fuente 450W", 200000, true, Map.of("psu_watts", "450")),
                offer("SSD 1", 220000, true, Map.of("storage_interface", "M.2")),
                offer("SSD 2", 220000, true, Map.of("storage_interface", "SATA"))
        );

        var evaluations = validationService.validate(
                new CompatibilityRule.BuildProposal("PC", new BigDecimal("3000000"), brokenItems));

        assertThat(evaluations).hasSize(10);
        assertThat(evaluations).allMatch(e -> !e.passed());
        assertThat(validationService.isValid(evaluations)).isFalse();
        assertThat(evaluations.stream().map(CompatibilityRule.RuleEvaluation::code).toList())
                .containsExactlyInAnyOrder(
                        "BUDGET_LIMIT", "UNKNOWN_SHIPPING", "CPU_MB_SOCKET", "RAM_MB_TYPE",
                        "CASE_MB_FORMFACTOR", "GPU_CASE_LENGTH", "COOLER_CASE_HEIGHT",
                        "PSU_POWER_MARGIN", "STORAGE_SLOTS", "BALANCE_PERFORMANCE"
                );
    }

    @Test
    void nonPcCategoriesShouldSkipPcHardwareRules() {
        List<SearchService.ComparedOffer> homeItems = List.of(
                offer("Freidora de Aire Ninja 3.8L", 459000, true, Map.of("categoria", "Hogar")),
                offer("Audífonos Sony WH-1000XM5", 1399000, true, Map.of("categoria", "Audio"))
        );

        var evaluations = validationService.validate(
                new CompatibilityRule.BuildProposal("HOGAR", new BigDecimal("2500000"), homeItems));

        assertThat(evaluations.stream().map(CompatibilityRule.RuleEvaluation::code).toList())
                .containsExactlyInAnyOrder("BUDGET_LIMIT", "UNKNOWN_SHIPPING");
        assertThat(validationService.isValid(evaluations)).isTrue();
    }

    private SearchService.ComparedOffer offer(String title, long cop, boolean complete, Map<String, String> attrs) {
        Money price = Money.of(cop, "COP");
        return new SearchService.ComparedOffer(
                "DEMO:" + title.hashCode(),
                "MERCADOLIBRE_CO",
                "Mercado Libre Colombia",
                title,
                "Marca",
                "Modelo",
                null,
                "https://www.mercadolibre.com.co/p/demo",
                "https://example.com/img.jpg",
                price,
                complete ? Money.zero("COP") : null,
                complete,
                Money.zero("COP"),
                true,
                price,
                complete,
                complete ? "Total estimado" : "Total estimado incompleto",
                DataKind.DEMO,
                "IN_STOCK",
                Instant.now(),
                false,
                attrs
        );
    }
}
