package co.edu.upc.samp.servicios.ingesta;

import co.edu.upc.samp.entidades.RawOffer;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Validador de calidad de datos de ofertas crudas (RF-06).
 *
 * <p>Verifica campos obligatorios, rangos razonables (outliers) y transparencia de envío/impuestos,
 * generando incidencias estructuradas para {@code data_quality_issues} y calculando
 * {@code completeness_pct} por oferta y por ejecución.
 */
@Component
public class DataQualityValidator {

    private static final BigDecimal MIN_COP_PRICE = new BigDecimal("1000");
    private static final BigDecimal MAX_COP_PRICE = new BigDecimal("80000000");
    private static final BigDecimal MAX_USD_PRICE = new BigDecimal("20000");

    /**
     * Incidencia individual detectada sobre un campo de una oferta.
     */
    public record QualityIssue(String field, String issueType, String detail) {
    }

    /**
     * Resultado de evaluación de calidad de una oferta cruda.
     */
    public record ValidationReport(
            boolean acceptable,
            String parseStatus,
            BigDecimal completenessPct,
            List<QualityIssue> issues
    ) {
    }

    /**
     * Evalúa una oferta cruda y calcula su porcentaje de completitud y lista de incidencias.
     *
     * @param offer oferta cruda a evaluar
     * @return informe de calidad
     */
    public ValidationReport validate(RawOffer offer) {
        List<QualityIssue> issues = new ArrayList<>();
        if (offer == null) {
            issues.add(new QualityIssue("offer", "MISSING", "Oferta nula."));
            return new ValidationReport(false, "FAILED", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), issues);
        }

        boolean hardFailure = false;
        int totalChecks = 9;
        int passedChecks = 0;

        if (offer.externalId() == null || offer.externalId().isBlank()) {
            issues.add(new QualityIssue("external_id", "MISSING", "Identificador externo ausente."));
            hardFailure = true;
        } else {
            passedChecks++;
        }

        if (offer.title() == null || offer.title().isBlank()) {
            issues.add(new QualityIssue("title", "MISSING", "Título de producto vacío."));
            hardFailure = true;
        } else {
            passedChecks++;
        }

        if (offer.price() == null || offer.price().compareTo(BigDecimal.ZERO) <= 0) {
            issues.add(new QualityIssue("price_amount", "INVALID", "Precio nulo o no positivo."));
            hardFailure = true;
        } else if (isOutlierPrice(offer.price(), offer.currency())) {
            issues.add(new QualityIssue("price_amount", "OUTLIER", "Precio fuera de rango razonable."));
            hardFailure = true;
        } else {
            passedChecks++;
        }

        if (offer.currency() == null || offer.currency().trim().length() != 3) {
            issues.add(new QualityIssue("currency_code", "INVALID", "Código de moneda ISO-3 inválido."));
            hardFailure = true;
        } else {
            passedChecks++;
        }

        if (offer.productUrl() == null || (!offer.productUrl().startsWith("http://") && !offer.productUrl().startsWith("https://"))) {
            issues.add(new QualityIssue("product_url", "INVALID", "URL de tienda ausente o insegura."));
            hardFailure = true;
        } else {
            passedChecks++;
        }

        // Imagen real obligatoria para buena calidad visual
        boolean hasValidImage = offer.imageUrls() != null && offer.imageUrls().stream()
                .anyMatch(u -> u != null && (u.startsWith("http://") || u.startsWith("https://")));
        if (!hasValidImage) {
            issues.add(new QualityIssue("image_url", "MISSING", "Oferta sin URL de imagen válida."));
        } else {
            passedChecks++;
        }

        // Campos de calidad / transparencia (no bloquean publicación, pero impactan completeness_pct)
        if (!offer.shippingKnown()) {
            issues.add(new QualityIssue("shipping_amount", "MISSING", "Costo de envío desconocido."));
        } else {
            passedChecks++;
        }

        if (!offer.taxKnown()) {
            issues.add(new QualityIssue("tax_amount", "MISSING", "Impuestos desconocidos."));
        } else {
            passedChecks++;
        }

        boolean hasBrandOrGtin = (offer.gtin() != null && offer.gtin().trim().matches("\\d{8,14}"))
                || (offer.brand() != null && !offer.brand().isBlank());
        if (!hasBrandOrGtin) {
            issues.add(new QualityIssue("brand_or_gtin", "MISSING", "Sin marca ni código GTIN verificable."));
        } else {
            passedChecks++;
        }

        BigDecimal pct = BigDecimal.valueOf(passedChecks * 100.0 / totalChecks)
                .setScale(2, RoundingMode.HALF_UP);
        String parseStatus = hardFailure ? "FAILED" : (issues.isEmpty() ? "OK" : "PARTIAL");
        return new ValidationReport(!hardFailure, parseStatus, pct, issues);
    }

    private boolean isOutlierPrice(BigDecimal price, String currency) {
        if ("COP".equalsIgnoreCase(currency)) {
            return price.compareTo(MIN_COP_PRICE) < 0 || price.compareTo(MAX_COP_PRICE) > 0;
        }
        return price.compareTo(MAX_USD_PRICE) > 0;
    }
}
