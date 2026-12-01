package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.Favorite;
import co.edu.upc.samp.entidades.FavoriteId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repositorio Spring Data JPA para la tabla {@code favorites}.
 */
public interface FavoriteJpaRepository extends JpaRepository<Favorite, FavoriteId> {

    List<Favorite> findByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByUserIdAndProductId(Long userId, Long productId);

    void deleteByUserIdAndProductId(Long userId, Long productId);
}
