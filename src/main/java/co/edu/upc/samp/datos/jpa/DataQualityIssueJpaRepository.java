package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.DataQualityIssue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Repositorio Spring Data JPA para la tabla {@code data_quality_issues}.
 */
public interface DataQualityIssueJpaRepository extends JpaRepository<DataQualityIssue, Long> {

    List<DataQualityIssue> findTop25ByResolvedFalseOrderByIdDesc();
}
