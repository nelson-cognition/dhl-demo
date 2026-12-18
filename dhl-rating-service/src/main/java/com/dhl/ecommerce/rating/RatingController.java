package com.dhl.ecommerce.rating;

import com.dhl.ecommerce.rating.RatingService.UnsupportedNetworkException;
import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class RatingController {

    private final RatingService service;

    RatingController(RatingService service) {
        this.service = service;
    }

    @GetMapping("/networks")
    Set<String> networks() {
        return service.networks();
    }

    /** Prices one shipment from the raw shipment data of its network. */
    @PostMapping("/quotes/{network}/{reference}")
    Quote quote(@PathVariable String network, @PathVariable String reference,
                @RequestBody JsonNode rawShipment) {
        return service.quote(network, reference, rawShipment);
    }

    @ExceptionHandler(UnsupportedNetworkException.class)
    ResponseEntity<Map<String, String>> unsupported(UnsupportedNetworkException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of("error", "UNSUPPORTED_NETWORK", "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_SHIPMENT", "message", e.getMessage()));
    }
}
