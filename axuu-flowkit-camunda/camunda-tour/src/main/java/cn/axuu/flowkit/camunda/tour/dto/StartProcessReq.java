package cn.axuu.flowkit.camunda.tour.dto;

import java.util.Map;

/**
 * POST /api/tour/process/{key}/start 请求体：key 在路径或体内均可，tenantId 可选。
 */
public record StartProcessReq(String key, String tenantId, Map<String, Object> variables) {
}
