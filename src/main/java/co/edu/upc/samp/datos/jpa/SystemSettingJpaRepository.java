package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.SystemSetting;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio Spring Data JPA para la tabla {@code system_settings}.
 */
public interface SystemSettingJpaRepository extends JpaRepository<SystemSetting, String> {
}
