package co.edu.upc.samp.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Registro de una ejecución de conector de tienda con métricas de calidad y trazabilidad (RF-06 / RF-13).
 */
@Entity
@Table(name = "connector_executions")
public class ConnectorExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "connector_id", nullable = false)
    private StoreConnectorConfig connector;

    @Column(name = "search_id")
    private Long searchId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(nullable = false, length = 20)
    private String status = "RUNNING";

    @Column(name = "items_fetched", nullable = false)
    private int itemsFetched = 0;

    @Column(name = "error_count", nullable = false)
    private int errorCount = 0;

    @Column(nullable = false, length = 20)
    private String trigger = "MANUAL";

    @Column(nullable = false, length = 20)
    private String runner = "LOCAL";

    @Column(name = "items_created", nullable = false)
    private int itemsCreated = 0;

    @Column(name = "items_updated", nullable = false)
    private int itemsUpdated = 0;

    @Column(name = "items_skipped", nullable = false)
    private int itemsSkipped = 0;

    @Column(name = "completeness_pct", precision = 5, scale = 2)
    private BigDecimal completenessPct;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    protected ConnectorExecution() {
    }

    /**
     * Inicia una nueva ejecución de conector.
     *
     * @param connector conector ejecutado
     * @param trigger   disparador ({@code SCHEDULED}, {@code MANUAL} o {@code LIVE})
     * @param runner    entorno ejecutor ({@code ACTIONS}, {@code RENDER} o {@code LOCAL})
     */
    public ConnectorExecution(StoreConnectorConfig connector, String trigger, String runner) {
        this.connector = connector;
        this.trigger = trigger == null ? "MANUAL" : trigger.trim().toUpperCase();
        this.runner = runner == null ? "LOCAL" : runner.trim().toUpperCase();
        this.status = "RUNNING";
        this.startedAt = Instant.now();
    }

    /**
     * Cierra la ejecución con sus métricas consolidadas y estado final.
     */
    public void finish(
            String finalStatus,
            int fetched,
            int created,
            int updated,
            int skipped,
            int errors,
            BigDecimal completenessPct,
            String errorMessage
    ) {
        this.status = finalStatus;
        this.itemsFetched = fetched;
        this.itemsCreated = created;
        this.itemsUpdated = updated;
        this.itemsSkipped = skipped;
        this.errorCount = errors;
        this.completenessPct = completenessPct;
        this.errorMessage = errorMessage;
        this.finishedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public StoreConnectorConfig getConnector() {
        return connector;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public String getStatus() {
        return status;
    }

    public int getItemsFetched() {
        return itemsFetched;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public String getTrigger() {
        return trigger;
    }

    public String getRunner() {
        return runner;
    }

    public int getItemsCreated() {
        return itemsCreated;
    }

    public int getItemsUpdated() {
        return itemsUpdated;
    }

    public int getItemsSkipped() {
        return itemsSkipped;
    }

    public BigDecimal getCompletenessPct() {
        return completenessPct;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
