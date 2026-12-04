package co.edu.upc.samp.servicios;

import co.edu.upc.samp.datos.jpa.BuildJpaRepository;
import co.edu.upc.samp.datos.jpa.FavoriteJpaRepository;
import co.edu.upc.samp.datos.jpa.NotificationJpaRepository;
import co.edu.upc.samp.datos.jpa.PriceAlertJpaRepository;
import co.edu.upc.samp.datos.jpa.ProductJpaRepository;
import co.edu.upc.samp.datos.jpa.UserPreferenceJpaRepository;
import co.edu.upc.samp.entidades.Build;
import co.edu.upc.samp.entidades.BuildItem;
import co.edu.upc.samp.entidades.Favorite;
import co.edu.upc.samp.entidades.Money;
import co.edu.upc.samp.entidades.Notification;
import co.edu.upc.samp.entidades.PriceAlert;
import co.edu.upc.samp.entidades.Product;
import co.edu.upc.samp.entidades.SearchQuery;
import co.edu.upc.samp.entidades.User;
import co.edu.upc.samp.entidades.UserPreference;
import co.edu.upc.samp.entidades.excepciones.EntityNotFoundException;
import co.edu.upc.samp.entidades.excepciones.ValidationException;
import co.edu.upc.samp.servicios.seguridad.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Servicio de cuenta personal del usuario autenticado: favoritos (RF-14), alertas de precio (RF-15),
 * notificaciones internas, configuraciones armadas guardadas (RF-25) y preferencias (RF-16).
 *
 * <p>Garantiza aislamiento estricto por propietario: cada usuario solo puede consultar, modificar
 * o eliminar sus propios registros. Opera contra PostgreSQL/Supabase mediante JPA cuando está
 * disponible y mantiene un respaldo funcional en memoria cuando la aplicación se inicia sin BD.
 */
@Service
public class UserAccountService {

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of("COP", "USD");
    private static final Set<String> SUPPORTED_LOCALES = Set.of("es-CO", "en-US");

    private final AuthService authService;
    private final SearchService searchService;
    private final PriceCalculator priceCalculator;

    private final FavoriteJpaRepository favoriteJpaRepository;
    private final PriceAlertJpaRepository priceAlertJpaRepository;
    private final NotificationJpaRepository notificationJpaRepository;
    private final UserPreferenceJpaRepository userPreferenceJpaRepository;
    private final BuildJpaRepository buildJpaRepository;
    private final ProductJpaRepository productJpaRepository;

    // Respaldo en memoria para modo local sin BD y pruebas unitarias
    private final Map<String, Set<String>> fallbackFavorites = new ConcurrentHashMap<>();
    private final Map<String, List<MemoryAlert>> fallbackAlerts = new ConcurrentHashMap<>();
    private final Map<String, List<MemoryNotification>> fallbackNotifications = new ConcurrentHashMap<>();
    private final Map<String, List<MemoryBuild>> fallbackBuilds = new ConcurrentHashMap<>();
    private final Map<String, PreferenceView> fallbackPreferences = new ConcurrentHashMap<>();
    private final AtomicLong memorySequence = new AtomicLong(100L);

    /**
     * Vista consolidada de una alerta de precio del usuario.
     */
    public record AlertView(
            Long id,
            String groupKey,
            String productTitle,
            BigDecimal targetPrice,
            String currency,
            BigDecimal currentPriceInCurrency,
            boolean triggered,
            Instant createdAt
    ) {
    }

    /**
     * Vista de una notificación interna del usuario.
     */
    public record NotificationView(
            Long id,
            Long alertId,
            String message,
            boolean read,
            Instant createdAt
    ) {
    }

    /**
     * Ítem individual dentro de un armado guardado.
     */
    public record BuildItemView(
            String groupKey,
            String productName,
            BigDecimal priceAtSave,
            int quantity
    ) {
    }

    /**
     * Vista de un armado o configuración guardada por el usuario.
     */
    public record BuildView(
            Long id,
            String name,
            String category,
            BigDecimal budget,
            String currency,
            String purpose,
            String status,
            BigDecimal totalEstimated,
            Instant createdAt,
            List<BuildItemView> items
    ) {
    }

    /**
     * Preferencias de visualización del usuario.
     */
    public record PreferenceView(
            String currencyCode,
            String locale,
            boolean showDemo
    ) {
    }

