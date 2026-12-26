package com.tomato.tomato_live.order.service;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.OrderStatus;
import com.tomato.tomato_live.order.repository.OrderRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.tomato.tomato_live.restaurant.entity.Restaurant;
import com.tomato.tomato_live.restaurant.repository.RestaurantRepository;
import jakarta.annotation.PostConstruct;
import com.tomato.tomato_live.rider.dto.NearbyRiderResponse;
import com.tomato.tomato_live.rider.entity.Rider;
import com.tomato.tomato_live.rider.entity.RiderOffer;
import com.tomato.tomato_live.rider.entity.RiderOfferStatus;
import com.tomato.tomato_live.rider.repository.RiderOfferRepository;
import com.tomato.tomato_live.rider.repository.RiderRepository;
import com.tomato.tomato_live.rider.service.RiderLocationService;
import java.util.ArrayList;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class DispatchWorker {

    private static final double SEARCH_RADIUS_KM = 5.0;
    private static final long OFFER_EXPIRY_SECONDS = 30;

    private static final List<OrderStatus> ACTIVE_ORDER_STATUSES =
            List.of(
                    OrderStatus.ACCEPTED,
                    OrderStatus.READY,
                    OrderStatus.PICKED_UP
            );

    private final DispatchQueueService dispatchQueueService;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository riderOfferRepository;
    private final RiderLocationService riderLocationService;
    @PostConstruct
    public void recoverPendingDispatches() {
        dispatchQueueService.recoverProcessingOrders();
    }
    public DispatchWorker(
            DispatchQueueService dispatchQueueService,
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository,
            RiderRepository riderRepository,
            RiderOfferRepository riderOfferRepository,
            RiderLocationService riderLocationService
    ) {
        this.dispatchQueueService = dispatchQueueService;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.riderOfferRepository = riderOfferRepository;
        this.riderLocationService = riderLocationService;
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void processDispatchQueue() {

        String orderId = dispatchQueueService.dequeue();

        if (orderId == null) {
            return;
        }

        UUID parsedOrderId;

        try {
            parsedOrderId = UUID.fromString(orderId);
        } catch (IllegalArgumentException exception) {
            System.err.println("Invalid order ID in dispatch queue: " + orderId);
            dispatchQueueService.acknowledge(orderId);
            return;
        }

        try {
            dispatchOrder(parsedOrderId);
            acknowledgeAfterCommit(orderId);

        } catch (Exception exception) {

            TransactionAspectSupport.currentTransactionStatus()
                    .setRollbackOnly();

            System.err.println(
                    "Dispatch failed for order: " + orderId
                            + " | " + exception.getMessage()
            );

            dispatchQueueService.retry(orderId);
        }
    }
    private void acknowledgeAfterCommit(String orderId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {
                        dispatchQueueService.acknowledge(orderId);
                    }

                    @Override
                    public void afterCompletion(int status) {
                        if (status != TransactionSynchronization.STATUS_COMMITTED) {
                            dispatchQueueService.retry(orderId);
                        }
                    }
                }
        );
    }
    private void dispatchOrder(UUID orderId) {

        Order order = orderRepository.findById(orderId)
                .orElse(null);

        if (order == null) {
            return;
        }

        if (order.getStatus() != OrderStatus.ACCEPTED
                && order.getStatus() != OrderStatus.READY) {
            return;
        }
        if (order.getAssignedRiderId() != null) {
            return;
        }

        // Don't send another offer while one is pending.
        if (!riderOfferRepository.findByOrderIdAndStatus(
                orderId,
                RiderOfferStatus.PENDING
        ).isEmpty()) {
            return;
        }

        Restaurant restaurant = restaurantRepository
                .findByIdAndActiveTrue(order.getRestaurantId())
                .orElse(null);

        if (restaurant == null
                || restaurant.getLatitude() == null
                || restaurant.getLongitude() == null) {
            System.err.println(
                    "Restaurant location missing for order: " + orderId
            );

            return;
        }

        List<NearbyRiderResponse> nearbyRiders =
                riderLocationService.findNearbyRiders(
                        restaurant.getLatitude(),
                        restaurant.getLongitude(),
                        SEARCH_RADIUS_KM
                );

        for (NearbyRiderResponse nearby : nearbyRiders) {

            UUID riderId = nearby.riderId();

            RiderOffer existingOffer = riderOfferRepository
                    .findByOrderIdAndRiderId(orderId, riderId)
                    .orElse(null);

            if (existingOffer != null) {
                if (existingOffer.getStatus() == RiderOfferStatus.PENDING
                        || existingOffer.getStatus() == RiderOfferStatus.ACCEPTED) {
                    continue;
                }
            }

            Rider rider = riderRepository.findById(riderId)
                    .orElse(null);

            if (rider == null || !rider.isActive()) {
                continue;
            }

            long assignedOrders =
                    orderRepository.countByAssignedRiderIdAndStatusIn(
                            riderId,
                            ACTIVE_ORDER_STATUSES
                    );

            long pendingOffers =
                    riderOfferRepository.countByRiderIdAndStatusIn(
                            riderId,
                            List.of(RiderOfferStatus.PENDING)
                    );

            if (assignedOrders + pendingOffers >= rider.getCapacity()) {
                continue;
            }

            RiderOffer offer;

            if (existingOffer != null) {
                // Reuse previously rejected or expired offer.
                offer = existingOffer;
            } else {
                offer = new RiderOffer();
                offer.setOrderId(orderId);
                offer.setRiderId(riderId);
            }

            offer.setStatus(RiderOfferStatus.PENDING);
            offer.setExpiresAt(
                    Instant.now().plusSeconds(OFFER_EXPIRY_SECONDS)
            );
            offer.setRespondedAt(null);

            riderOfferRepository.save(offer);
            dispatchQueueService.removeWaitingForRider(orderId);

            System.out.println(
                    "Dispatch offer created. Order: "
                            + orderId
                            + ", Rider: "
                            + riderId
            );

            // One rider receives the offer at a time.
            return;
        }

        // No eligible rider found.
// The next retry will be triggered by a new dispatch event
// or an expired/rejected rider offer.
        System.out.println(
                "No eligible rider currently available for order: " + orderId
        );

        dispatchQueueService.markWaitingForRider(orderId);
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void expireOffers() {

        List<RiderOffer> expiredOffers =
                riderOfferRepository.findByStatusAndExpiresAtBefore(
                        RiderOfferStatus.PENDING,
                        Instant.now()
                );

        List<UUID> ordersToRedispatch = new java.util.ArrayList<>();

        for (RiderOffer offer : expiredOffers) {

            offer.setStatus(RiderOfferStatus.EXPIRED);
            offer.setRespondedAt(Instant.now());

            riderOfferRepository.save(offer);

            ordersToRedispatch.add(offer.getOrderId());
        }

        if (!ordersToRedispatch.isEmpty()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {

                            ordersToRedispatch.forEach(
                                    dispatchQueueService::enqueue
                            );
                        }
                    }
            );
        }
    }
}