package com.tomato.tomato_live.order.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateOrderRequest(

        @NotNull(message = "Restaurant ID is required")
        UUID restaurantId,

        @NotNull(message = "Order total is required")
        @DecimalMin(value = "0.00", message = "Total cannot be negative")
        @Digits(integer = 10, fraction = 2)
        BigDecimal total,

        @NotBlank(message = "Delivery address is required")
        @Size(max = 500)
        String deliveryAddress,

        @DecimalMin("-90.0")
        @DecimalMax("90.0")
        Double deliveryLatitude,

        @DecimalMin("-180.0")
        @DecimalMax("180.0")
        Double deliveryLongitude
) {}