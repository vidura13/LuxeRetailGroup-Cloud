package com.luxeretail.inventory.repository;

import com.luxeretail.inventory.entity.Product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    List<Product> findAllByActiveTrueOrderByIdAsc();

    Optional<Product> findByIdAndActiveTrue(Long id);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE Product p
        SET p.stockQuantity = p.stockQuantity - :quantity,
            p.updatedAt = :updatedAt
        WHERE p.id = :productId
          AND p.active = true
          AND p.stockQuantity >= :quantity
        """)
    int reserveStock(
        @Param("productId") Long productId,
        @Param("quantity") Integer quantity,
        @Param("updatedAt") Instant updatedAt
    );
}