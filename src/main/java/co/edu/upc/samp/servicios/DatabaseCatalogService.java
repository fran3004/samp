package co.edu.upc.samp.servicios;

import co.edu.upc.samp.datos.jpa.OfferJpaRepository;
import co.edu.upc.samp.datos.jpa.PriceHistoryJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductAttributeJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreProductImageJpaRepository;
import co.edu.upc.samp.entidades.Money;
import co.edu.upc.samp.entidades.Offer;
import co.edu.upc.samp.entidades.PriceHistory;
import co.edu.upc.samp.entidades.Product;
import co.edu.upc.samp.entidades.ProductAttribute;
import co.edu.upc.samp.entidades.ProductImage;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.entidades.StoreProduct;
import co.edu.upc.samp.entidades.StoreProductImage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Servicio de acceso al catálogo persistido en PostgreSQL/Supabase mediante Spring Data JPA.
 *
 * <p>Todos los repositorios JPA son opcionales ({@code required = false}) para que SAMP pueda
 * ejecutarse tanto conectado a Supabase (52 tablas con Flyway) como en modo local sin base de datos
 * o en modo consola ({@code ArrayList} + JSON).
 */
@Service
public class DatabaseCatalogService {

    private final OfferJpaRepository offerJpaRepository;
    private final PriceHistoryJpaRepository priceHistoryJpaRepository;
    private final ProductJpaRepository productJpaRepository;
    private final StoreJpaRepository storeJpaRepository;
    private final StoreProductImageJpaRepository storeProductImageJpaRepository;
    private final ProductAttributeJpaRepository productAttributeJpaRepository;

    /**
     * Resumen del estado de persistencia en base de datos para el panel administrativo.
     *
     * @param connected          {@code true} si JPA está conectado a PostgreSQL/Supabase
     * @param storesCount        cantidad de tiendas registradas en {@code stores}
     * @param productsCount      cantidad de productos canónicos en {@code products}
     * @param activeOffersCount  ofertas vigentes en {@code offers}
     * @param historyPointsCount puntos históricos en {@code price_history}
     */
    public record DatabaseSummary(
            boolean connected,
            long storesCount,
            long productsCount,
            long activeOffersCount,
            long historyPointsCount
    ) {
    }

    /**
     * Construye el servicio inyectando los repositorios JPA solo cuando la base de datos está habilitada.
     *
     * @param offerJpaRepository        repositorio de ofertas
     * @param priceHistoryJpaRepository repositorio de historial de precios
     * @param productJpaRepository      repositorio de productos canónicos
     * @param storeJpaRepository        repositorio de tiendas
     */
    @Autowired
    public DatabaseCatalogService(
            @Autowired(required = false) OfferJpaRepository offerJpaRepository,
            @Autowired(required = false) PriceHistoryJpaRepository priceHistoryJpaRepository,
            @Autowired(required = false) ProductJpaRepository productJpaRepository,
            @Autowired(required = false) StoreJpaRepository storeJpaRepository,
            @Autowired(required = false) StoreProductImageJpaRepository storeProductImageJpaRepository,
            @Autowired(required = false) ProductAttributeJpaRepository productAttributeJpaRepository
    ) {
        this.offerJpaRepository = offerJpaRepository;
        this.priceHistoryJpaRepository = priceHistoryJpaRepository;
        this.productJpaRepository = productJpaRepository;
        this.storeJpaRepository = storeJpaRepository;
        this.storeProductImageJpaRepository = storeProductImageJpaRepository;
        this.productAttributeJpaRepository = productAttributeJpaRepository;
    }

    /**
     * Indica si el backend está conectado a PostgreSQL/Supabase real.
     *
     * @return {@code true} si los repositorios JPA están activos
     */
    public boolean isDatabaseActive() {
        return offerJpaRepository != null && storeJpaRepository != null && productJpaRepository != null;
    }

    /**
     * Consulta en lote todas las ofertas vigentes de Supabase agrupadas por código de tienda,
     * evitando múltiples escaneos completos y consultas N+1 de imágenes.
     *
     * @param query consulta por texto o GTIN
     * @return mapa {@code storeCode -> List<RawOffer>}
     */
    public Map<String, List<RawOffer>> findAllOffersGroupedByStore(SearchQuery query) {
        if (!isDatabaseActive()) {
            return Map.of();
        }
        List<Offer> matched = offerJpaRepository.findAllCurrentWithDetailsOrderByFinalPriceRefAsc().stream()
                .filter(o -> o.getStoreProduct() != null && o.getStoreProduct().isActive() && o.getStoreProduct().getStore() != null)
                .filter(o -> matchesQuery(o, query))
                .toList();

        Map<Long, List<String>> imagesBySpId = loadImagesBatch(matched);
        Map<Long, Map<String, String>> attrsByProductId = loadProductAttributesBatch(matched);
        Map<String, List<RawOffer>> grouped = new java.util.LinkedHashMap<>();
        for (Offer offer : matched) {
            String code = offer.getStoreProduct().getStore().getCode().trim().toUpperCase(Locale.ROOT);
            Long prodId = offer.getStoreProduct().getProduct() != null ? offer.getStoreProduct().getProduct().getId() : null;
            grouped.computeIfAbsent(code, k -> new java.util.ArrayList<>())
                    .add(toRawOffer(
                            offer,
                            imagesBySpId.get(offer.getStoreProduct().getId()),
                            prodId == null ? Map.of() : attrsByProductId.getOrDefault(prodId, Map.of())));
        }
        return grouped;
    }

