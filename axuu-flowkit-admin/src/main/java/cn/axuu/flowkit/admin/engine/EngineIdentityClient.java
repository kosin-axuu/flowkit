package cn.axuu.flowkit.admin.engine;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 引擎身份 REST 抽象（Camunda /engine-rest，Flowable /process-api；ADR-0012 单向推送）。
 */
public interface EngineIdentityClient {

    String engine();

    void upsertUser(Payloads.UserPayload p);

    void deleteUser(String username);

    void upsertGroup(Payloads.GroupPayload p);

    void deleteGroup(String id);

    /**
     * 原样返回引擎 JSON（不存在返回 null），供同步验收与排障。
     */
    JsonNode getUser(String username);

    JsonNode getGroup(String id);
}