package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.ConnectorExecution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repositorio Spring Data JPA para la tabla {@code connector_executions}.
 */
public interface ConnectorExecutionJpaRepository extends JpaRepository<ConnectorExecution, Long> {

    List<ConnectorExecution> findTop20ByOrderByStartedAtDesc();
}
