
package com.tomato.tomato_live.rider.service;

import com.tomato.tomato_live.rider.entity.Rider;
import com.tomato.tomato_live.rider.repository.RiderRepository;
import com.tomato.tomato_live.user.entity.AppUser;
import com.tomato.tomato_live.user.entity.UserRole;
import com.tomato.tomato_live.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class RiderService {

    private final RiderRepository riderRepository;
    private final UserRepository userRepository;

    public RiderService(
            RiderRepository riderRepository,
            UserRepository userRepository
    ) {
        this.riderRepository = riderRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public Rider registerRider(UUID userId) {

        return riderRepository.findByUserId(userId)
                .orElseGet(() -> {
                    Rider rider = new Rider();
                    rider.setUserId(userId);
                    rider.setCapacity(2);
                    rider.setActive(true);

                    return riderRepository.save(rider);
                });
    }

    @Transactional(readOnly = true)
    public UUID getActiveRiderId(String email) {

        AppUser user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found"
                ));

        if (user.getRole() != UserRole.RIDER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only riders can update their location"
            );
        }

        Rider rider = riderRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Rider profile not found"
                ));

        if (!rider.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Rider account is inactive"
            );
        }

        return rider.getId();
    }
}