    @Autowired
    public UserAccountService(
            AuthService authService,
            SearchService searchService,
            PriceCalculator priceCalculator,
            @Autowired(required = false) FavoriteJpaRepository favoriteJpaRepository,
            @Autowired(required = false) PriceAlertJpaRepository priceAlertJpaRepository,
            @Autowired(required = false) NotificationJpaRepository notificationJpaRepository,
            @Autowired(required = false) UserPreferenceJpaRepository userPreferenceJpaRepository,
            @Autowired(required = false) BuildJpaRepository buildJpaRepository,
            @Autowired(required = false) ProductJpaRepository productJpaRepository
    ) {
        this.authService = authService;
        this.searchService = searchService;
        this.priceCalculator = priceCalculator;
        this.favoriteJpaRepository = favoriteJpaRepository;
        this.priceAlertJpaRepository = priceAlertJpaRepository;
        this.notificationJpaRepository = notificationJpaRepository;
        this.userPreferenceJpaRepository = userPreferenceJpaRepository;
        this.buildJpaRepository = buildJpaRepository;
        this.productJpaRepository = productJpaRepository;
    }

    /**
     * Constructor simplificado para pruebas unitarias en memoria sin contexto JPA.
     */
    public UserAccountService(AuthService authService, SearchService searchService, PriceCalculator priceCalculator) {
        this(authService, searchService, priceCalculator, null, null, null, null, null, null);
    }

    // =========================================================================
    // FAVORITOS (RF-14)
    // =========================================================================

    /**
     * Alterna el estado de favorito de un producto para el usuario autenticado.
     *
     * @param userEmail correo del usuario propietario
     * @param groupKey  clave o GTIN del producto
     * @return {@code true} si quedó guardado en favoritos, {@code false} si se retiró
     */
    @Transactional
    public boolean toggleFavorite(String userEmail, String groupKey) {
        User user = requireUser(userEmail);
        String cleanKey = requireNonBlank(groupKey, "La clave del producto es obligatoria.");
        SearchService.ProductComparisonGroup group = searchService.findGroupByKey(cleanKey, "COP");
        if (group == null) {
            throw new EntityNotFoundException("producto", cleanKey);
        }

        if (isJpaFavoritesReady(user)) {
            Optional<Product> productOpt = resolveCanonicalProduct(group);
            if (productOpt.isPresent()) {
                Product product = productOpt.get();
                if (favoriteJpaRepository.existsByUserIdAndProductId(user.getId(), product.getId())) {
                    favoriteJpaRepository.deleteByUserIdAndProductId(user.getId(), product.getId());
                    return false;
                }
                favoriteJpaRepository.save(new Favorite(user, product));
                return true;
            }
        }

        Set<String> userKeys = fallbackFavorites.computeIfAbsent(user.getEmail(), k -> Collections.synchronizedSet(new LinkedHashSet<>()));
        String canonicalKey = group.groupKey();
        if (userKeys.contains(canonicalKey)) {
            userKeys.remove(canonicalKey);
            return false;
        }
        userKeys.add(canonicalKey);
        return true;
    }

    /**
     * Devuelve el conjunto de claves de productos marcados como favoritos por el usuario.
     */
    public Set<String> listFavoriteKeys(String userEmail) {
        Optional<User> userOpt = authService.findByEmail(userEmail);
        if (userOpt.isEmpty()) {
            return Set.of();
        }
        User user = userOpt.get();
        Set<String> keys = new LinkedHashSet<>();
        if (isJpaFavoritesReady(user)) {
            for (Favorite fav : favoriteJpaRepository.findByUserIdOrderByCreatedAtDesc(user.getId())) {
                keys.add(extractGroupKey(fav.getProduct()));
            }
        }
        keys.addAll(fallbackFavorites.getOrDefault(user.getEmail(), Set.of()));
        return keys;
    }

    /**
     * Lista los grupos de comparación correspondientes a los favoritos del usuario.
     */
    public List<SearchService.ProductComparisonGroup> listFavoriteGroups(String userEmail, String currency) {
        Set<String> keys = listFavoriteKeys(userEmail);
        if (keys.isEmpty()) {
            return List.of();
        }
        String targetCurrency = normalizeCurrency(currency);
        List<SearchService.ProductComparisonGroup> groups = new ArrayList<>();
        for (String key : keys) {
            SearchService.ProductComparisonGroup group = searchService.findGroupByKey(key, targetCurrency);
            if (group != null) {
                groups.add(group);
            }
        }
        return groups;
    }

