package com.tomato.tomato_live.restaurant.repository;

import com.tomato.tomato_live.restaurant.entity.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RestaurantRepository extends JpaRepository<Restaurant, UUID> {

    List<Restaurant> findByOwnerUserId(UUID ownerUserId);

    Optional<Restaurant> findByIdAndActiveTrue(UUID id);
}