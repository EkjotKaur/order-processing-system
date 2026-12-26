package com.ekjot.orderprocessing.repository;

import com.ekjot.orderprocessing.entity.Inventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    public Optional<Inventory> findByProductId(Long productId);

    // Checks and takes the stock in one statement, so competing requests queue on the row instead of failing.
    // Returns 0 when there is not enough stock (or no such product). The version is bumped by hand so that
    // @Version still protects the other updates to this row.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Inventory i set i.availableQuantity = i.availableQuantity - :quantity, " +
            "i.reservedQuantity = i.reservedQuantity + :quantity, i.version = i.version + 1, i.updatedAt = :now " +
            "where i.product.id = :productId and i.availableQuantity >= :quantity")
    int reserve(@Param("productId") Long productId, @Param("quantity") Integer quantity, @Param("now") LocalDateTime now);
}
