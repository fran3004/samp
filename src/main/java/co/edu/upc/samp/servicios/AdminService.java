package co.edu.upc.samp.servicios;

import co.edu.upc.samp.datos.jpa.StoreConnectorJpaRepository;
import co.edu.upc.samp.datos.jpa.StoreJpaRepository;
import co.edu.upc.samp.datos.jpa.SystemSettingJpaRepository;
import co.edu.upc.samp.entidades.CircuitState;
import co.edu.upc.samp.entidades.ConnectorKind;
import co.edu.upc.samp.entidades.DataKind;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.entidades.StoreConnectorConfig;
import co.edu.upc.samp.entidades.SystemSetting;
import co.edu.upc.samp.entidades.User;
import co.edu.upc.samp.entidades.excepciones.EntityNotFoundException;
import co.edu.upc.samp.entidades.excepciones.ValidationException;
import co.edu.upc.samp.servicios.ia.AiOrchestrator;
import co.edu.upc.samp.servicios.seguridad.AuthService;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio de administración de plataforma (RF-13 / RF-17 / RF-26).
 *
 * <p>Permite al perfil {@code ADMIN} gestionar el estado y origen de datos ({@code REAL}/{@code DEMO})
 * de las 5 tiendas, activar o pausar conectores, administrar cuentas y roles de usuarios y cambiar
 * dinámicamente el proveedor de IA activo ({@code mock} / {@code gemini}).
 */
@Service
public class AdminService {

    public static final String SETTING_AI_PROVIDER = "samp.ai.provider";

    private final AuthService authService;
    private final SearchService searchService;
    private final AiOrchestrator aiOrchestrator;
    private final StoreJpaRepository storeJpaRepository;
    private final StoreConnectorJpaRepository storeConnectorJpaRepository;
    private final SystemSettingJpaRepository systemSettingJpaRepository;

    private final Map<String, StoreAdminView> fallbackStores = new ConcurrentHashMap<>();
    private final Map<Long, ConnectorAdminView> fallbackConnectors = new ConcurrentHashMap<>();

    /**
     * Vista administrativa de una tienda configurada en SAMP.
     */
    public record StoreAdminView(
            String code,
            String name,
            String baseUrl,
            String defaultCurrency,
            boolean active,
            DataKind dataKind
    ) {
    }

    /**
     * Vista administrativa de un conector de tienda y su disyuntor (circuit breaker).
     */
    public record ConnectorAdminView(
            Long id,
            String storeCode,
            String storeName,
            String connectorType,
            ConnectorKind kind,
            int priority,
            boolean enabled,
            CircuitState circuitState,
            BigDecimal successRate,
            int consecutiveFailures
    ) {
    }

    /**
     * Estado actual del proveedor de IA configurado.
     */
    public record AiProviderStatus(
            String activeProvider,
            boolean geminiKeyConfigured
    ) {
    }

    @Autowired
    public AdminService(
            AuthService authService,
            SearchService searchService,
            AiOrchestrator aiOrchestrator,
            @Autowired(required = false) StoreJpaRepository storeJpaRepository,
            @Autowired(required = false) StoreConnectorJpaRepository storeConnectorJpaRepository,
            @Autowired(required = false) SystemSettingJpaRepository systemSettingJpaRepository
    ) {
        this.authService = authService;
        this.searchService = searchService;
        this.aiOrchestrator = aiOrchestrator;
        this.storeJpaRepository = storeJpaRepository;
        this.storeConnectorJpaRepository = storeConnectorJpaRepository;
        this.systemSettingJpaRepository = systemSettingJpaRepository;
        seedFallbackViews();
    }

    /**
     * Constructor simplificado para pruebas unitarias en memoria.
     */
    public AdminService(AuthService authService, SearchService searchService, AiOrchestrator aiOrchestrator) {
        this(authService, searchService, aiOrchestrator, null, null, null);
    }

    @PostConstruct
    void syncInitialState() {
        if (storeJpaRepository != null) {
            for (Store store : storeJpaRepository.findAll()) {
                searchService.setStoreActive(store.getCode(), store.isActive());
                searchService.setStoreDataKindOverride(store.getCode(), store.getDataKind());
            }
        }
    }

