package cn.axuu.flowkit.oa;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowkit.oa.auth-secret=test-secret",
        "spring.datasource.url=jdbc:h2:mem:oa_hmac;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class OaHmacIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void directoryRequiresSignatureButHealthStaysPublic() throws Exception {
        mvc.perform(get("/api/oa/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authRequired").value(true));
        mvc.perform(get("/api/oa/depts")).andExpect(status().isUnauthorized());

        String ts = String.valueOf(System.currentTimeMillis());
        String payload = ts + ".GET./api/oa/depts?tree=false";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        StringBuilder hex = new StringBuilder();
        for (byte b : mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))) hex.append(String.format("%02x", b));
        mvc.perform(get("/api/oa/depts?tree=false")
                        .header("X-FK-Timestamp", ts).header("X-FK-Signature", hex.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
    }
}