    // =========================================================================
    // ALERTAS DE PRECIO (RF-15) Y NOTIFICACIONES
    // =========================================================================

    /**
     * Crea una alerta de precio objetivo para un producto y evalúa de inmediato si ya se cumple.
     */
    @Transactional
    public AlertView createAlert(String userEmail, String groupKey, BigDecimal targetPrice, String currency) {
        User user = requireUser(userEmail);
        String cleanKey = requireNonBlank(groupKey, "Debes elegir un producto para crear la alerta.");
        if (targetPrice == null || targetPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException("El precio objetivo debe ser mayor que cero.");
        }
        String normalizedCur = normalizeCurrency(currency);
        SearchService.ProductComparisonGroup group = searchService.findGroupByKey(cleanKey, normalizedCur);
        if (group == null) {
            throw new EntityNotFoundException("producto", cleanKey);
        }

        BigDecimal currentPrice = group.bestOffer().totalInTarget().getAmount();

        if (isJpaAlertsReady(user)) {
            Optional<Product> productOpt = resolveCanonicalProduct(group);
            if (productOpt.isPresent()) {
                PriceAlert alert = new PriceAlert(user, productOpt.get(), targetPrice, normalizedCur);
                boolean triggered = alert.shouldTrigger(currentPrice);
                if (triggered) {
                    alert.markNotified();
                }
                PriceAlert saved = priceAlertJpaRepository.save(alert);
                if (triggered) {
                    saveNotification(user, saved.getId(), buildTriggeredMessage(group, targetPrice, normalizedCur, currentPrice));
                }
                return toAlertView(saved, group, currentPrice);
            }
        }

        long id = memorySequence.incrementAndGet();
        boolean triggered = currentPrice.compareTo(targetPrice) <= 0;
        MemoryAlert alert = new MemoryAlert(id, user.getEmail(), group.groupKey(), group.canonicalTitle(),
                targetPrice, normalizedCur, triggered, Instant.now());
        fallbackAlerts.computeIfAbsent(user.getEmail(), k -> Collections.synchronizedList(new ArrayList<>())).add(alert);
        if (triggered) {
            saveMemoryNotification(user.getEmail(), id, buildTriggeredMessage(group, targetPrice, normalizedCur, currentPrice));
        }
        return new AlertView(id, alert.groupKey(), alert.productTitle(), alert.targetPrice(),
                alert.currency(), currentPrice, alert.triggered(), alert.createdAt());
    }

    /**
     * Lista las alertas de precio del usuario autenticado, evaluando si alguna acaba de cumplirse.
     */
    @Transactional
    public List<AlertView> listAlerts(String userEmail) {
        User user = requireUser(userEmail);
        List<AlertView> result = new ArrayList<>();

        if (isJpaAlertsReady(user)) {
            for (PriceAlert alert : priceAlertJpaRepository.findByUserIdOrderByCreatedAtDesc(user.getId())) {
                String key = alert.getProduct() != null ? extractGroupKey(alert.getProduct()) : "";
                String cur = normalizeCurrency(alert.getCurrency());
                SearchService.ProductComparisonGroup group = key.isBlank() ? null : searchService.findGroupByKey(key, cur);
                BigDecimal currentPrice = group != null ? group.bestOffer().totalInTarget().getAmount() : null;
                if (currentPrice != null && alert.shouldTrigger(currentPrice)) {
                    alert.markNotified();
                    priceAlertJpaRepository.save(alert);
                    saveNotification(user, alert.getId(), buildTriggeredMessage(group, alert.getTargetPrice(), cur, currentPrice));
                }
                result.add(toAlertView(alert, group, currentPrice));
            }
        }

        List<MemoryAlert> memAlerts = fallbackAlerts.getOrDefault(user.getEmail(), List.of());
        for (int i = 0; i < memAlerts.size(); i++) {
            MemoryAlert ma = memAlerts.get(i);
            SearchService.ProductComparisonGroup group = searchService.findGroupByKey(ma.groupKey(), ma.currency());
            BigDecimal currentPrice = group != null ? group.bestOffer().totalInTarget().getAmount() : null;
            boolean triggered = ma.triggered();
            if (!triggered && currentPrice != null && currentPrice.compareTo(ma.targetPrice()) <= 0) {
                triggered = true;
                MemoryAlert updated = new MemoryAlert(ma.id(), ma.userEmail(), ma.groupKey(), ma.productTitle(),
                        ma.targetPrice(), ma.currency(), true, ma.createdAt());
                memAlerts.set(i, updated);
                saveMemoryNotification(user.getEmail(), ma.id(),
                        buildTriggeredMessage(group, ma.targetPrice(), ma.currency(), currentPrice));
            }
            result.add(new AlertView(ma.id(), ma.groupKey(), ma.productTitle(), ma.targetPrice(),
                    ma.currency(), currentPrice, triggered, ma.createdAt()));
        }

        result.sort(Comparator.comparing(AlertView::createdAt).reversed());
        return result;
    }

