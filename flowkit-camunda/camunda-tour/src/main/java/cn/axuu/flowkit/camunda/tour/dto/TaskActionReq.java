package cn.axuu.flowkit.camunda.tour.dto;

import java.util.Map;

/**
 * 完成/驳回任务请求：outcome=approve|reject，rejectTo=驳回目标节点 key，variables 额外业务变量。
 */
public record TaskActionReq(String userId, String outcome, String rejectTo, Map<String, Object> variables) {
}
