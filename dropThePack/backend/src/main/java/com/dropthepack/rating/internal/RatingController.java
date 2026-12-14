package com.dropthepack.rating.internal;

import com.dropthepack.shared.security.CurrentUser;
import com.dropthepack.shared.web.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RatingController {

    private final RatingService ratings;
    private final RateLimiter rateLimiter;

    RatingController(RatingService ratings, RateLimiter rateLimiter) {
        this.ratings = ratings;
        this.rateLimiter = rateLimiter;
    }

    record RatingRequest(@NotNull UUID shipmentId, @NotNull UUID rateeId, @Min(1) @Max(5) int stars,
                         @Min(1) @Max(5) Integer punctuality, @Min(1) @Max(5) Integer communication,
                         @Min(1) @Max(5) Integer care, @Size(max = 500) String comment) {}

    record ReceiverRating(@Min(1) @Max(5) int stars, @Size(max = 500) String comment) {}

    @GetMapping("/api/v1/ratings/rateable")
    List<RatingService.Rateable> rateable(@RequestParam UUID shipmentId) {
        return ratings.rateable(CurrentUser.id(), shipmentId);
    }

    @PostMapping("/api/v1/ratings")
    @ResponseStatus(HttpStatus.CREATED)
    void rate(@Valid @RequestBody RatingRequest req) {
        ratings.rate(CurrentUser.id(), req.shipmentId(), req.rateeId(), new RatingService.Scores(req.stars(),
                req.punctuality(), req.communication(), req.care(), req.comment()));
    }

    @PostMapping("/api/v1/track/{token}/rating")
    @ResponseStatus(HttpStatus.CREATED)
    void rateAsReceiver(@PathVariable String token, @Valid @RequestBody ReceiverRating req, HttpServletRequest http) {
        rateLimiter.check("receiver-rating", http.getRemoteAddr(), 10, Duration.ofHours(1));
        ratings.rateAsReceiver(token, new RatingService.Scores(req.stars(), null, null, null, req.comment()));
    }
}
