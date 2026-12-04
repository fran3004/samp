package co.edu.upc.samp.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Preferencias de visualización (moneda e idioma) de un usuario registrado (RF-16).
 */
@Entity
@Table(name = "user_preferences")
public class UserPreference {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "COP";

    @Column(nullable = false, length = 10)
    private String locale = "es-CO";

    @Column(name = "show_demo", nullable = false)
    private boolean showDemo = true;

    protected UserPreference() {
    }

    /**
     * Crea las preferencias iniciales para un usuario.
     *
     * @param userId       identificador del usuario
     * @param currencyCode código ISO de moneda ({@code COP} o {@code USD})
     * @param locale       código de idioma ({@code es-CO} o {@code en-US})
     */
    public UserPreference(Long userId, String currencyCode, String locale) {
        this.userId = userId;
        this.currencyCode = (currencyCode == null || currencyCode.isBlank()) ? "COP" : currencyCode.trim().toUpperCase();
        this.locale = (locale == null || locale.isBlank()) ? "es-CO" : locale.trim();
    }

    public Long getUserId() {
        return userId;
    }

    public String getCurrencyCode() {
        return currencyCode == null ? "COP" : currencyCode.trim();
    }

    public void setCurrencyCode(String currencyCode) {
        if (currencyCode != null && !currencyCode.isBlank()) {
            this.currencyCode = currencyCode.trim().toUpperCase();
        }
    }

    public String getLocale() {
        return locale == null ? "es-CO" : locale.trim();
    }

    public void setLocale(String locale) {
        if (locale != null && !locale.isBlank()) {
            this.locale = locale.trim();
        }
    }

    public boolean isShowDemo() {
        return showDemo;
    }

    public void setShowDemo(boolean showDemo) {
        this.showDemo = showDemo;
    }
}
