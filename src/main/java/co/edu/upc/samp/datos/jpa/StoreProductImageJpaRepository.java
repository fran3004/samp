package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.StoreProductImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * Repositorio Spring Data JPA para la tabla {@code store_product_images}.
 */
public interface StoreProductImageJpaRepository extends JpaRepository<StoreProductImage, Long> {

    List<StoreProductImage> findByStoreProductIdOrderByPositionAsc(Long storeProductId);

    List<StoreProductImage> findByStoreProductIdInOrderByStoreProductIdAscPositionAsc(Collection<Long> storeProductIds);

    boolean existsByStoreProductIdAndUrl(Long storeProductId, String url);
}
