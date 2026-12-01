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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

/**
 * Registro crudo persistido de cada oferta recibida durante una ejecución ({@code raw_offers}).
 */
@Entity
@Table(name = "raw_offers")
public class RawOfferRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ConnectorExecution execution;

    @Column(name = "store_product_id")
    private Long storeProductId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payloadJson;

    @Column(name = "parse_status", nullable = false, length = 15)
    private String parseStatus = "OK";

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt = Instant.now();

    protected RawOfferRecord() {
    }

    public RawOfferRecord(
            ConnectorExecution execution,
            Long storeProductId,
            Map<String, Object> payloadJson,
            String parseStatus
    ) {
        this.execution = execution;
        this.storeProductId = storeProductId;
        this.payloadJson = payloadJson;
        this.parseStatus = parseStatus == null ? "OK" : parseStatus.trim().toUpperCase();
        this.fetchedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getStoreProductId() {
        return storeProductId;
    }

    public String getParseStatus() {
        return parseStatus;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }
}
