package co.edu.upc.samp.servicios.ingesta;

import co.edu.upc.samp.datos.jpa.BrandJpaRepository;
import co.edu.upc.samp.datos.jpa.CategoryJpaRepository;
import co.edu.upc.samp.datos.jpa.OfferJpaRepository;
import co.edu.upc.samp.datos.jpa.PriceHistoryJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreProductImageJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreProductJpaRepository;
import co.edu.upc.samp.entidades.Brand;
import co.edu.upc.samp.entidades.Category;
import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.IdentifierType;
import co.edu.upc.samp.entidades.Money;
import co.edu.upc.samp.entidades.Offer;
import co.edu.upc.samp.entidades.PriceHistory;
import co.edu.upc.samp.entidades.Product;
import co.edu.upc.samp.entidades.RawOffer;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.entidades.StoreProduct;
import co.edu.upc.samp.entidades.StoreProductImage;
import co.edu.upc.samp.servicios.ExchangeRateService;
import co.edu.upc.samp.servicios.PriceCalculator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Normalizador de ofertas crudas hacia el modelo relacional de SAMP ({@code products},
 * {@code product_images}, {@code store_products}, {@code store_product_images},
 * {@code offers} append-only con {@code is_current} y {@code price_history}).
 */
@Service
public class OfferNormalizer {

    /**
     * Identificadores sintéticos de la semilla {@code DEMO} ({@code V5} y {@code CatalogFallbackConnector}).
     * Se desactivan automáticamente cuando una tienda obtiene catálogo real verificado.
     */
    public static final Set<String> SYNTHETIC_DEMO_EXTERNAL_IDS = Set.of(
            "MCO-XM5-01", "FAL-XM5-01", "MCO-G502-01", "ALI-G502-01",
            "FAL-AIR-01", "MCO-AIR-01", "TEMU-HUB-01", "ALI-HUB-01", "MCO-NUT-01",
            "MCO-R57600-01", "MCO-B650M-01", "MCO-DDR5-01", "MCO-RTX4060-01",
            "MCO-NV3-01", "TEMU-NV3-01", "MCO-CX650-01", "MCO-H5FLOW-01",
            "MCO-AK400-01", "TEMU-AK400-01", "MCO-LG24-01", "MCO-K2V2-01", "TEMU-K2V2-01"
    );

    private final PriceCalculator priceCalculator;
    private final StoreJpaRepository storeJpaRepository;
    private final ProductJpaRepository productJpaRepository;
    private final StoreProductJpaRepository storeProductJpaRepository;
    private final StoreProductImageJpaRepository storeProductImageJpaRepository;
    private final OfferJpaRepository offerJpaRepository;
    private final PriceHistoryJpaRepository priceHistoryJpaRepository;
    private final BrandJpaRepository brandJpaRepository;
    private final CategoryJpaRepository categoryJpaRepository;

    /**
     * Resultado de normalización y persistencia de una oferta.
     */
    public record NormalizeResult(
            Long storeProductId,
            Long offerId,
            boolean createdStoreProduct,
            boolean persistedToDb
    ) {
    }

    @Autowired
    public OfferNormalizer(
            PriceCalculator priceCalculator,
            @Autowired(required = false) StoreJpaRepository storeJpaRepository,
            @Autowired(required = false) ProductJpaRepository productJpaRepository,
            @Autowired(required = false) StoreProductJpaRepository storeProductJpaRepository,
            @Autowired(required = false) StoreProductImageJpaRepository storeProductImageJpaRepository,
            @Autowired(required = false) OfferJpaRepository offerJpaRepository,
            @Autowired(required = false) PriceHistoryJpaRepository priceHistoryJpaRepository,
            @Autowired(required = false) BrandJpaRepository brandJpaRepository,
            @Autowired(required = false) CategoryJpaRepository categoryJpaRepository
    ) {
        this.priceCalculator = priceCalculator;
        this.storeJpaRepository = storeJpaRepository;
        this.productJpaRepository = productJpaRepository;
        this.storeProductJpaRepository = storeProductJpaRepository;
        this.storeProductImageJpaRepository = storeProductImageJpaRepository;
        this.offerJpaRepository = offerJpaRepository;
        this.priceHistoryJpaRepository = priceHistoryJpaRepository;
        this.brandJpaRepository = brandJpaRepository;
        this.categoryJpaRepository = categoryJpaRepository;
    }

