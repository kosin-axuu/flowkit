package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.common.BizException;
import cn.axuu.flowkit.flowable.open.config.OpenOrgDirectoryProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalOaOrgProviderTest {
    private static HttpServer server;
    private static String baseUrl;
    private static final AtomicInteger zhangCalls = new AtomicInteger();
    private static volatile boolean requireHmac;
    private static final String SECRET = "test-secret";

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/oa/users/zhang/dept-leader", ex -> {
            if (!ensureAuth(ex, "GET", "/api/oa/users/zhang/dept-leader")) return;
            respond(ex, 200, """
                    {"ok":true,"data":{"username":"zhang","resolved":true,"leaderUser":"wang","leaderDisplayName":"王工"}}
                    """);
        });
        server.createContext("/api/oa/users/zhang", ex -> {
            if (!ensureAuth(ex, "GET", "/api/oa/users/zhang")) return;
            zhangCalls.incrementAndGet();
            respond(ex, 200, """
                    {"ok":true,"data":{"username":"zhang","displayName":"张工","deptCode":"RD","positionCode":"DEPT_HEAD","status":1,"active":true,
                     "roles":["APPROVER","DEPT_MANAGER"],"dataScope":"DEPT_AND_CHILD","allData":false,"visibleDeptCodes":["RD"]}}
                    """);
        });
        server.createContext("/api/oa/users/former", ex -> respond(ex, 200, """
                {"ok":true,"data":{"username":"former","displayName":"离职账号","deptCode":"RD","status":0,"active":false,"roles":[],"dataScope":"SELF","visibleDeptCodes":[]}}
                """));
        server.createContext("/api/oa/users/ghost", ex -> respond(ex, 400,
                "{\"ok\":false,\"data\":null,\"error\":\"人员不存在: ghost\"}"));
        server.createContext("/api/oa/users/batch-check", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.contains("ghost")) {
                respond(ex, 200, """
                        {"ok":true,"data":{"allValid":false,"tokens":[{"token":"zhang","valid":true},{"token":"ghost","valid":false}],
                         "invalidUsers":["ghost"],"invalidRoles":[],"invalidDepts":[]}}
                        """);
            } else {
                respond(ex, 200, """
                        {"ok":true,"data":{"allValid":true,"tokens":[{"token":"zhang","valid":true}],"invalidUsers":[],"invalidRoles":[],"invalidDepts":[]}}
                        """);
            }
        });
        server.createContext("/api/oa/users", ex -> respond(ex, 200, """
                {"ok":true,"data":[{"username":"zhang","displayName":"张工","deptCode":"RD","status":1,"roles":["DEPT_MANAGER"],"dataScope":"DEPT_AND_CHILD"}]}
                """));
        server.createContext("/api/oa/roles", ex -> {
            if (!ensureAuth(ex, "GET", "/api/oa/roles")) return;
            respond(ex, 200, """
                    {"ok":true,"data":[{"roleCode":"DEPT_MANAGER","roleName":"部门负责人","status":1},{"roleCode":"FINANCE_APPROVER","status":1}]}
                    """);
        });
        server.createContext("/api/oa/depts", ex -> respond(ex, 200, """
                {"ok":true,"data":[{"deptCode":"RD","deptName":"研发部","status":1},{"deptCode":"DIGITAL","deptName":"数字化中心","status":1}]}
                """));
        server.createContext("/api/oa/positions", ex -> respond(ex, 200, """
                {"ok":true,"data":[{"positionCode":"DEPT_HEAD","positionName":"部门负责人","status":1}]}
                """));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() { if (server != null) server.stop(0); }

    @Test
    void resolvesUserGroupsScopesAndLeaderThroughOaApi() {
        ExternalOaOrgProvider p = provider(baseUrl, Duration.ofSeconds(30), "");
        assertTrue(p.isUserActive("", "zhang"));
        assertFalse(p.isUserActive("", "former"));
        assertFalse(p.isUserActive("", "ghost"));
        assertEquals("RD", p.resolveUserDept("", "zhang"));
        assertEquals("wang", p.resolveActiveDeptLeader("", "zhang"));

        List<String> groups = p.resolveUserGroups("", "zhang");
        assertTrue(groups.contains("APPROVER"));
        assertTrue(groups.contains("DEPT_MANAGER"));
        assertTrue(groups.contains("dept-RD"));
        assertTrue(groups.contains("post-DEPT_HEAD"));
        assertTrue(p.isCandidateGroupActive("", "dept-RD"));
        assertTrue(p.isCandidateGroupActive("", "role:DEPT_MANAGER"));
        assertTrue(p.isPositionActive("", "DEPT_HEAD"));
        assertFalse(p.isDeptActive("", "UNKNOWN"));

        OrgDirectoryProvider.DataScope scope = p.resolveDataScope("", "zhang");
        assertFalse(scope.all());
        assertTrue(scope.deptCodes().contains("RD"));
        assertTrue(scope.allows("li", "RD"));
        assertFalse(scope.allows("li", "FIN"));
    }

    @Test
    void validatesTokensInOneBatchAndCachesUserSnapshots() throws Exception {
        zhangCalls.set(0);
        ExternalOaOrgProvider p = provider(baseUrl, Duration.ofMillis(80), "");
        assertDoesNotThrow(() -> p.assertTokensValid("", List.of("zhang"), "测试校验"));
        BizException e = assertThrows(BizException.class, () -> p.assertTokensValid("", List.of("zhang", "ghost"), "测试校验"));
        assertTrue(e.getMessage().contains("ghost"));

        assertTrue(p.isUserActive("", "zhang"));
        assertTrue(p.isUserActive("", "zhang"));
        assertEquals(1, zhangCalls.get());
        Thread.sleep(120);
        assertTrue(p.isUserActive("", "zhang"));
        assertEquals(2, zhangCalls.get());
    }

    @Test
    void signsRequestsWhenSecretConfigured() {
        requireHmac = true;
        try {
            ExternalOaOrgProvider p = provider(baseUrl, Duration.ZERO, SECRET);
            assertTrue(p.isRoleActive("", "DEPT_MANAGER"));
        } finally {
            requireHmac = false;
        }
    }

    @Test
    void failsClosedWhenOaIsUnavailable() {
        ExternalOaOrgProvider p = provider("http://127.0.0.1:1", Duration.ZERO, "");
        BizException e = assertThrows(BizException.class, () -> p.isUserActive("", "zhang"));
        assertTrue(e.getMessage().contains("公共人事 OA"));
    }

    private static ExternalOaOrgProvider provider(String url, Duration ttl, String secret) {
        OpenOrgDirectoryProperties props = new OpenOrgDirectoryProperties();
        props.setBaseUrl(url);
        props.setCacheTtl(ttl);
        props.setAuthSecret(secret);
        props.setConnectTimeoutMs(300);
        props.setReadTimeoutMs(500);
        return new ExternalOaOrgProvider(props, new ObjectMapper());
    }

    private static boolean ensureAuth(HttpExchange ex, String method, String pathAndQuery) throws IOException {
        if (!requireHmac) return true;
        String ts = ex.getRequestHeaders().getFirst("X-FK-Timestamp");
        String sig = ex.getRequestHeaders().getFirst("X-FK-Signature");
        if (ts != null && sig != null && sig.equalsIgnoreCase(hmac(ts + "." + method + "." + pathAndQuery))) return true;
        respond(ex, 401, "{\"ok\":false,\"data\":null,\"error\":\"OA HMAC 认证失败\"}");
        return false;
    }

    private static String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            StringBuilder sb = new StringBuilder();
            for (byte b : mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void respond(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
