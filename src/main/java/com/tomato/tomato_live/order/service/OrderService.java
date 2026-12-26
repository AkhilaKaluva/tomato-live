
package com.tomato.tomato_live.order.service;
import com.tomato.tomato_live.order.dto.OrderResponse;
import com.tomato.tomato_live.order.dto.CreateOrderRequest;
import com.tomato.tomato_live.order.dto.UpdateOrderStatusRequest;
import com.tomato.tomato_live.order.entity.Order;
import com.tomato.tomato_live.order.entity.OrderStatus;
import com.tomato.tomato_live.order.entity.PaymentStatus;
import com.tomato.tomato_live.order.repository.OrderRepository;
import com.tomato.tomato_live.restaurant.entity.Restaurant;
import com.tomato.tomato_live.restaurant.repository.RestaurantRepository;
import com.tomato.tomato_live.user.entity.AppUser;
import com.tomato.tomato_live.user.entity.UserRole;
import com.tomato.tomato_live.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import com.tomato.tomato_live.rider.service.RiderService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.tomato.tomato_live.order.event.OrderCreatedEvent;
import org.springframework.context.ApplicationEventPublisher;
import java.util.Objects;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final RiderService riderService;
    public OrderService(
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository,
            UserRepository userRepository,
            ApplicationEventPublisher eventPublisher,
            RiderService riderService
    ) {
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.riderService = riderService;
    }
    @Transactional
    public OrderResponse createOrder(
            String email,
            String idempotencyKey,
            CreateOrderRequest request
    ) {
        AppUser customer = getUser(email);

        if (customer.getRole() != UserRole.CUSTOMER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only customers can create orders"
            );
        }

        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.length() > 128) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid Idempotency-Key header is required"
            );
        }

        String key = idempotencyKey.trim();

        var existing = orderRepository
                .findByCustomerIdAndIdempotencyKey(customer.getId(), key);

        if (existing.isPresent()) {
            Order order = existing.get();

            if (!sameRequest(order, request)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key was already used with different order details"
                );
            }

            return toResponse(order);
        }

        Restaurant restaurant = restaurantRepository
                .findByIdAndActiveTrue(request.restaurantId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Restaurant not found or inactive"
                ));

        Order order = new Order();
        order.setCustomerId(customer.getId());
        order.setRestaurantId(restaurant.getId());
        order.setTotal(request.total());
        order.setDeliveryAddress(request.deliveryAddress());
        order.setDeliveryLatitude(request.deliveryLatitude());
        order.setDeliveryLongitude(request.deliveryLongitude());
        order.setIdempotencyKey(key);
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentStatus(PaymentStatus.PENDING);



        Order savedOrder = orderRepository.save(order);
        return toResponse(savedOrder);


    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(String email, UUID orderId) {
        AppUser user = getUser(email);

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"
                ));

        boolean isCustomer = order.getCustomerId().equals(user.getId());

        boolean isRestaurantOwner = restaurantRepository
                .findById(order.getRestaurantId())
                .map(r -> r.getOwnerUserId().equals(user.getId()))
                .orElse(false);

        boolean isAdmin = user.getRole() == UserRole.ADMIN;

        if (!isCustomer && !isRestaurantOwner && !isAdmin) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot access this order"
            );
        }

        return toResponse(order);
    }

    @Transactional
    public OrderResponse updateOrderStatus(
            String email,
            UUID orderId,
            UpdateOrderStatusRequest request
    ) {
        AppUser user = getUser(email);

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"
                ));

        OrderStatus nextStatus = request.status();

        boolean isCustomer = order.getCustomerId().equals(user.getId());

        boolean isRestaurantOwner = restaurantRepository
                .findById(order.getRestaurantId())
                .map(r -> r.getOwnerUserId().equals(user.getId()))
                .orElse(false);

        boolean allowed = false;

        if (user.getRole() == UserRole.CUSTOMER && isCustomer) {
            allowed = nextStatus == OrderStatus.CANCELLED
                    && order.getStatus() == OrderStatus.PLACED;
        }

        if (user.getRole() == UserRole.RESTAURANT_OWNER && isRestaurantOwner) {
            allowed = (nextStatus == OrderStatus.ACCEPTED
                    && order.getStatus() == OrderStatus.PLACED
                    && order.getPaymentStatus() == PaymentStatus.PAID)
                    || (nextStatus == OrderStatus.READY
                    && order.getStatus() == OrderStatus.ACCEPTED);
        }
        if (user.getRole() == UserRole.RIDER) {

            UUID riderId = riderService.getActiveRiderId(email);

            boolean isAssignedRider =
                    riderId.equals(order.getAssignedRiderId());

            allowed = isAssignedRider
                    && (
                    (nextStatus == OrderStatus.PICKED_UP
                            && order.getStatus() == OrderStatus.READY)
                            ||
                            (nextStatus == OrderStatus.DELIVERED
                                    && order.getStatus() == OrderStatus.PICKED_UP)
            );
        }
        if (user.getRole() == UserRole.ADMIN) {
            allowed = isValidTransition(order.getStatus(), nextStatus);
        }

        if (!allowed) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not allowed to perform this status transition"
            );
        }

        if (!isValidTransition(order.getStatus(), nextStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid order status transition"
            );
        }

        order.setStatus(nextStatus);
        if (nextStatus == OrderStatus.ACCEPTED) {
            eventPublisher.publishEvent(
                    new OrderCreatedEvent(order.getId())
            );
        }

        return toResponse(orderRepository.save(order));
    }

    private boolean isValidTransition(
            OrderStatus current,
            OrderStatus next
    ) {
        return switch (current) {
            case PLACED ->
                    next == OrderStatus.ACCEPTED
                            || next == OrderStatus.CANCELLED;
            case ACCEPTED ->
                    next == OrderStatus.READY
                            || next == OrderStatus.CANCELLED;
            case READY -> next == OrderStatus.PICKED_UP;
            case PICKED_UP -> next == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }

    private boolean sameRequest(Order order, CreateOrderRequest request) {
        return order.getRestaurantId().equals(request.restaurantId())
                && order.getTotal().compareTo(request.total()) == 0
                && order.getDeliveryAddress().equals(request.deliveryAddress())
                && Objects.equals(order.getDeliveryLatitude(), request.deliveryLatitude())
                && Objects.equals(order.getDeliveryLongitude(), request.deliveryLongitude());
    }

    private AppUser getUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found"
                ));
    }

    private OrderResponse toResponse(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getRestaurantId(),
                order.getStatus().name(),
                order.getPaymentStatus().name(),
                order.getTotal(),
                order.getDeliveryAddress(),
                order.getCreatedAt()
        );
    }
}
