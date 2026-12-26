package com.tomato.tomato_live.rider.service;
import com.tomato.tomato_live.order.service.DispatchQueueService;
import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.OrderStatus;
import com.tomato.tomato_live.order.repository.OrderRepository;
import com.tomato.tomato_live.rider.dto.RiderOfferResponse;
import com.tomato.tomato_live.rider.entity.Rider;
import com.tomato.tomato_live.rider.entity.RiderOffer;
import com.tomato.tomato_live.rider.entity.RiderOfferStatus;
import com.tomato.tomato_live.rider.repository.RiderOfferRepository;
import com.tomato.tomato_live.rider.repository.RiderRepository;
import com.tomato.tomato_live.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class RiderOfferService {

    private final UserRepository userRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository offerRepository;
    private final OrderRepository orderRepository;
    private final DispatchQueueService dispatchQueueService;

    public RiderOfferService(
            UserRepository userRepository,
            RiderRepository riderRepository,
            RiderOfferRepository offerRepository,
            OrderRepository orderRepository,
            DispatchQueueService dispatchQueueService
    ) {
        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.orderRepository = orderRepository;
        this.dispatchQueueService = dispatchQueueService;
    }

    private Rider getAuthenticatedRider(String email) {

        var user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "User not found"
                ));

        if (!user.isActive() || !user.getRole().name().equals("RIDER")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Rider access required"
            );
        }

        Rider rider = riderRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Rider profile not found"
                ));

        if (!rider.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Rider account is inactive"
            );
        }

        return rider;
    }

    @Transactional(readOnly = true)
    public List<RiderOfferResponse> getPendingOffers(String email) {

        Rider rider = getAuthenticatedRider(email);
        Instant now = Instant.now();

        return offerRepository.findByRiderIdAndStatus(
                        rider.getId(), RiderOfferStatus.PENDING
                )
                .stream()
                .filter(offer -> offer.getExpiresAt().isAfter(now))
                .map(this::toResponse)
                .toList();
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public RiderOfferResponse acceptOffer(String email, UUID offerId) {

        Rider rider = getAuthenticatedRider(email);

        RiderOffer offer = offerRepository.findByIdAndRiderId(
                        offerId, rider.getId()
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Offer not found"
                ));

        if (offer.getStatus() != RiderOfferStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Offer is no longer pending"
            );
        }

        Instant now = Instant.now();

        if (!offer.getExpiresAt().isAfter(now)) {
            offer.setStatus(RiderOfferStatus.EXPIRED);
            offer.setRespondedAt(now);
            offerRepository.save(offer);

            throw new ResponseStatusException(
                    HttpStatus.GONE, "Offer has expired"
            );
        }

        Order order = orderRepository.findByIdForUpdate(offer.getOrderId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Order not found"));

        if (order.getAssignedRiderId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Order already has a rider"
            );
        }

        if (order.getStatus() != OrderStatus.ACCEPTED
                && order.getStatus() != OrderStatus.READY) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Order is not available for assignment"
            );
        }
        Rider lockedRider = riderRepository.findByIdForUpdate(rider.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Rider not found"));

        if (!lockedRider.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Rider is inactive");
        }
        long activeOrders = orderRepository.countByAssignedRiderIdAndStatusIn(
                lockedRider.getId(),
                List.of(
                        OrderStatus.ACCEPTED,
                        OrderStatus.READY,
                        OrderStatus.PICKED_UP
                )
        );

        if (activeOrders >= lockedRider.getCapacity()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Rider capacity reached");
        }

        offer.setStatus(RiderOfferStatus.ACCEPTED);
        offer.setRespondedAt(now);

        order.setAssignedRiderId(rider.getId());

        offerRepository.save(offer);
        orderRepository.save(order);

        // Close all other pending offers for this order.
        List<RiderOffer> otherOffers = offerRepository.findByOrderIdAndStatus(
                order.getId(), RiderOfferStatus.PENDING
        );

        for (RiderOffer other : otherOffers) {
            if (!other.getId().equals(offerId)) {
                other.setStatus(RiderOfferStatus.EXPIRED);
                other.setRespondedAt(now);
                offerRepository.save(other);
            }
        }

        return toResponse(offer);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public RiderOfferResponse rejectOffer(String email, UUID offerId) {

        Rider rider = getAuthenticatedRider(email);

        RiderOffer offer = offerRepository.findByIdAndRiderId(
                        offerId, rider.getId()
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Offer not found"
                ));

        if (offer.getStatus() != RiderOfferStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Offer is no longer pending"
            );
        }

        Instant now = Instant.now();

        if (!offer.getExpiresAt().isAfter(now)) {
            offer.setStatus(RiderOfferStatus.EXPIRED);
            offer.setRespondedAt(now);
            offerRepository.save(offer);

            throw new ResponseStatusException(
                    HttpStatus.GONE, "Offer has expired"
            );
        }

        offer.setStatus(RiderOfferStatus.REJECTED);
        offer.setRespondedAt(now);
        offerRepository.save(offer);

        dispatchQueueService.enqueue(offer.getOrderId());

        return toResponse(offer);
    }

    private RiderOfferResponse toResponse(RiderOffer offer) {
        return new RiderOfferResponse(
                offer.getId(),
                offer.getOrderId(),
                offer.getStatus(),
                offer.getExpiresAt(),
                offer.getCreatedAt()
        );
    }
}