package com.dhl.ecommerce.label;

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
class LabelApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void buildsDhlLabel() throws Exception {
        mvc.perform(post("/api/labels/DHL/JJD000390007882214")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postalCode\": \"04109\", \"country\": \"DE\", \"product\": \"PARCEL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.network").value("DHL"))
                .andExpect(jsonPath("$.barcode").value("JJD000390007882214"))
                .andExpect(jsonPath("$.depot").value("LEJ"))
                .andExpect(jsonPath("$.routingCode").value("DE.04109.PAK"))
                .andExpect(jsonPath("$.productCode").value("PAK"));
    }

    @Test
    void rejectsInvalidPostalCode() throws Exception {
        mvc.perform(post("/api/labels/DHL/JJD1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postalCode\": \"4109\", \"country\": \"DE\", \"product\": \"PARCEL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
    }

    @Test
    void rejectsNetworkWithoutLabelRules() throws Exception {
        mvc.perform(post("/api/labels/POSTNORD/X1")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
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
    void buildsVenipakLabelFromTheRawRequest() throws Exception {
        mvc.perform(post("/api/labels/VENIPAK/V10242E0500493")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pack_no":"V10242E0500493","postcode":"LT 44280","country":"LT","service":"locker"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.network").value("VENIPAK"))
                .andExpect(jsonPath("$.reference").value("V10242E0500493"))
                .andExpect(jsonPath("$.barcode").value("V10242E05004938"))
                .andExpect(jsonPath("$.depot").value("KUN"))
                .andExpect(jsonPath("$.routingCode").value("LT-KUN-09"))
                .andExpect(jsonPath("$.productCode").value("P"));
    }

    @Test
    void doesNotReplaceMissingBodyPackNumberWithPathReference() throws Exception {
        mvc.perform(post("/api/labels/VENIPAK/V10242E0500493")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"postcode":"LT-44280","country":"LT","service":"courier"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("pack_no is required"));
    }

    @Test
    void usesBodyPackNumberAsTheLegacyServiceDoes() throws Exception {
        mvc.perform(post("/api/labels/VENIPAK/V999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pack_no":"V10242E0500493","postcode":"LT-44280","country":"LT","service":"courier"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("V10242E0500493"))
                .andExpect(jsonPath("$.barcode").value("V10242E05004938"));
    }
}