    /**
     * Constructor ligero para pruebas sin BD.
     */
    public OfferNormalizer(PriceCalculator priceCalculator) {
        this(priceCalculator, null, null, null, null, null, null, null, null);
    }

    /**
     * Indica si las dependencias JPA de escritura están disponibles.
     */
    public boolean isPersistenceEnabled() {
        return storeJpaRepository != null
                && productJpaRepository != null
                && storeProductJpaRepository != null
                && offerJpaRepository != null
                && priceHistoryJpaRepository != null;
    }

    /**
     * Desactiva publicaciones heredadas defectuosas sin imagen/URL real y retira filas sintéticas {@code DEMO}
     * cuando una tienda obtiene ofertas reales con imágenes válidas.
     */
    @Transactional
    public int cleanupLegacyImageLessRows(String storeCode) {
        if (!isPersistenceEnabled() || storeProductImageJpaRepository == null) {
            return 0;
        }
        Optional<Store> storeOpt = storeJpaRepository.findByCodeIgnoreCase(storeCode);
        if (storeOpt.isEmpty()) {
            return 0;
        }
        Store store = storeOpt.get();
        int cleaned = 0;
        for (StoreProduct sp : storeProductJpaRepository.findByStoreIdAndActiveTrue(store.getId())) {
            boolean syntheticDemo = sp.getExternalId() != null
                    && SYNTHETIC_DEMO_EXTERNAL_IDS.contains(sp.getExternalId().trim().toUpperCase(Locale.ROOT));
            boolean genericUrl = sp.getUrl() == null
                    || sp.getUrl().equalsIgnoreCase(store.getBaseUrl())
                    || sp.getUrl().equalsIgnoreCase("https://www.falabella.com.co/falabella-co")
                    || sp.getUrl().startsWith("https://www.aliexpress.us/");
            boolean noSpImages = storeProductImageJpaRepository.findByStoreProductIdOrderByPositionAsc(sp.getId()).isEmpty();
            boolean noCanonicalImages = sp.getProduct() == null || sp.getProduct().getImages().isEmpty();
            if (syntheticDemo || genericUrl || (noSpImages && noCanonicalImages)) {
                sp.setActive(false);
                storeProductJpaRepository.save(sp);
                offerJpaRepository.findFirstByStoreProductIdAndCurrentTrue(sp.getId()).ifPresent(o -> {
                    o.markSuperseded();
                    offerJpaRepository.save(o);
                });
                cleaned++;
            }
        }
        return cleaned;
    }

    /**
     * Indica si la tienda ya cuenta con al menos una oferta activa extraída por un conector real ({@code SCRAPER}),
     * evitando que fallos transitorios de red sobrescriban precios reales con precios fijos {@code DEMO}.
     */
    public boolean hasActiveRealOffers(String storeCode) {
        if (!isPersistenceEnabled() || storeProductImageJpaRepository == null) {
            return false;
        }
        Optional<Store> storeOpt = storeJpaRepository.findByCodeIgnoreCase(storeCode);
        if (storeOpt.isEmpty()) {
            return false;
        }
        Store store = storeOpt.get();
        for (StoreProduct sp : storeProductJpaRepository.findByStoreIdAndActiveTrue(store.getId())) {
            String ext = sp.getExternalId() == null ? "" : sp.getExternalId().trim().toUpperCase(Locale.ROOT);
            if (SYNTHETIC_DEMO_EXTERNAL_IDS.contains(ext)) {
                continue;
            }
            if (offerJpaRepository.findFirstByStoreProductIdAndCurrentTrue(sp.getId()).isEmpty()) {
                continue;
            }
            boolean hasScraperImage = storeProductImageJpaRepository
                    .findByStoreProductIdOrderByPositionAsc(sp.getId())
                    .stream()
                    .anyMatch(img -> "SCRAPER".equalsIgnoreCase(img.getSource()));
            if (hasScraperImage) {
                return true;
            }
        }
        return false;
    }

