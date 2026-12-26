package com.tomato.tomato_live.rider.service;

import com.tomato.tomato_live.rider.dto.NearbyRiderResponse;
import com.tomato.tomato_live.rider.dto.RiderLocationRequest;
import com.tomato.tomato_live.rider.entity.Rider;
import com.tomato.tomato_live.rider.repository.RiderRepository;
import com.tomato.tomato_live.order.service.DispatchQueueService;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class RiderLocationService {

    private static final String RIDER_LOCATION_KEY = "riders:locations";

    private final StringRedisTemplate redisTemplate;
    private final RiderRepository riderRepository;
    private final DispatchQueueService dispatchQueueService;
    public RiderLocationService(
            StringRedisTemplate redisTemplate,
            RiderRepository riderRepository,
            DispatchQueueService dispatchQueueService
    ) {
        this.redisTemplate = redisTemplate;
        this.riderRepository = riderRepository;
        this.dispatchQueueService = dispatchQueueService;
    }

    public void updateLocation(
            UUID riderId,
            RiderLocationRequest request
    ) {
        redisTemplate.opsForGeo().add(
                RIDER_LOCATION_KEY,
                new Point(
                        request.longitude(),
                        request.latitude()
                ),
                riderId.toString()
        );

        // Retry orders waiting for an eligible rider.
        dispatchQueueService.requeueWaitingOrders();
    }

    public Point getLocation(UUID riderId) {

        var locations = redisTemplate.opsForGeo().position(
                RIDER_LOCATION_KEY,
                riderId.toString()
        );

        if (locations == null || locations.isEmpty()) {
            return null;
        }

        return locations.getFirst();
    }

    public List<NearbyRiderResponse> findNearbyRiders(
            double latitude,
            double longitude,
            double radiusKm
    ) {

        Point center = new Point(longitude, latitude);

        Distance radius = new Distance(
                radiusKm,
                Metrics.KILOMETERS
        );

        var args = RedisGeoCommands.GeoRadiusCommandArgs
                .newGeoRadiusArgs()
                .includeDistance()
                .includeCoordinates()
                .sortAscending();

        var results = redisTemplate.opsForGeo().search(
                RIDER_LOCATION_KEY,
                GeoReference.fromCoordinate(center),
                radius,
                args
        );

        if (results == null) {
            return List.of();
        }

        return results.getContent().stream()
                .map(result -> {
                    UUID riderId = UUID.fromString(
                            result.getContent().getName()
                    );

                    Rider rider = riderRepository.findById(riderId)
                            .orElse(null);

                    if (rider == null || !rider.isActive()) {
                        return null;
                    }

                    Point point = result.getContent().getPoint();

                    return new NearbyRiderResponse(
                            riderId,
                            result.getDistance().getValue(),
                            point.getY(),
                            point.getX()
                    );
                })
                .filter(result -> result != null)
                .sorted(Comparator.comparingDouble(
                        NearbyRiderResponse::distanceKm
                ))
                .toList();
    }
}