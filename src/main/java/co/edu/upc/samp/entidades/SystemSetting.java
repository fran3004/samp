package co.edu.upc.samp.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Parámetro dinámico de configuración global del sistema (por ejemplo {@code samp.ai.provider}).
 */
@Entity
@Table(name = "system_settings")
public class SystemSetting {

    @Id
    @Column(name = "key", length = 120)
    private String key;

    @Column(name = "value", nullable = false, columnDefinition = "TEXT")
    private String value;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected SystemSetting() {
    }

    /**
     * Crea o actualiza un parámetro del sistema.
     *
     * @param key       clave de configuración
     * @param value     valor textual
     * @param updatedBy identificador del administrador que actualiza (opcional)
     */
    public SystemSetting(String key, String value, Long updatedBy) {
        this.key = key.trim();
        this.value = value;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    /**
     * Actualiza el valor registrando la marca de tiempo y el responsable.
     *
     * @param newValue  nuevo valor
     * @param updatedBy identificador del administrador
     */
    public void updateValue(String newValue, Long updatedBy) {
        this.value = newValue;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
