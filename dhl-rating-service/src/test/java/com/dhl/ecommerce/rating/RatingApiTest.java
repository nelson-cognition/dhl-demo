package com.dhl.ecommerce.rating;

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
class RatingApiTest {

    private static final String DHL_SHIPMENT = """
            {"weightGrams": 1200, "lengthMm": 300, "widthMm": 200, "heightMm": 100,
             "originCountry": "DE", "destinationCountry": "DE", "cashOnDelivery": true}
            """;

    @Autowired
    private MockMvc mvc;

    @Test
    void quotesDhlShipment() throws Exception {
        mvc.perform(post("/api/quotes/DHL/JJD000390007882214")
                        .contentType(MediaType.APPLICATION_JSON).content(DHL_SHIPMENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.network").value("DHL"))
                .andExpect(jsonPath("$.billableWeightGrams").value(2000))
                .andExpect(jsonPath("$.baseCents").value(399))
                .andExpect(jsonPath("$.fuelCents").value(26))
                .andExpect(jsonPath("$.extrasCents").value(200))
                .andExpect(jsonPath("$.totalCents").value(625))
                .andExpect(jsonPath("$.currency").value("EUR"));
    }

    @Test
    void rejectsMissingWeight() throws Exception {
        mvc.perform(post("/api/quotes/DHL/JJD1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lengthMm\": 300}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_SHIPMENT"));
    }

    @Test
    void rejectsNetworkWithoutTariff() throws Exception {
        mvc.perform(post("/api/quotes/POSTNORD/X1")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("UNSUPPORTED_NETWORK"));
    }

    @Test
    void listsNetworks() throws Exception {
        mvc.perform(get("/api/networks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("DHL"));
    }
}
