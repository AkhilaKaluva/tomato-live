package com.tomato.tomato_live.rider.repository;

import com.tomato.tomato_live.rider.entity.RiderOffer;
import com.tomato.tomato_live.rider.entity.RiderOfferStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiderOfferRepository
        extends JpaRepository<RiderOffer, UUID> {

    Optional<RiderOffer> findByIdAndRiderId(
            UUID id,
            UUID riderId
    );

    List<RiderOffer> findByOrderIdAndStatus(
            UUID orderId,
            RiderOfferStatus status
    );

    List<RiderOffer> findByRiderIdAndStatus(
            UUID riderId,
            RiderOfferStatus status
    );

    long countByRiderIdAndStatusIn(
            UUID riderId,
            List<RiderOfferStatus> statuses
    );

    boolean existsByOrderIdAndRiderId(
            UUID orderId,
            UUID riderId
    );
    List<RiderOffer> findByStatusAndExpiresAtBefore(
            RiderOfferStatus status,
            Instant time
    );
    Optional<RiderOffer> findByOrderIdAndRiderId(UUID orderId, UUID riderId);
}