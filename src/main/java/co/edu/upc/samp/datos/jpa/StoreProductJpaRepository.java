package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.StoreProduct;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio Spring Data JPA para la tabla {@code store_products}.
 */
public interface StoreProductJpaRepository extends JpaRepository<StoreProduct, Long> {

    Optional<StoreProduct> findByStoreIdAndExternalId(Long storeId, String externalId);

    List<StoreProduct> findByStoreIdAndActiveTrue(Long storeId);
}
