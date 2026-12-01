package co.edu.upc.samp.servicios;

import co.edu.upc.samp.entidades.Money;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Calculadora transparente de precios finales y conversiones de moneda en SAMP.
 *
 * <p>Implementa la fórmula {@code Pf = Pp + Pe + Pi}. Si el envío ({@code Pe}) o los impuestos
 * ({@code Pi}) son desconocidos, nunca los trata como cero y marca el resultado como incompleto.
 * Utiliza {@link ExchangeRateService} para aplicar tasas fechadas desde {@code exchange_rates}.
 */
@Service
public class PriceCalculator {

    private static final BigDecimal DEFAULT_USD_TO_COP = new BigDecimal("4250.00");

    private final ExchangeRateService exchangeRateService;

    /**
     * Construye la calculadora conectada al servicio de tasas fechadas.
     *
     * @param exchangeRateService servicio opcional de tasas de cambio
     */
    @Autowired
    public PriceCalculator(@Autowired(required = false) ExchangeRateService exchangeRateService) {
        this.exchangeRateService = exchangeRateService;
    }

    /**
     * Constructor sin argumentos para pruebas unitarias aisladas.
     */
    public PriceCalculator() {
        this(null);
    }

    /**
     * Resultado inmutable del cálculo de precio final transparente.
     *
     * @param knownTotal      total sumando únicamente costos conocidos
     * @param complete        {@code true} solo si envío e impuestos son conocidos
     * @param comparisonLabel etiqueta transparente para la interfaz («Total estimado» o «Total estimado incompleto»)
     */
    public record PriceBreakdown(Money knownTotal, boolean complete, String comparisonLabel) {
    }

    /**
     * Calcula el precio total conocido en la moneda original indicando si está completo.
     */
    public PriceBreakdown calculateFinalPrice(
            Money basePrice,
            Money shipping,
            boolean shippingKnown,
            Money tax,
            boolean taxKnown
    ) {
        Money total = basePrice;
        if (shippingKnown && shipping != null) {
            total = total.plus(shipping);
        }
        if (taxKnown && tax != null) {
            total = total.plus(tax);
        }
        boolean complete = shippingKnown && taxKnown;
        String label = complete ? "Total estimado" : "Total estimado incompleto (costos pendientes)";
        return new PriceBreakdown(total, complete, label);
    }

    /**
     * Convierte un monto a la moneda destino usando la tasa explícita, la tasa fechada de BD
     * o la referencia USD/COP.
     */
    public Money convert(Money money, String targetCurrency, BigDecimal customRate) {
        if (money.getCurrency().equalsIgnoreCase(targetCurrency)) {
            return money;
        }
        if (customRate != null && customRate.compareTo(BigDecimal.ZERO) > 0) {
            return money.convertTo(targetCurrency, customRate);
        }
        if (exchangeRateService != null) {
            ExchangeRateService.RateSnapshot snapshot = exchangeRateService.getLatestRate(
                    money.getCurrency(), targetCurrency);
            return money.convertTo(targetCurrency, snapshot.rate());
        }
        if ("USD".equalsIgnoreCase(money.getCurrency()) && "COP".equalsIgnoreCase(targetCurrency)) {
            return money.convertTo("COP", DEFAULT_USD_TO_COP);
        }
        if ("COP".equalsIgnoreCase(money.getCurrency()) && "USD".equalsIgnoreCase(targetCurrency)) {
            BigDecimal inverse = BigDecimal.ONE.divide(DEFAULT_USD_TO_COP, 6, RoundingMode.HALF_UP);
            return money.convertTo("USD", inverse);
        }
        throw new IllegalArgumentException("No existe tasa de conversión configurada entre "
                + money.getCurrency() + " y " + targetCurrency);
    }

    /**
     * Devuelve la instantánea de la tasa USD/COP vigente para trazabilidad en vistas y auditoría.
     */
    public ExchangeRateService.RateSnapshot getUsdToCopSnapshot() {
        if (exchangeRateService != null) {
            return exchangeRateService.getUsdToCop();
        }
        return new ExchangeRateService.RateSnapshot(null, "USD", "COP", DEFAULT_USD_TO_COP,
                "TRM_REFERENCIA_LOCAL", Instant.now());
    }
}
