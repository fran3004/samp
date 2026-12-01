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
 * URL de imagen verificada asociada directamente a una publicación de tienda ({@code store_product_images}).
 * SAMP almacena únicamente la URL remota, nunca copias binarias locales.
 */
@Entity
@Table(name = "store_product_images")
public class StoreProductImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_product_id", nullable = false)
    private StoreProduct storeProduct;

    @Column(nullable = false, length = 1000)
    private String url;

    @Column(nullable = false)
    private int position = 0;

    @Column(nullable = false, length = 60)
    private String source = "CONNECTOR";

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt = Instant.now();

    protected StoreProductImage() {
    }

    public StoreProductImage(StoreProduct storeProduct, String url, int position, String source) {
        this.storeProduct = storeProduct;
        this.url = url.trim();
        this.position = Math.max(0, position);
        this.source = (source == null || source.isBlank()) ? "CONNECTOR" : source.trim();
        this.checkedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public StoreProduct getStoreProduct() {
        return storeProduct;
    }

    public String getUrl() {
        return url;
    }

    public int getPosition() {
        return position;
    }

    public String getSource() {
        return source;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }
}
