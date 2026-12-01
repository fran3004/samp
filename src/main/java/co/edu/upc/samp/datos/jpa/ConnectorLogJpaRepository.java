package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.ConnectorLog;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio Spring Data JPA para la tabla {@code connector_logs}.
 */
public interface ConnectorLogJpaRepository extends JpaRepository<ConnectorLog, Long> {
}