    /**
     * Actualiza el marcador transparente {@code stores.data_kind} cuando la tienda logra
     * ingestar datos reales con éxito.
     */
    @Transactional
    public void markStoreDataKind(String storeCode, DataKind kind) {
        if (storeJpaRepository == null || kind == null) {
            return;
        }
        storeJpaRepository.findByCodeIgnoreCase(storeCode).ifPresent(store -> {
            if (store.getDataKind() != kind) {
                store.setDataKind(kind);
                storeJpaRepository.save(store);
            }
        });
    }

    /**
     * Normaliza y persiste una oferta válida aplicando el patrón append-only en {@code offers}
     * y guardando todas las URLs de imágenes reales en {@code store_product_images} y {@code product_images}.
     */
    @Transactional
    public NormalizeResult normalizeAndPersist(RawOffer raw, Long executionId) {
        if (!isPersistenceEnabled()) {
            return new NormalizeResult(null, null, false, false);
        }

        Optional<Store> storeOpt = storeJpaRepository.findByCodeIgnoreCase(raw.storeCode());
        if (storeOpt.isEmpty()) {
            return new NormalizeResult(null, null, false, false);
        }
        Store store = storeOpt.get();

        // 1. Upsert de StoreProduct
        Optional<StoreProduct> existingSpOpt = storeProductJpaRepository
                .findByStoreIdAndExternalId(store.getId(), raw.externalId());
        boolean createdSp = existingSpOpt.isEmpty();
        StoreProduct sp = existingSpOpt.orElseGet(() ->
                new StoreProduct(store, raw.externalId(), raw.title(), raw.productUrl()));
        sp.refreshMetadata(raw.title(), raw.productUrl(), raw.brand(), raw.model(), raw.gtin());

        // 2. Emparejar con producto canónico por GTIN verificable o crear si no existe (y completar imagen si faltaba)
        Product canonical = resolveOrCreateCanonicalProduct(raw);
        if (canonical != null) {
            if (raw.gtin() != null && !raw.gtin().isBlank()) {
                sp.linkTo(canonical, (short) 1, new BigDecimal("1.0000"), "GTIN_EXACT");
            } else if (sp.getProduct() == null) {
                sp.linkTo(canonical, (short) 2, new BigDecimal("0.9000"), "TITLE_OR_MODEL");
            }
        }
        sp = storeProductJpaRepository.save(sp);

        // 3. Persistir URLs de imágenes reales en store_product_images
        persistStoreProductImages(sp, raw.imageUrls(), raw.dataKind() == DataKind.REAL ? "SCRAPER" : "DEMO");

        // 4. Calcular precio final de referencia en USD
        Money base = new Money(raw.price(), raw.currency());
        Money shipping = (raw.shippingKnown() && raw.shippingCost() != null)
                ? new Money(raw.shippingCost(), raw.currency())
                : null;
        Money tax = (raw.taxKnown() && raw.taxAmount() != null)
                ? new Money(raw.taxAmount(), raw.currency())
                : null;
        PriceCalculator.PriceBreakdown breakdown = priceCalculator.calculateFinalPrice(
                base, shipping, raw.shippingKnown(), tax, raw.taxKnown());
        Money refUsd = priceCalculator.convert(breakdown.knownTotal(), "USD", null);
        ExchangeRateService.RateSnapshot rateSnap = priceCalculator.getUsdToCopSnapshot();

        // 5. Append-only: marcar oferta vigente previa como reemplazada antes de insertar la nueva
        Optional<Offer> previousCurrent = offerJpaRepository.findFirstByStoreProductIdAndCurrentTrue(sp.getId());
        if (previousCurrent.isPresent()) {
            Offer prev = previousCurrent.get();
            prev.markSuperseded();
            offerJpaRepository.saveAndFlush(prev);
        }

        Offer freshOffer = new Offer(
                sp,
                raw.price(),
                raw.currency(),
                raw.shippingCost(),
                raw.shippingKnown(),
                raw.taxAmount(),
                raw.taxKnown(),
                refUsd.getAmount(),
                raw.availability()
        );
        freshOffer.setExecutionId(executionId);
        freshOffer.setExchangeRateId(rateSnap.id());
        freshOffer = offerJpaRepository.save(freshOffer);

        // 6. Registrar punto histórico en price_history
        Instant observedAt = raw.fetchedAt() == null ? Instant.now() : raw.fetchedAt();
        priceHistoryJpaRepository.save(new PriceHistory(freshOffer, observedAt));

        return new NormalizeResult(sp.getId(), freshOffer.getId(), createdSp, true);
    }

