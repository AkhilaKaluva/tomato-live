package com.tomato.tomato_live.order.repository;

import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByCustomerIdAndIdempotencyKey(
            UUID customerId,
            String idempotencyKey
    );
    long countByAssignedRiderIdAndStatusIn(
            UUID assignedRiderId,
            List<OrderStatus> statuses
    );
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :orderId")
    Optional<Order> findByIdForUpdate(@Param("orderId") UUID orderId);
    Optional<Order> findByIdAndCustomerId(UUID id, UUID customerId);

    List<Order> findByRestaurantIdAndStatus(
            UUID restaurantId,
            com.tomato.tomato_live.order.entity.OrderStatus status
    );
}