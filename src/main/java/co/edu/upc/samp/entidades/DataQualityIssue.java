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

/**
 * Incidencia de calidad detectada durante la validación de ofertas ({@code data_quality_issues}).
 */
@Entity
@Table(name = "data_quality_issues")
public class DataQualityIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ConnectorExecution execution;

    @Column(name = "store_product_id")
    private Long storeProductId;

    @Column(nullable = false, length = 80)
    private String field;

    @Column(name = "issue_type", nullable = false, length = 20)
    private String issueType;

    @Column(nullable = false)
    private boolean resolved = false;

    protected DataQualityIssue() {
    }

    public DataQualityIssue(ConnectorExecution execution, Long storeProductId, String field, String issueType) {
        this.execution = execution;
        this.storeProductId = storeProductId;
        this.field = field;
        this.issueType = issueType;
        this.resolved = false;
    }

    public Long getId() {
        return id;
    }

    public Long getStoreProductId() {
        return storeProductId;
    }

    public String getField() {
        return field;
    }

    public String getIssueType() {
        return issueType;
    }

    public boolean isResolved() {
        return resolved;
    }
}