    private void persistStoreProductImages(StoreProduct sp, List<String> imageUrls, String source) {
        if (storeProductImageJpaRepository == null || imageUrls == null || imageUrls.isEmpty()) {
            return;
        }
        int pos = 0;
        for (String url : imageUrls) {
            if (pos >= 3) {
                break;
            }
            if (url == null || (!url.startsWith("http://") && !url.startsWith("https://"))) {
                continue;
            }
            if (!storeProductImageJpaRepository.existsByStoreProductIdAndUrl(sp.getId(), url)) {
                storeProductImageJpaRepository.save(new StoreProductImage(sp, url, pos, source));
            }
            pos++;
        }
    }

    private Product resolveOrCreateCanonicalProduct(RawOffer raw) {
        Product existing = null;
        if (raw.gtin() != null && !raw.gtin().isBlank()) {
            Product candidate = productJpaRepository.findByIdentifierValue(raw.gtin().trim()).orElse(null);
            if (candidate != null && (raw.dataKind() == DataKind.DEMO || titlesShareRelevantSignal(candidate.getName(), raw.title()))) {
                existing = candidate;
            }
        }
        if (existing == null) {
            existing = productJpaRepository.findByNameContainingIgnoreCaseOrderByNameAsc(raw.title())
                    .stream().findFirst().orElse(null);
        }
        if (existing != null) {
            // Backfill de imagen si el producto canónico existía pero no tenía fotografía
            if (existing.getImages().isEmpty() && raw.imageUrls() != null && !raw.imageUrls().isEmpty()) {
                for (String img : raw.imageUrls()) {
                    if (img != null && (img.startsWith("http://") || img.startsWith("https://"))) {
                        existing.addImageUrl(img);
                        break;
                    }
                }
                existing = productJpaRepository.save(existing);
            }
            return existing;
        }

        if (categoryJpaRepository == null) {
            return null;
        }
        String catName = raw.attributes().getOrDefault("categoria", "General");
        Category category = categoryJpaRepository.findFirstByNameIgnoreCase(catName)
                .orElseGet(() -> categoryJpaRepository.save(new Category(catName, null)));
        Brand brand = null;
        if (brandJpaRepository != null && raw.brand() != null && !raw.brand().isBlank()) {
            brand = brandJpaRepository.findByNameIgnoreCase(raw.brand().trim())
                    .orElseGet(() -> brandJpaRepository.save(new Brand(raw.brand().trim())));
        }
        Product created = new Product(brand, category, raw.title(), raw.model());
        if (raw.gtin() != null && !raw.gtin().isBlank()) {
            created.addIdentifier(IdentifierType.GTIN, raw.gtin().trim());
        }
        if (raw.imageUrls() != null) {
            for (String img : raw.imageUrls()) {
                if (img != null && (img.startsWith("http://") || img.startsWith("https://"))) {
                    created.addImageUrl(img);
                    break;
                }
            }
        }
        return productJpaRepository.save(created);
    }

    private boolean titlesShareRelevantSignal(String canonicalTitle, String candidateTitle) {
        if (canonicalTitle == null || candidateTitle == null) {
            return false;
        }
        String normA = canonicalTitle.toLowerCase().replaceAll("[^a-z0-9áéíóúñ\\s]", " ");
        String normB = candidateTitle.toLowerCase().replaceAll("[^a-z0-9áéíóúñ\\s]", " ");
        java.util.Set<String> tokensA = java.util.Arrays.stream(normA.split("\\s+"))
                .filter(t -> t.length() >= 4)
                .collect(java.util.stream.Collectors.toSet());
        if (tokensA.isEmpty()) {
            return false;
        }
        long overlap = java.util.Arrays.stream(normB.split("\\s+"))
                .filter(t -> t.length() >= 4 && tokensA.contains(t))
                .distinct()
                .count();
        return overlap >= 1;
    }
}
