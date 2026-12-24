package cn.axuu.flowkit.example.common;

import cn.axuu.flowkit.open.client.FlowkitOpenException;
import cn.axuu.flowkit.open.client.OpenModels.StartInstanceReq;
import cn.axuu.flowkit.open.client.OpenModels.StartResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * 外部业务系统通过 {@code axuu-flowkit-open-client} SDK 直调目标引擎 {@code /api/open/**}（零引擎坐标、零 admin 依赖）。
 */
@Component
public class FlowkitOpenClient {
    @Value("${flowkit.open.camunda-base-url:http://localhost:10081}")
    private String camundaBaseUrl;

    @Value("${flowkit.open.flowable-base-url:http://localhost:10082}")
    private String flowableBaseUrl;

    @Value("${flowkit.open.auth-code:}")
    private String defaultAuthCode;

    @Value("${flowkit.open.client:server}")
    private String defaultClient;

    @Value("${flowkit.open.callback-url:http://localhost:10084/api/biz/hooks/flowkit}")
    private String defaultCallbackUrl;

    private final ObjectMapper json;
    private volatile cn.axuu.flowkit.open.client.FlowkitOpenClient camundaSdk;
    private volatile cn.axuu.flowkit.open.client.FlowkitOpenClient flowableSdk;

    public FlowkitOpenClient(ObjectMapper json) {
        this.json = json;
    }

    private cn.axuu.flowkit.open.client.FlowkitOpenClient sdkOf(String engine) {
        if ("camunda".equalsIgnoreCase(engine)) {
            if (camundaSdk == null) {
                camundaSdk = cn.axuu.flowkit.open.client.FlowkitOpenClient.builder()
                        .baseUrl(camundaBaseUrl).objectMapper(json).build();
            }
            return camundaSdk;
        }
        if (flowableSdk == null) {
            flowableSdk = cn.axuu.flowkit.open.client.FlowkitOpenClient.builder()
                    .baseUrl(flowableBaseUrl).objectMapper(json).build();
        }
        return flowableSdk;
    }

    public String defaultCallbackUrl() {
        return defaultCallbackUrl;
    }

    public cn.axuu.flowkit.open.client.FlowkitOpenClient defaultSdk() {
        return sdkOf("camunda").withAuth(defaultAuthCode, defaultClient);
    }

    public cn.axuu.flowkit.open.client.FlowkitOpenClient resolveSdk(String engine, String authCode, String client) {
        String code = (authCode != null && !authCode.isBlank()) ? authCode.trim() : defaultAuthCode;
        if (code == null || code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少开放接口授权码（请传 X-FK-App 或配置 FLOWKIT_OPEN_AUTH_CODE）");
        }
        String cli = (client != null && !client.isBlank()) ? client.trim() : defaultClient;
        return sdkOf(engine).withAuth(code, cli);
    }

    public JsonNode startProcess(String authCode, String client, String operator, String idemKey,
                                 String engine, String processKey, String businessKey,
                                 String callbackUrl, Map<String, Object> variables) {
        String op = (operator != null && !operator.isBlank()) ? operator.trim() : "admin";
        String cb = (callbackUrl != null && !callbackUrl.isBlank()) ? callbackUrl.trim() : defaultCallbackUrl;

        var sdk = resolveSdk(engine, authCode, client);
        try {
            StartResult res = sdk.startInstance(op,
                    new StartInstanceReq(processKey, businessKey, cb, variables == null ? Map.of() : variables),
                    idemKey);
            return json.valueToTree(res);
        } catch (FlowkitOpenException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "调用引擎开放接口失败: " + e.getMessage(), e);
        }
    }
}
