package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.Offer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio Spring Data JPA para la tabla {@code offers}.
 */
public interface OfferJpaRepository extends JpaRepository<Offer, Long> {

    List<Offer> findByStoreProductProductIdAndCurrentTrueOrderByFinalPriceRefAsc(Long productId);

    List<Offer> findByCurrentTrueOrderByFinalPriceRefAsc();

    @Query("""
            SELECT DISTINCT o FROM Offer o
            JOIN FETCH o.storeProduct sp
            JOIN FETCH sp.store st
            LEFT JOIN FETCH sp.product p
            LEFT JOIN FETCH p.brand b
            LEFT JOIN FETCH p.category c
            WHERE o.current = true AND sp.active = true
            ORDER BY o.finalPriceRef ASC
            """)
    List<Offer> findAllCurrentWithDetailsOrderByFinalPriceRefAsc();

    Optional<Offer> findFirstByStoreProductIdAndCurrentTrue(Long storeProductId);
}