    private void seedFallbackViews() {
        List<StoreAdminView> defaults = List.of(
                new StoreAdminView("MERCADOLIBRE_CO", "Mercado Libre Colombia", "https://www.mercadolibre.com.co", "COP", true, DataKind.DEMO),
                new StoreAdminView("AMAZON_CO", "Amazon (Envío a Colombia)", "https://www.amazon.com", "USD", true, DataKind.DEMO),
                new StoreAdminView("TEMU_CO", "Temu Colombia", "https://www.temu.com/co", "COP", true, DataKind.DEMO),
                new StoreAdminView("FALABELLA_CO", "Falabella Colombia", "https://www.falabella.com.co", "COP", true, DataKind.DEMO),
                new StoreAdminView("ALIEXPRESS_CO", "AliExpress Choice", "https://es.aliexpress.com", "USD", true, DataKind.DEMO)
        );
        long connId = 1L;
        for (StoreAdminView s : defaults) {
            fallbackStores.put(s.code(), s);
            fallbackConnectors.put(connId, new ConnectorAdminView(
                    connId, s.code(), s.name(), s.code() + "_SCRAPER", ConnectorKind.SCRAPER, 1,
                    true, CircuitState.CLOSED, BigDecimal.ONE, 0));
            connId++;
            fallbackConnectors.put(connId, new ConnectorAdminView(
                    connId, s.code(), s.name(), "CatalogFallbackConnector", ConnectorKind.FALLBACK, 2,
                    true, CircuitState.CLOSED, BigDecimal.ONE, 0));
            connId++;
        }
    }

    /**
     * Lista todas las tiendas con su estado actual (BD o respaldo en memoria).
     */
    public List<StoreAdminView> listStores() {
        if (storeJpaRepository != null) {
            return storeJpaRepository.findAll().stream()
                    .sorted(Comparator.comparing(Store::getName))
                    .map(s -> new StoreAdminView(
                            s.getCode(), s.getName(), s.getBaseUrl(),
                            s.getDefaultCurrency().trim(), s.isActive(), s.getDataKind()))
                    .toList();
        }
        return fallbackStores.values().stream()
                .sorted(Comparator.comparing(StoreAdminView::name))
                .toList();
    }

    /**
     * Lista todos los conectores ordenados por tienda y prioridad.
     */
    public List<ConnectorAdminView> listConnectors() {
        if (storeConnectorJpaRepository != null) {
            return storeConnectorJpaRepository.findAll().stream()
                    .sorted(Comparator.comparing((StoreConnectorConfig c) -> c.getStore().getName())
                            .thenComparingInt(StoreConnectorConfig::getPriority))
                    .map(c -> new ConnectorAdminView(
                            c.getId(), c.getStore().getCode(), c.getStore().getName(),
                            c.getConnectorType(), c.getKind(), c.getPriority(),
                            c.isEnabled(), c.getCircuitState(), c.getSuccessRate(), c.getConsecutiveFailures()))
                    .toList();
        }
        List<ConnectorAdminView> list = new ArrayList<>(fallbackConnectors.values());
        list.sort(Comparator.comparing(ConnectorAdminView::storeName).thenComparingInt(ConnectorAdminView::priority));
        return list;
    }

    /**
     * Activa o pausa una tienda en PostgreSQL/Supabase y refleja el cambio de inmediato en {@link SearchService}.
     */
    @Transactional
    public StoreAdminView toggleStoreActive(String storeCode) {
        String code = normalizeCode(storeCode);
        if (storeJpaRepository != null) {
            Store store = storeJpaRepository.findByCodeIgnoreCase(code)
                    .orElseThrow(() -> new EntityNotFoundException("tienda", code));
            store.setActive(!store.isActive());
            Store saved = storeJpaRepository.save(store);
            searchService.setStoreActive(saved.getCode(), saved.isActive());
            return new StoreAdminView(saved.getCode(), saved.getName(), saved.getBaseUrl(),
                    saved.getDefaultCurrency().trim(), saved.isActive(), saved.getDataKind());
        }
        StoreAdminView current = fallbackStores.get(code);
        if (current == null) {
            throw new EntityNotFoundException("tienda", code);
        }
        StoreAdminView updated = new StoreAdminView(current.code(), current.name(), current.baseUrl(),
                current.defaultCurrency(), !current.active(), current.dataKind());
        fallbackStores.put(code, updated);
        searchService.setStoreActive(code, updated.active());
        return updated;
    }

