package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.RawOfferRecord;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio Spring Data JPA para la tabla {@code raw_offers}.
 */
public interface RawOfferJpaRepository extends JpaRepository<RawOfferRecord, Long> {
}
