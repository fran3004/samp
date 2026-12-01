package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.UserPreference;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio Spring Data JPA para la tabla {@code user_preferences}.
 */
public interface UserPreferenceJpaRepository extends JpaRepository<UserPreference, Long> {
}