    /**
     * Actualiza el origen de datos ({@code REAL} o {@code DEMO}) de una tienda.
     */
    @Transactional
    public StoreAdminView updateStoreDataKind(String storeCode, DataKind dataKind) {
        String code = normalizeCode(storeCode);
        if (dataKind == null) {
            throw new ValidationException("El origen de datos (REAL o DEMO) es obligatorio.");
        }
        if (storeJpaRepository != null) {
            Store store = storeJpaRepository.findByCodeIgnoreCase(code)
                    .orElseThrow(() -> new EntityNotFoundException("tienda", code));
            store.setDataKind(dataKind);
            Store saved = storeJpaRepository.save(store);
            searchService.setStoreDataKindOverride(saved.getCode(), saved.getDataKind());
            return new StoreAdminView(saved.getCode(), saved.getName(), saved.getBaseUrl(),
                    saved.getDefaultCurrency().trim(), saved.isActive(), saved.getDataKind());
        }
        StoreAdminView current = fallbackStores.get(code);
        if (current == null) {
            throw new EntityNotFoundException("tienda", code);
        }
        StoreAdminView updated = new StoreAdminView(current.code(), current.name(), current.baseUrl(),
                current.defaultCurrency(), current.active(), dataKind);
        fallbackStores.put(code, updated);
        searchService.setStoreDataKindOverride(code, dataKind);
        return updated;
    }

    /**
     * Habilita o deshabilita un conector específico de tienda.
     */
    @Transactional
    public ConnectorAdminView toggleConnectorEnabled(Long connectorId) {
        if (connectorId == null) {
            throw new ValidationException("El identificador del conector es obligatorio.");
        }
        if (storeConnectorJpaRepository != null) {
            StoreConnectorConfig config = storeConnectorJpaRepository.findById(connectorId)
                    .orElseThrow(() -> new EntityNotFoundException("conector", connectorId));
            config.setEnabled(!config.isEnabled());
            StoreConnectorConfig saved = storeConnectorJpaRepository.save(config);
            return new ConnectorAdminView(
                    saved.getId(), saved.getStore().getCode(), saved.getStore().getName(),
                    saved.getConnectorType(), saved.getKind(), saved.getPriority(),
                    saved.isEnabled(), saved.getCircuitState(), saved.getSuccessRate(), saved.getConsecutiveFailures());
        }
        ConnectorAdminView current = fallbackConnectors.get(connectorId);
        if (current == null) {
            throw new EntityNotFoundException("conector", connectorId);
        }
        ConnectorAdminView updated = new ConnectorAdminView(
                current.id(), current.storeCode(), current.storeName(), current.connectorType(),
                current.kind(), current.priority(), !current.enabled(),
                current.circuitState(), current.successRate(), current.consecutiveFailures());
        fallbackConnectors.put(connectorId, updated);
        return updated;
    }

    /**
     * Activa o desactiva una cuenta de usuario evitando autodesactivación.
     */
    @Transactional
    public User toggleUserEnabled(Long userId, String actingAdminEmail) {
        return authService.toggleUserEnabled(userId, actingAdminEmail);
    }

    /**
     * Asigna o revoca el rol {@code ADMIN} de un usuario.
     */
    @Transactional
    public User toggleUserAdminRole(Long userId, String actingAdminEmail) {
        return authService.toggleAdminRole(userId, actingAdminEmail);
    }

    /**
     * Devuelve el estado actual del proveedor de IA.
     */
    public AiProviderStatus getAiProviderStatus() {
        return new AiProviderStatus(aiOrchestrator.getConfiguredProvider(), aiOrchestrator.isGeminiConfigured());
    }

    /**
     * Cambia dinámicamente el proveedor de IA activo y persiste la elección en {@code system_settings}.
     */
    @Transactional
    public AiProviderStatus updateAiProvider(String provider, String actingAdminEmail) {
        String normalized = provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
        if (!"mock".equals(normalized) && !"gemini".equals(normalized)) {
            throw new ValidationException("Proveedor de IA no válido: usa 'mock' o 'gemini'.");
        }
        if ("gemini".equals(normalized) && !aiOrchestrator.isGeminiConfigured()) {
            throw new ValidationException(
                    "No se puede activar Gemini porque la variable GEMINI_API_KEY no está configurada.",
                    "Configura GEMINI_API_KEY en tu archivo .env o en las variables de Render y reinicia.");
        }

        aiOrchestrator.setConfiguredProvider(normalized);

        if (systemSettingJpaRepository != null) {
            Long adminId = authService.findByEmail(actingAdminEmail).map(User::getId).orElse(null);
            SystemSetting setting = systemSettingJpaRepository.findById(SETTING_AI_PROVIDER)
                    .orElseGet(() -> new SystemSetting(SETTING_AI_PROVIDER, normalized, adminId));
            setting.updateValue(normalized, adminId);
            systemSettingJpaRepository.save(setting);
        }
        return getAiProviderStatus();
    }

    private String normalizeCode(String storeCode) {
        if (storeCode == null || storeCode.isBlank()) {
            throw new ValidationException("El código de la tienda es obligatorio.");
        }
        return storeCode.trim().toUpperCase(Locale.ROOT);
    }
}
