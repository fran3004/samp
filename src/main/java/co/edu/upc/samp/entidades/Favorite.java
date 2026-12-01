package co.edu.upc.samp.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Producto marcado como favorito por un usuario registrado (RF-14).
 */
@Entity
@Table(name = "favorites")
public class Favorite {

    @EmbeddedId
    private FavoriteId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("userId")
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.EAGER)
    @MapsId("productId")
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Favorite() {
    }

    /**
     * Crea una relación de favorito entre un usuario y un producto canónico.
     *
     * @param user    usuario propietario
     * @param product producto marcado como favorito
     */
    public Favorite(User user, Product product) {
        this.user = user;
        this.product = product;
        this.id = new FavoriteId(user.getId(), product.getId());
        this.createdAt = Instant.now();
    }

    public FavoriteId getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Product getProduct() {
        return product;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
