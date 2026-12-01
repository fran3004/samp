package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repositorio Spring Data JPA para la tabla {@code categories}.
 */
public interface CategoryJpaRepository extends JpaRepository<Category, Long> {

    Optional<Category> findFirstByNameIgnoreCase(String name);
}