    /**
     * Elimina una alerta de precio verificando que pertenezca al usuario autenticado.
     */
    @Transactional
    public void deleteAlert(String userEmail, Long alertId) {
        User user = requireUser(userEmail);
        if (alertId == null) {
            throw new ValidationException("El identificador de la alerta es obligatorio.");
        }

        if (isJpaAlertsReady(user)) {
            Optional<PriceAlert> owned = priceAlertJpaRepository.findByIdAndUserId(alertId, user.getId());
            if (owned.isPresent()) {
                priceAlertJpaRepository.delete(owned.get());
                return;
            }
        }

        List<MemoryAlert> memAlerts = fallbackAlerts.get(user.getEmail());
        boolean removed = memAlerts != null && memAlerts.removeIf(a -> alertId.equals(a.id()));
        if (!removed) {
            throw new EntityNotFoundException("alerta de precio", alertId);
        }
    }

    /**
     * Lista todas las notificaciones del usuario autenticado (más recientes primero).
     */
    public List<NotificationView> listNotifications(String userEmail) {
        User user = requireUser(userEmail);
        List<NotificationView> views = new ArrayList<>();

        if (notificationJpaRepository != null && user.getId() != null) {
            for (Notification n : notificationJpaRepository.findByUserIdOrderByCreatedAtDesc(user.getId())) {
                views.add(new NotificationView(n.getId(), n.getAlertId(), n.getMessage(), n.isRead(), n.getCreatedAt()));
            }
        }

        for (MemoryNotification mn : fallbackNotifications.getOrDefault(user.getEmail(), List.of())) {
            views.add(new NotificationView(mn.id(), mn.alertId(), mn.message(), mn.read(), mn.createdAt()));
        }

        views.sort(Comparator.comparing(NotificationView::createdAt).reversed());
        return views;
    }

    /**
     * Marca una notificación como leída verificando propiedad del usuario.
     */
    @Transactional
    public void markNotificationRead(String userEmail, Long notificationId) {
        User user = requireUser(userEmail);
        if (notificationId == null) {
            throw new ValidationException("El identificador de la notificación es obligatorio.");
        }
        if (notificationJpaRepository != null && user.getId() != null) {
            Optional<Notification> owned = notificationJpaRepository.findByIdAndUserId(notificationId, user.getId());
            if (owned.isPresent()) {
                Notification n = owned.get();
                n.markAsRead();
                notificationJpaRepository.save(n);
                return;
            }
        }
        List<MemoryNotification> memList = fallbackNotifications.getOrDefault(user.getEmail(), List.of());
        for (int i = 0; i < memList.size(); i++) {
            MemoryNotification mn = memList.get(i);
            if (notificationId.equals(mn.id())) {
                memList.set(i, new MemoryNotification(mn.id(), mn.userEmail(), mn.alertId(), mn.message(), true, mn.createdAt()));
                return;
            }
        }
        throw new EntityNotFoundException("notificación", notificationId);
    }

    // =========================================================================
    // ARMADOS GUARDADOS (RF-25)
    // =========================================================================

