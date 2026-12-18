package com.dhl.ecommerce.label;

import com.dhl.ecommerce.label.LabelService.UnsupportedNetworkException;
import com.dhl.ecommerce.label.model.Label;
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
class LabelController {

    private final LabelService service;

    LabelController(LabelService service) {
        this.service = service;
    }

    @GetMapping("/networks")
    Set<String> networks() {
        return service.networks();
    }

    /** Builds the label of one parcel from the raw label request of its network. */
    @PostMapping("/labels/{network}/{reference}")
    Label label(@PathVariable String network, @PathVariable String reference,
                @RequestBody JsonNode rawRequest) {
        return service.label(network, reference, rawRequest);
    }

    @ExceptionHandler(UnsupportedNetworkException.class)
    ResponseEntity<Map<String, String>> unsupported(UnsupportedNetworkException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of("error", "UNSUPPORTED_NETWORK", "message", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_REQUEST", "message", e.getMessage()));
    }
}
