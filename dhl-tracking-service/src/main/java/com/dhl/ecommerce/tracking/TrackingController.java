package com.dhl.ecommerce.tracking;

import com.dhl.ecommerce.tracking.TrackingService.UnsupportedNetworkException;
import com.dhl.ecommerce.tracking.model.TrackingView;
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
class TrackingController {

    private final TrackingService service;

    TrackingController(TrackingService service) {
        this.service = service;
    }

    @GetMapping("/networks")
    Set<String> networks() {
        return service.networks();
    }

    /** Resolves the tracking view of one parcel from the raw scans of its network. */
    @PostMapping("/tracking/{network}/{reference}")
    TrackingView track(@PathVariable String network, @PathVariable String reference,
                       @RequestBody JsonNode rawScans) {
        return service.track(network, reference, rawScans);
    }

    @ExceptionHandler(UnsupportedNetworkException.class)
    ResponseEntity<Map<String, String>> unsupported(UnsupportedNetworkException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of("error", "UNSUPPORTED_NETWORK", "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_SCANS", "message", e.getMessage()));
    }
}
