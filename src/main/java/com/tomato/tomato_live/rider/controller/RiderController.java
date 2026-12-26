
package com.tomato.tomato_live.rider.controller;

import com.tomato.tomato_live.rider.dto.NearbyRiderResponse;
import com.tomato.tomato_live.rider.dto.RiderLocationRequest;
import com.tomato.tomato_live.rider.dto.RiderOfferResponse;
import com.tomato.tomato_live.rider.entity.Rider;
import com.tomato.tomato_live.rider.service.RiderLocationService;
import com.tomato.tomato_live.rider.service.RiderOfferService;
import com.tomato.tomato_live.rider.service.RiderService;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.data.geo.Point;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/riders")
public class RiderController {

    private final RiderLocationService locationService;
    private final RiderService riderService;
    private final RiderOfferService riderOfferService;

    public RiderController(
            RiderLocationService locationService,
            RiderService riderService,
            RiderOfferService riderOfferService
    ) {
        this.locationService = locationService;
        this.riderService = riderService;
        this.riderOfferService = riderOfferService;
    }

    @PostMapping("/register/{userId}")
    public ResponseEntity<?> registerRider(@PathVariable UUID userId) {

        Rider rider = riderService.registerRider(userId);

        return ResponseEntity.ok(Map.of(
                "riderId", rider.getId(),
                "userId", rider.getUserId(),
                "capacity", rider.getCapacity(),
                "active", rider.isActive()
        ));
    }

    @PostMapping("/location")
    public ResponseEntity<?> updateLocation(
            Authentication authentication,
            @Valid @RequestBody RiderLocationRequest request
    ) {
        UUID riderId = riderService.getActiveRiderId(
                authentication.getName()
        );

        locationService.updateLocation(riderId, request);

        return ResponseEntity.ok(
                Map.of(
                        "message", "Location updated successfully",
                        "riderId", riderId
                )
        );
    }

    @GetMapping("/{riderId}/location")
    public ResponseEntity<?> getLocation(@PathVariable UUID riderId) {

        Point location = locationService.getLocation(riderId);

        if (location == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(Map.of(
                "riderId", riderId,
                "latitude", location.getY(),
                "longitude", location.getX()
        ));
    }

    @GetMapping("/nearby")
    public ResponseEntity<List<NearbyRiderResponse>> getNearbyRiders(
            @RequestParam double latitude,
            @RequestParam double longitude,
            @RequestParam(defaultValue = "5") double radiusKm
    ) {
        if (!Double.isFinite(latitude)
                || !Double.isFinite(longitude)
                || !Double.isFinite(radiusKm)
                || latitude < -85.05112878
                || latitude > 85.05112878
                || longitude < -180
                || longitude > 180
                || radiusKm <= 0
                || radiusKm > 50) {

            return ResponseEntity.badRequest().build();
        }

        return ResponseEntity.ok(
                locationService.findNearbyRiders(
                        latitude, longitude, radiusKm
                )
        );
    }

    // View pending rider offers
    @GetMapping("/offers")
    public ResponseEntity<List<RiderOfferResponse>> getOffers(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                riderOfferService.getPendingOffers(
                        authentication.getName()
                )
        );
    }

    // Accept an offer
    @PostMapping("/offers/{offerId}/accept")
    public ResponseEntity<RiderOfferResponse> acceptOffer(
            @PathVariable UUID offerId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                riderOfferService.acceptOffer(
                        authentication.getName(), offerId
                )
        );
    }

    // Reject an offer
    @PostMapping("/offers/{offerId}/reject")
    public ResponseEntity<RiderOfferResponse> rejectOffer(
            @PathVariable UUID offerId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                riderOfferService.rejectOffer(
                        authentication.getName(), offerId
                )
        );
    }
}
