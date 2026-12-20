package cn.axuu.flowkit.camunda.common;

/**
 * 流程 Key、变量名、消息/信号名、租户常量。所有 tour/biz 代码统一引用此类，避免魔法字符串。
 */
public final class Constants {
    private Constants() {
    }

    // ---- tour 流程定义 key（t16 同 key 双版本用于迁移演示） ----
    public static final String T01_GATEWAYS = "t01-gateways";
    public static final String T02_EVENT_GW = "t02-event-gateway";
    public static final String T03_TIMER = "t03-timer";
    public static final String T04_SIGNAL = "t04-signal";
    public static final String T05_COMP = "t05-error-compensation";
    public static final String T06_ESCALATION = "t06-escalation";
    public static final String T07_MULTI = "t07-multi-instance";
    public static final String T08_SUB = "t08-subprocess";
    public static final String T08_CHILD = "t08-child";
    public static final String T09_ASYNC = "t09-async";
    public static final String T10_SCRIPT = "t10-script";
    public static final String T10_DMN = "t10-dmn";
    public static final String T11_USER = "t11-usertask";
    public static final String T12_LISTENERS = "t12-listeners";
    public static final String T14_HISTORY = "t14-history";
    public static final String T15_JOBRETRY = "t15-job-retry";
    public static final String T16_MIGRATION = "t16-migration";
    public static final String T17_EXTERNAL = "t17-external-task";
    public static final String TENANT_DEMO = "tenant-demo";

    // ---- CMMN 案例 key ----
    public static final String C_TOUR_MINI = "c-tour-mini";
    public static final String BIZ_ANOMALY_CASE = "biz-anomaly-case";

    // ---- biz 流程 key ----
    public static final String BIZ_INITIATION = "biz-initiation";
    public static final String BIZ_TIMESHEET = "biz-timesheet";
    public static final String BIZ_BUDGET = "biz-budget";

    // ---- 决策表 key ----
    public static final String DMN_AMOUNT_TIER = "amountTier";
    public static final String DMN_VOTING_RULE = "votingRule";

    // ---- 消息与信号 ----
    public static final String MSG_BUDGET_CHANGE = "msg-budget-change";
    public static final String SIG_PROJECT_APPROVED = "sig-project-approved";

    // ---- 多租户（分子公司） ----
    public static final String[] TENANTS = {"SUB-A", "SUB-B", "SUB-C"};

    // ---- 常用变量名 ----
    public static final String V_OUTCOME = "outcome";       // approve / reject
    public static final String V_REJECT_TO = "rejectTo";    // 驳回目标节点 key
    public static final String V_AMOUNT = "amount";
    public static final String V_ASSIGNEE = "assignee";
    public static final String V_MEMBERS = "members";
    public static final String V_PACKED = "packed";
}
