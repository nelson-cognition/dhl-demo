package com.dhl.ecommerce.tracking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TrackingApiTest {

    private static final String DHL_SCANS = """
            [
              {"eventCode": "PU", "timestamp": "2026-11-16T09:12:00Z", "facility": "Leipzig", "country": "DE"},
              {"eventCode": "AR", "timestamp": "2026-11-16T17:05:00Z", "facility": "Leipzig", "country": "DE"},
              {"eventCode": "OD", "timestamp": "2026-11-17T07:40:00Z", "facility": "Berlin", "country": "DE"},
              {"eventCode": "DL", "timestamp": "2026-11-17T11:52:00Z", "facility": "Berlin", "country": "DE"}
            ]
            """;

    @Autowired
    private MockMvc mvc;

    @Test
    void tracksDhlParcel() throws Exception {
        mvc.perform(post("/api/tracking/DHL/JJD000390007882214")
                        .contentType(MediaType.APPLICATION_JSON).content(DHL_SCANS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.network").value("DHL"))
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.statusSince").value("2026-11-17T11:52:00Z"))
                .andExpect(jsonPath("$.deliveryAttempts").value(0))
                .andExpect(jsonPath("$.events.length()").value(4))
                .andExpect(jsonPath("$.events[0].sourceCode").value("PU"));
    }

    @Test
    void rejectsUnknownEventCode() throws Exception {
        mvc.perform(post("/api/tracking/DHL/JJD1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"eventCode\": \"??\", \"timestamp\": \"2026-11-16T09:12:00Z\"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_SCANS"));
    }

    @Test
    void rejectsInvalidTimestamp() throws Exception {
        mvc.perform(post("/api/tracking/DHL/JJD1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"eventCode\": \"PU\", \"timestamp\": \"16/11/2026 09:12\"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_SCANS"));
    }

    @Test
    void rejectsNetworkWithoutScanFeed() throws Exception {
        mvc.perform(post("/api/tracking/POSTNORD/X1")
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("UNSUPPORTED_NETWORK"));
    }

    @Test
    void listsNetworks() throws Exception {
        mvc.perform(get("/api/networks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("DHL"))
                .andExpect(jsonPath("$[1]").value("VENIPAK"));
    }

    @Test
    void tracksVenipakParcelFromRawScans() throws Exception {
        mvc.perform(post("/api/tracking/VENIPAK/V10054E0519340")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                [
                                  {"status_code": "50", "date": "2026-11-18 08:00:00", "terminal": "Kaunas", "country": "LT"},
                                  {"status_code": "51", "date": "2026-11-17 11:30:00", "terminal": "Kaunas", "country": "LT"},
                                  {"status_code": "99", "date": "2026-11-17 12:00:00", "terminal": "Kaunas", "country": "LT"},
                                  {"status_code": "51", "date": "2026-11-18 12:10:00", "terminal": "Kaunas", "country": "LT"}
                                ]
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.network").value("VENIPAK"))
                .andExpect(jsonPath("$.reference").value("V10054E0519340"))
                .andExpect(jsonPath("$.status").value("RETURNING"))
                .andExpect(jsonPath("$.statusSince").value("2026-11-18T10:10:00Z"))
                .andExpect(jsonPath("$.deliveryAttempts").value(2))
                .andExpect(jsonPath("$.returnToSender").value(true))
                .andExpect(jsonPath("$.events.length()").value(3))
                .andExpect(jsonPath("$.events[0].sourceCode").value("51"))
                .andExpect(jsonPath("$.events[0].location").value("Kaunas"));
    }

    @Test
    void venipakLockerParcelGetsVenipakPickupDeadline() throws Exception {
        mvc.perform(post("/api/tracking/venipak/V7")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                [{"status_code": "60", "date": "2026-11-17 10:15:00", "terminal": "Locker Akropolis", "country": "LT"}]
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE_FOR_PICKUP"))
                .andExpect(jsonPath("$.pickupDeadline").value("2026-11-22T21:59:59Z"));
    }

    @Test
    void dhlParcelKeepsThreeAttemptsAndSevenDayHold() throws Exception {
        mvc.perform(post("/api/tracking/DHL/JJD2")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                [
                                  {"eventCode": "NH", "timestamp": "2026-11-17T10:00:00Z"},
                                  {"eventCode": "NH", "timestamp": "2026-11-18T10:00:00Z"}
                                ]
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERY_ATTEMPTED"))
                .andExpect(jsonPath("$.returnToSender").value(false));
        mvc.perform(post("/api/tracking/DHL/JJD3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"eventCode\": \"LK\", \"timestamp\": \"2026-11-17T10:00:00Z\"}]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickupDeadline").value("2026-11-24T10:00:00Z"));
    }

    @Test
    void rejectsVenipakParcelWithoutUsableScans() throws Exception {
        mvc.perform(post("/api/tracking/VENIPAK/V1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"status_code\": \"99\", \"date\": \"2026-11-17 10:15:00\"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_SCANS"));
    }

    @Test
    void rejectsInvalidVenipakScanDate() throws Exception {
        mvc.perform(post("/api/tracking/VENIPAK/V1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"status_code\": \"10\", \"date\": \"17.11.2026 10:15\"}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_SCANS"));
    }
}