    /**
     * Consulta las ofertas vigentes almacenadas en Supabase para una tienda y consulta dadas.
     *
     * @param storeCode código de tienda (ej. {@code MERCADOLIBRE_CO})
     * @param query     consulta por texto o GTIN
     * @return lista de ofertas normalizadas desde la base de datos (vacía si no hay BD activa)
     */
    public List<RawOffer> findOffersForStore(String storeCode, SearchQuery query) {
        if (!isDatabaseActive()) {
            return List.of();
        }
        String normalizedCode = storeCode == null ? "" : storeCode.trim().toUpperCase(Locale.ROOT);
        return findAllOffersGroupedByStore(query).getOrDefault(normalizedCode, List.of());
    }

    /**
     * Recupera la serie histórica diaria (mínimo por día en COP) desde {@code price_history}
     * para un producto identificado por GTIN.
     *
     * @param gtinOrKey       código GTIN del producto
     * @param priceCalculator calculadora para normalizar montos a COP
     * @return serie ordenada cronológicamente o lista vacía si no hay historial en BD
     */
    public List<BuyOrWaitAdvisor.PricePoint> findPriceHistory30Days(String gtinOrKey, PriceCalculator priceCalculator) {
        if (!isDatabaseActive() || priceHistoryJpaRepository == null || gtinOrKey == null || gtinOrKey.isBlank()) {
            return List.of();
        }
        return productJpaRepository.findByIdentifierValue(gtinOrKey.trim())
                .map(product -> aggregateDailyHistory(product, priceCalculator))
                .orElse(List.of());
    }

    /**
     * Devuelve el conteo real de registros en Supabase para mostrarlo en el panel de administración.
     *
     * @return resumen del estado de persistencia
     */
    public DatabaseSummary getSummary() {
        if (!isDatabaseActive()) {
            return new DatabaseSummary(false, 0, 0, 0, 0);
        }
        long stores = storeJpaRepository.count();
        long products = productJpaRepository.count();
        long activeOffers = offerJpaRepository.findByCurrentTrueOrderByFinalPriceRefAsc().size();
        long history = priceHistoryJpaRepository == null ? 0 : priceHistoryJpaRepository.count();
        return new DatabaseSummary(true, stores, products, activeOffers, history);
    }

    private List<BuyOrWaitAdvisor.PricePoint> aggregateDailyHistory(Product product, PriceCalculator priceCalculator) {
        List<PriceHistory> rows = priceHistoryJpaRepository
                .findByStoreProductProductIdAndStoreProductActiveTrueOrderByRecordedAtAsc(product.getId());
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<LocalDate, BigDecimal> lowestPerDay = new TreeMap<>();
        for (PriceHistory row : rows) {
            LocalDate day = row.getRecordedAt().atZone(ZoneOffset.UTC).toLocalDate();
            BigDecimal totalOriginal = row.getPrice().add(row.getShipping() == null ? BigDecimal.ZERO : row.getShipping());
            BigDecimal copAmount = priceCalculator
                    .convert(new Money(totalOriginal, row.getCurrency().trim()), "COP", null)
                    .getAmount()
                    .setScale(0, RoundingMode.HALF_UP);
            lowestPerDay.merge(day, copAmount, BigDecimal::min);
        }
        return lowestPerDay.entrySet().stream()
                .map(e -> new BuyOrWaitAdvisor.PricePoint(e.getKey(), e.getValue()))
                .toList();
    }

    private boolean matchesQuery(Offer offer, SearchQuery query) {
        if (query == null) {
            return true;
        }
        StoreProduct sp = offer.getStoreProduct();
        Product product = sp.getProduct();
        String gtin = extractGtin(sp, product);

        if (query.hasGtin()) {
            return gtin != null && gtin.equalsIgnoreCase(query.gtin().trim());
        }
        if (query.text() == null || query.text().isBlank()) {
            return true;
        }
        String term = normalizeText(query.text());
        String searchable = normalizeText(String.join(" ",
                safe(sp.getTitle()),
                safe(sp.getStore().getName()),
                safe(product == null ? null : product.getName()),
                safe(product == null ? null : product.getModel()),
                safe(product == null || product.getBrand() == null ? null : product.getBrand().getName()),
                safe(product == null || product.getCategory() == null ? null : product.getCategory().getName()),
                safe(gtin)
        ));
        for (String token : term.split("\\s+")) {
            if (!token.isBlank() && !matchesTokenFlexible(searchable, token)) {
                return false;
            }
        }
        return true;
    }

