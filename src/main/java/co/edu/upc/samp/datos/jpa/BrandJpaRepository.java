package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.Brand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repositorio Spring Data JPA para la tabla {@code brands}.
 */
public interface BrandJpaRepository extends JpaRepository<Brand, Long> {

    Optional<Brand> findByNameIgnoreCase(String name);
}
