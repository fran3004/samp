package co.edu.upc.samp.presentacion.scraper;

import co.edu.upc.samp.servicios.ingesta.ScrapeOrchestrator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ejecutor de ingesta programada para el perfil {@code scraper} ({@code --spring.profiles.active=scraper}).
 *
 * <p>Invocado desde GitHub Actions cada 6 horas sin levantar servidor web. Ejecuta el pipeline
 * completo a través de {@link ScrapeOrchestrator}: selección automática de conectores, validación
 * de calidad, normalización append-only en {@code offers}, {@code price_history} y auditoría en
 * {@code connector_executions}.
 */
@Component
@Profile("scraper")
public class ScrapeRunner implements CommandLineRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ScrapeRunner.class);
    private static final List<String> TRACKED_QUERIES = List.of(
            "Sony WH-1000XM5", "Logitech G502", "Freidora Ninja", "Hub USB-C", "3017620422003"
    );

    private final ScrapeOrchestrator scrapeOrchestrator;

    /**
     * Inicializa el runner programado con el orquestador de ingesta.
     *
     * @param scrapeOrchestrator orquestador central de ingesta y persistencia
     */
    public ScrapeRunner(ScrapeOrchestrator scrapeOrchestrator) {
        this.scrapeOrchestrator = scrapeOrchestrator;
    }

    @Override
    public void run(String... args) {
        String runner = System.getenv("GITHUB_ACTIONS") != null ? "ACTIONS" : "LOCAL";
        LOG.info("Iniciando ejecución programada de ingesta SAMP (runner={})...", runner);
        List<ScrapeOrchestrator.ExecutionSummary> results =
                scrapeOrchestrator.runAll(TRACKED_QUERIES, "SCHEDULED", runner);
        for (var summary : results) {
            LOG.info("  [{}] {} | {} | {} ofertas ({} nuevas, {} actualizadas, completitud {}%) | {}",
                    summary.storeCode(), summary.connectorType(), summary.status(),
                    summary.itemsFetched(), summary.itemsCreated(), summary.itemsUpdated(),
                    summary.completenessPct(), summary.note());
        }
        LOG.info("Ejecución programada finalizada correctamente ({} tiendas procesadas).", results.size());
    }
}