    private boolean matchesTokenFlexible(String searchable, String token) {
        if (searchable.contains(token)) {
            return true;
        }
        if (token.length() > 4 && token.endsWith("es") && searchable.contains(token.substring(0, token.length() - 2))) {
            return true;
        }
        return token.length() > 3 && token.endsWith("s") && searchable.contains(token.substring(0, token.length() - 1));
    }

    private String normalizeText(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "");
    }

    private Map<Long, List<String>> loadImagesBatch(List<Offer> offers) {
        if (storeProductImageJpaRepository == null || offers.isEmpty()) {
            return Map.of();
        }
        List<Long> spIds = offers.stream()
                .map(o -> o.getStoreProduct().getId())
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (spIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> bySp = new java.util.HashMap<>();
        for (StoreProductImage img : storeProductImageJpaRepository.findByStoreProductIdInOrderByStoreProductIdAscPositionAsc(spIds)) {
            String url = img.getUrl();
            if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                bySp.computeIfAbsent(img.getStoreProduct().getId(), k -> new java.util.ArrayList<>()).add(url);
            }
        }
        return bySp;
    }

    private Map<Long, Map<String, String>> loadProductAttributesBatch(List<Offer> offers) {
        if (productAttributeJpaRepository == null || offers.isEmpty()) {
            return Map.of();
        }
        List<Long> productIds = offers.stream()
                .map(o -> o.getStoreProduct().getProduct())
                .filter(java.util.Objects::nonNull)
                .map(Product::getId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<String, String>> byProd = new java.util.HashMap<>();
        for (ProductAttribute attr : productAttributeJpaRepository.findByProductIdInWithProduct(productIds)) {
            if (attr.getProduct() != null && attr.getName() != null && attr.getValue() != null) {
                byProd.computeIfAbsent(attr.getProduct().getId(), k -> new java.util.LinkedHashMap<>())
                        .put(attr.getName().trim(), attr.getValue().trim());
            }
        }
        return byProd;
    }

    private RawOffer toRawOffer(Offer offer, List<String> prefetchedImages, Map<String, String> productAttrs) {
        StoreProduct sp = offer.getStoreProduct();
        Store store = sp.getStore();
        Product product = sp.getProduct();
        String brand = product != null && product.getBrand() != null ? product.getBrand().getName() : null;
        String model = product != null ? product.getModel() : null;
        String categoryName = product != null && product.getCategory() != null ? product.getCategory().getName() : "General";
        String gtin = extractGtin(sp, product);
        List<String> images = prefetchedImages != null ? prefetchedImages : List.of();
        if (images.isEmpty() && product != null) {
            images = product.getImages().stream()
                    .sorted(Comparator.comparingInt(ProductImage::getPosition))
                    .map(ProductImage::getUrl)
                    .filter(u -> u != null && (u.startsWith("http://") || u.startsWith("https://")))
                    .toList();
        }

        String extUpper = sp.getExternalId() == null ? "" : sp.getExternalId().trim().toUpperCase(Locale.ROOT);
        boolean isSyntheticDemo = co.edu.upc.samp.servicios.ingesta.OfferNormalizer.SYNTHETIC_DEMO_EXTERNAL_IDS
                .contains(extUpper);
        co.edu.upc.samp.entidades.DataKind effectiveKind = isSyntheticDemo
                ? co.edu.upc.samp.entidades.DataKind.DEMO
                : store.getDataKind();

        Map<String, String> attrs = new java.util.LinkedHashMap<>();
        attrs.put("categoria", categoryName);
        attrs.put("fuente", effectiveKind == co.edu.upc.samp.entidades.DataKind.REAL ? "Catálogo en vivo" : "Catálogo de ejemplo");
        if (productAttrs != null && !productAttrs.isEmpty()) {
            attrs.putAll(productAttrs);
        }

        return new RawOffer(
                store.getCode(),
                sp.getExternalId(),
                sp.getTitle(),
                offer.getSourceUrl() != null ? offer.getSourceUrl() : sp.getUrl(),
                offer.getPriceAmount(),
                offer.getCurrencyCode().trim(),
                offer.getShippingAmount(),
                offer.isShippingKnown(),
                offer.getTaxAmount(),
                offer.isTaxKnown(),
                offer.getAvailability(),
                brand,
                model,
                gtin,
                effectiveKind,
                images,
                attrs,
                offer.getCheckedAt()
        );
    }

    private String extractGtin(StoreProduct sp, Product product) {
        if (sp.getGtinRaw() != null && !sp.getGtinRaw().isBlank()) {
            return sp.getGtinRaw().trim();
        }
        if (product != null && !product.getIdentifiers().isEmpty()) {
            return product.getIdentifiers().getFirst().getValue();
        }
        return null;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