    /**
     * Guarda una configuración armada con presupuesto para el usuario autenticado.
     */
    @Transactional
    public BuildView saveBuild(
            String userEmail,
            String name,
            String category,
            BigDecimal budget,
            String currency,
            String purpose,
            List<String> requestedGroupKeys
    ) {
        User user = requireUser(userEmail);
        String cleanName = (name == null || name.isBlank()) ? "Mi configuración SAMP" : name.trim();
        String cleanCategory = (category == null || category.isBlank()) ? "GENERAL" : category.trim().toUpperCase(Locale.ROOT);
        String normalizedCur = normalizeCurrency(currency);
        BigDecimal safeBudget = (budget == null || budget.compareTo(BigDecimal.ZERO) <= 0)
                ? new BigDecimal("2000000")
                : budget;

        List<SearchService.ProductComparisonGroup> selectedGroups = resolveBuildGroups(requestedGroupKeys, safeBudget, normalizedCur);
        boolean allComplete = selectedGroups.stream().allMatch(g -> g.bestOffer().completeTotal());
        BigDecimal total = selectedGroups.stream()
                .map(g -> g.bestOffer().totalInTarget().getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String status = selectedGroups.isEmpty()
                ? "DRAFT"
                : (!allComplete ? "INCOMPLETE" : (total.compareTo(safeBudget) <= 0 ? "VALID" : "DRAFT"));

        if (buildJpaRepository != null && productJpaRepository != null && user.getId() != null) {
            Build build = new Build(user, cleanName, cleanCategory, safeBudget, normalizedCur, purpose);
            build.setStatus(status);
            for (SearchService.ProductComparisonGroup g : selectedGroups) {
                Optional<Product> productOpt = resolveCanonicalProduct(g);
                if (productOpt.isPresent()) {
                    build.addItem(new BuildItem(build, productOpt.get(), null, g.bestOffer().totalInTarget().getAmount(), 1));
                }
            }
            Build saved = buildJpaRepository.save(build);
            return toBuildView(saved);
        }

        long id = memorySequence.incrementAndGet();
        List<BuildItemView> itemViews = selectedGroups.stream()
                .map(g -> new BuildItemView(g.groupKey(), g.canonicalTitle(), g.bestOffer().totalInTarget().getAmount(), 1))
                .toList();
        MemoryBuild memBuild = new MemoryBuild(id, user.getEmail(), cleanName, cleanCategory, safeBudget,
                normalizedCur, purpose, status, total, Instant.now(), itemViews);
        fallbackBuilds.computeIfAbsent(user.getEmail(), k -> Collections.synchronizedList(new ArrayList<>())).add(memBuild);
        return toBuildView(memBuild);
    }

    /**
     * Lista los armados guardados del usuario autenticado.
     */
    public List<BuildView> listBuilds(String userEmail) {
        User user = requireUser(userEmail);
        List<BuildView> views = new ArrayList<>();
        if (buildJpaRepository != null && user.getId() != null) {
            for (Build build : buildJpaRepository.findByUserIdOrderByCreatedAtDesc(user.getId())) {
                views.add(toBuildView(build));
            }
        }
        for (MemoryBuild mb : fallbackBuilds.getOrDefault(user.getEmail(), List.of())) {
            views.add(toBuildView(mb));
        }
        views.sort(Comparator.comparing(BuildView::createdAt).reversed());
        return views;
    }

    /**
     * Elimina un armado guardado verificando que pertenezca al usuario autenticado.
     */
    @Transactional
    public void deleteBuild(String userEmail, Long buildId) {
        User user = requireUser(userEmail);
        if (buildId == null) {
            throw new ValidationException("El identificador de la configuración es obligatorio.");
        }
        if (buildJpaRepository != null && user.getId() != null) {
            Optional<Build> found = buildJpaRepository.findById(buildId)
                    .filter(b -> b.getUser() != null && user.getId().equals(b.getUser().getId()));
            if (found.isPresent()) {
                buildJpaRepository.delete(found.get());
                return;
            }
        }
        List<MemoryBuild> memBuilds = fallbackBuilds.get(user.getEmail());
        boolean removed = memBuilds != null && memBuilds.removeIf(b -> buildId.equals(b.id()));
        if (!removed) {
            throw new EntityNotFoundException("configuración armada", buildId);
        }
    }

    // =========================================================================
    // PREFERENCIAS DE USUARIO (RF-16)
    // =========================================================================

    /**
     * Obtiene las preferencias de moneda e idioma del usuario (o valores por defecto de Colombia).
     */
    public PreferenceView getPreferences(String userEmail) {
        if (userEmail == null || userEmail.isBlank()) {
            return new PreferenceView("COP", "es-CO", true);
        }
        Optional<User> userOpt = authService.findByEmail(userEmail);
        if (userOpt.isEmpty()) {
            return new PreferenceView("COP", "es-CO", true);
        }
        User user = userOpt.get();
        PreferenceView memPref = fallbackPreferences.get(user.getEmail());
        boolean showDemo = memPref == null || memPref.showDemo();

        if (userPreferenceJpaRepository != null && user.getId() != null) {
            Optional<UserPreference> dbPref = userPreferenceJpaRepository.findById(user.getId());
            if (dbPref.isPresent()) {
                return new PreferenceView(
                        dbPref.get().getCurrencyCode(),
                        dbPref.get().getLocale(),
                        dbPref.get().isShowDemo());
            }
        }
        return memPref != null ? memPref : new PreferenceView("COP", user.getLocale(), true);
    }

    /**
     * Actualiza y persiste las preferencias de visualización del usuario autenticado.
     */
    @Transactional
    public PreferenceView updatePreferences(String userEmail, String currencyCode, String locale, boolean showDemo) {
        User user = requireUser(userEmail);
        String cur = normalizeCurrency(currencyCode);
        String loc = normalizeLocale(locale);

        if (userPreferenceJpaRepository != null && user.getId() != null) {
            UserPreference pref = userPreferenceJpaRepository.findById(user.getId())
                    .orElseGet(() -> new UserPreference(user.getId(), cur, loc));
            pref.setCurrencyCode(cur);
            pref.setLocale(loc);
            pref.setShowDemo(showDemo);
            userPreferenceJpaRepository.save(pref);
        }

        PreferenceView updated = new PreferenceView(cur, loc, showDemo);
        fallbackPreferences.put(user.getEmail(), updated);
        return updated;
    }

    // =========================================================================
    // UTILIDADES INTERNAS
    // =========================================================================

    private User requireUser(String userEmail) {
        return authService.findByEmail(userEmail)
                .orElseThrow(() -> new EntityNotFoundException("usuario", userEmail));
    }

    private String requireNonBlank(String value, String errorMessage) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(errorMessage);
        }
        return value.trim();
    }

    private String normalizeCurrency(String currency) {
        String clean = (currency == null || currency.isBlank()) ? "COP" : currency.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_CURRENCIES.contains(clean)) {
            throw new ValidationException("Moneda no soportada: " + clean + ". Usa COP o USD.");
        }
        return clean;
    }

    private String normalizeLocale(String locale) {
        String clean = (locale == null || locale.isBlank()) ? "es-CO" : locale.trim();
        if (!SUPPORTED_LOCALES.contains(clean)) {
            throw new ValidationException("Idioma no soportado: " + clean + ". Usa es-CO o en-US.");
        }
        return clean;
    }

    private boolean isJpaFavoritesReady(User user) {
        return favoriteJpaRepository != null && productJpaRepository != null && user.getId() != null;
    }

    private boolean isJpaAlertsReady(User user) {
        return priceAlertJpaRepository != null && productJpaRepository != null && user.getId() != null;
    }

    private Optional<Product> resolveCanonicalProduct(SearchService.ProductComparisonGroup group) {
        if (productJpaRepository == null || group == null) {
            return Optional.empty();
        }
        if (group.gtin() != null && !group.gtin().isBlank()) {
            Optional<Product> byGtin = productJpaRepository.findByIdentifierValue(group.gtin().trim());
            if (byGtin.isPresent()) {
                return byGtin;
            }
        }
        Optional<Product> byKey = productJpaRepository.findByIdentifierValue(group.groupKey());
        if (byKey.isPresent()) {
            return byKey;
        }
        return productJpaRepository.findByNameContainingIgnoreCaseOrderByNameAsc(group.canonicalTitle())
                .stream().findFirst();
    }

    private String extractGroupKey(Product product) {
        if (product == null) {
            return "";
        }
        if (!product.getIdentifiers().isEmpty()) {
            return product.getIdentifiers().getFirst().getValue();
        }
        return product.getName();
    }

    private void saveNotification(User user, Long alertId, String message) {
        if (notificationJpaRepository != null && user.getId() != null) {
            notificationJpaRepository.save(new Notification(user, alertId, message));
            return;
        }
        saveMemoryNotification(user.getEmail(), alertId, message);
    }

    private void saveMemoryNotification(String userEmail, Long alertId, String message) {
        long id = memorySequence.incrementAndGet();
        fallbackNotifications.computeIfAbsent(userEmail, k -> Collections.synchronizedList(new ArrayList<>()))
                .add(new MemoryNotification(id, userEmail, alertId, message, false, Instant.now()));
    }

    private String buildTriggeredMessage(
            SearchService.ProductComparisonGroup group,
            BigDecimal targetPrice,
            String currency,
            BigDecimal currentPrice
    ) {
        String curFmt = formatAmount(currentPrice, currency);
        String tgtFmt = formatAmount(targetPrice, currency);
        return String.format("¡Precio objetivo alcanzado! %s está en %s en %s (tu objetivo era %s).",
                group.canonicalTitle(), curFmt, group.bestOffer().storeName(), tgtFmt);
    }

    private String formatAmount(BigDecimal amount, String currency) {
        BigDecimal rounded = "COP".equalsIgnoreCase(currency)
                ? amount.setScale(0, RoundingMode.HALF_UP)
                : amount.setScale(2, RoundingMode.HALF_UP);
        return "$ " + rounded.toPlainString() + " " + currency;
    }

    private AlertView toAlertView(PriceAlert alert, SearchService.ProductComparisonGroup group, BigDecimal currentPrice) {
        String key = group != null ? group.groupKey() : (alert.getProduct() != null ? extractGroupKey(alert.getProduct()) : "");
        String title = group != null ? group.canonicalTitle()
                : (alert.getProduct() != null ? alert.getProduct().getName() : "Producto");
        return new AlertView(alert.getId(), key, title, alert.getTargetPrice(), alert.getCurrency().trim(),
                currentPrice, alert.isNotified(), alert.getCreatedAt());
    }

    private List<SearchService.ProductComparisonGroup> resolveBuildGroups(
            List<String> requestedKeys,
            BigDecimal budget,
            String currency
    ) {
        List<SearchService.ProductComparisonGroup> selected = new ArrayList<>();
        if (requestedKeys != null && !requestedKeys.isEmpty()) {
            for (String key : requestedKeys) {
                if (key == null || key.isBlank()) continue;
                SearchService.ProductComparisonGroup g = searchService.findGroupByKey(key.trim(), currency);
                if (g != null) {
                    selected.add(g);
                }
            }
            if (!selected.isEmpty()) {
                return selected;
            }
        }
        SearchService.SearchResponse all = searchService.search(new SearchQuery("", "", "", currency, 10), false);
        BigDecimal running = BigDecimal.ZERO;
        for (SearchService.ProductComparisonGroup g : all.groups()) {
            BigDecimal cost = g.bestOffer().totalInTarget().getAmount();
            if (running.add(cost).compareTo(budget) <= 0 && selected.size() < 4) {
                selected.add(g);
                running = running.add(cost);
            }
        }
        return selected;
    }

    private BuildView toBuildView(Build build) {
        List<BuildItemView> items = build.getItems().stream()
                .map(i -> new BuildItemView(
                        extractGroupKey(i.getProduct()),
                        i.getProduct().getName(),
                        i.getPriceAtSave(),
                        i.getQuantity()))
                .toList();
        return new BuildView(build.getId(), build.getName(), build.getCategory(), build.getBudget(),
                build.getCurrency().trim(), build.getPurpose(), build.getStatus(),
                build.getTotalFinalRef(), build.getCreatedAt(), items);
    }

    private BuildView toBuildView(MemoryBuild mb) {
        return new BuildView(mb.id(), mb.name(), mb.category(), mb.budget(), mb.currency(),
                mb.purpose(), mb.status(), mb.total(), mb.createdAt(), mb.items());
    }

    private record MemoryAlert(
            Long id, String userEmail, String groupKey, String productTitle,
            BigDecimal targetPrice, String currency, boolean triggered, Instant createdAt
    ) {
    }

    private record MemoryNotification(
            Long id, String userEmail, Long alertId, String message, boolean read, Instant createdAt
    ) {
    }

    private record MemoryBuild(
            Long id, String userEmail, String name, String category, BigDecimal budget, String currency,
            String purpose, String status, BigDecimal total, Instant createdAt, List<BuildItemView> items
    ) {
    }
}
