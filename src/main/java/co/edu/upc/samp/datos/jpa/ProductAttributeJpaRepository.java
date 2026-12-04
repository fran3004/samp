package co.edu.upc.samp.datos.jpa;

import co.edu.upc.samp.entidades.ProductAttribute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio Spring Data JPA para atributos técnicos de productos ({@code product_attributes}).
 */
public interface ProductAttributeJpaRepository extends JpaRepository<ProductAttribute, Long> {

    @Query("SELECT pa FROM ProductAttribute pa JOIN FETCH pa.product p WHERE p.id IN :productIds")
    List<ProductAttribute> findByProductIdInWithProduct(@Param("productIds") Collection<Long> productIds);

    Optional<ProductAttribute> findByProductIdAndNameIgnoreCase(Long productId, String name);
}
