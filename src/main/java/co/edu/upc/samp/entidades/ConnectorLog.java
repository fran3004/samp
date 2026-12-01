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

import java.time.Instant;

/**
 * Entrada de bitácora detallada asociada a una ejecución de conector ({@code connector_logs}).
 */
@Entity
@Table(name = "connector_logs")
public class ConnectorLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ConnectorExecution execution;

    @Column(nullable = false, length = 15)
    private String level;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(name = "logged_at", nullable = false)
    private Instant loggedAt = Instant.now();

    protected ConnectorLog() {
    }

    public ConnectorLog(ConnectorExecution execution, String level, String message) {
        this.execution = execution;
        this.level = level == null ? "INFO" : level.trim().toUpperCase();
        this.message = message;
        this.loggedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getLevel() {
        return level;
    }

    public String getMessage() {
        return message;
    }

    public Instant getLoggedAt() {
        return loggedAt;
    }
}
