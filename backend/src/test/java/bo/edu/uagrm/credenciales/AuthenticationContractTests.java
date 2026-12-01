package bo.edu.uagrm.credenciales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthenticationContractTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test void absentOrInvalidSessionHasAStablePrivateJsonContract() throws Exception {
        for (String token : new String[]{"", "Bearer invalid-token"}) {
            mvc.perform(get("/api/access/me").header("Authorization", token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().exists("X-Request-ID"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        }
    }

    @Test void validStudentLackingPlatformAccessIsNotReportedAsExpired() throws Exception {
        String token = register();
        mvc.perform(get("/api/platform/organizations").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/me/profile").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test void revocationRequiresReauthenticationAndNeverLeaksItsReason() throws Exception {
        String token = register();
        mvc.perform(delete("/api/security/sessions/current").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/me/profile").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(get("/api/public/credentials/CRED-" + "A".repeat(32)).header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    private String register() throws Exception {
        String response = mvc.perform(post("/api/auth/student/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", UUID.randomUUID() + "@example.test",
                        "password", "FictionalContract123!"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("token").asText();
    }
}
