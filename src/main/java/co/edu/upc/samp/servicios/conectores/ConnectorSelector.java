package co.edu.upc.samp.servicios.conectores;

import co.edu.upc.samp.datos.jpa.StoreConnectorJpaRepository;
import co.edu.upc.samp.entidades.Store;
import co.edu.upc.samp.entidades.StoreConnectorConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Selector automático de conectores con respaldo y circuit breaker (RF-06 / RF-13).
 *
 * <p>Ordena los conectores configurados de una tienda usando {@link SelectionPolicy}
 * (prioridad ascendente y tasa de éxito descendente), omite conectores con circuito {@code OPEN}
 * y actualiza su salud tras cada intento.
 */
@Service
public class ConnectorSelector {

    private final SelectionPolicy selectionPolicy;
    private final Map<String, StoreConnector> connectorsByClassName;
    private final Map<String, ScrapingStoreConnector> scrapersByStoreCode;
    private final CatalogFallbackConnector fallbackConnector;
    private final StoreConnectorJpaRepository storeConnectorJpaRepository;

    @Autowired
    public ConnectorSelector(
            SelectionPolicy selectionPolicy,
            List<ScrapingStoreConnector> scrapingConnectors,
            CatalogFallbackConnector fallbackConnector,
            @Autowired(required = false) StoreConnectorJpaRepository storeConnectorJpaRepository
    ) {
        this.selectionPolicy = selectionPolicy;
        this.fallbackConnector = fallbackConnector;
        this.storeConnectorJpaRepository = storeConnectorJpaRepository;
        this.scrapersByStoreCode = scrapingConnectors.stream()
                .collect(Collectors.toMap(c -> c.storeCode().toUpperCase(), Function.identity(), (a, b) -> a));
        Map<String, StoreConnector> byName = scrapingConnectors.stream()
                .collect(Collectors.toMap(c -> c.getClass().getSimpleName(), Function.identity(), (a, b) -> a));
        byName.put(CatalogFallbackConnector.class.getSimpleName(), fallbackConnector);
        this.connectorsByClassName = byName;
    }

    /**
     * Par ordenado de configuración persistida y su implementación ejecutable de {@link StoreConnector}.
     */
    public record SelectedConnector(StoreConnectorConfig config, StoreConnector connector) {
    }

    /**
     * Devuelve los conectores disponibles para una tienda en orden de prioridad y tasa de éxito.
     */
    public List<SelectedConnector> orderedFor(Store store) {
        List<SelectedConnector> ordered = new ArrayList<>();
        if (storeConnectorJpaRepository != null && store != null && store.getId() != null) {
            List<StoreConnectorConfig> rawConfigs = storeConnectorJpaRepository
                    .findByStoreIdOrderByPriorityAsc(store.getId());
            List<StoreConnectorConfig> ranked = selectionPolicy.rank(rawConfigs);
            for (StoreConnectorConfig cfg : ranked) {
                StoreConnector impl = connectorsByClassName.get(cfg.getConnectorType());
                if (impl != null) {
                    ordered.add(new SelectedConnector(cfg, impl));
                }
            }
            if (!ordered.isEmpty()) {
                return ordered;
            }
        }

        // Modo sin BD o sin filas en store_connectors: prioridad 1 scraper, prioridad 2 fallback DEMO
        String code = store == null ? "" : store.getCode().toUpperCase();
        ScrapingStoreConnector scraper = scrapersByStoreCode.get(code);
        if (scraper != null) {
            ordered.add(new SelectedConnector(null, scraper));
        }
        ordered.add(new SelectedConnector(null, fallbackConnector));
        return ordered;
    }

    /**
     * Registra éxito en el conector (cierra el circuit breaker y mejora {@code success_rate}).
     */
    @Transactional
    public void recordSuccess(StoreConnectorConfig config) {
        if (config == null) {
            return;
        }
        config.recordSuccess();
        config.markRobotsChecked();
        if (storeConnectorJpaRepository != null && config.getId() != null) {
            storeConnectorJpaRepository.save(config);
        }
    }

    /**
     * Registra fallo en el conector (abre el circuit breaker tras 3 fallos consecutivos).
     */
    @Transactional
    public void recordFailure(StoreConnectorConfig config) {
        if (config == null) {
            return;
        }
        config.recordFailure();
        config.markRobotsChecked();
        if (storeConnectorJpaRepository != null && config.getId() != null) {
            storeConnectorJpaRepository.save(config);
        }
    }
}
