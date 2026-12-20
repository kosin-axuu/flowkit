package cn.axuu.flowkit.flowable.common;

/**
 * Flowable 侧常量：tour 流程 f 前缀，业务主线 g 前缀。与 Camunda 应用完全无关（ADR-0005）。
 */
public final class Constants {
    private Constants() {
    }

    public static final String F01_GATEWAYS = "f01-gateways";
    public static final String F02_EVENT_GW = "f02-event-gateway";
    public static final String F03_TIMER = "f03-timer";
    public static final String F04_SIGNAL = "f04-signal";
    public static final String F05_COMP = "f05-error-compensation";
    public static final String F06_ESCALATION = "f06-escalation";
    public static final String F07_MULTI = "f07-multi-instance";
    public static final String F08_SUB = "f08-subprocess";
    public static final String F08_CHILD = "f08-child";
    public static final String F09_ASYNC = "f09-async";
    public static final String F10_SCRIPT = "f10-script";
    public static final String F10_DMN = "f10-dmn";
    public static final String F11_USER = "f11-usertask";
    public static final String F12_LISTENERS = "f12-listeners";
    public static final String F14_HISTORY = "f14-history";
    public static final String F15_JOBRETRY = "f15-job-retry";
    public static final String F16_MIGRATION = "f16-migration";
    public static final String F19_MINI_CASE = "f19-mini-case";
    public static final String F20_DYNJUMP = "f20-dynjump";
    public static final String TENANT_DEMO = "tenant-demo";

    // 业务主线
    public static final String G10_GRAIN_RECEIPT = "g10-grain-receipt";
    public static final String G11_ROTATION_PLAN = "g11-rotation-plan";
    public static final String G12_ANOMALY_CASE = "g12-anomaly-case";

    // 决策表
    public static final String DMN_F_AMOUNT_TIER = "fAmountTier";
    public static final String DMN_GRAIN_JUDGE = "grainJudge";

    // 消息 / 信号
    public static final String MSG_ROTATION_DUE = "msg-rotation-due";
    public static final String SIG_CLEAN_DONE = "sig-clean-done";

    // 多租户：库点
    public static final String[] TENANTS = {"WH-N01", "WH-E02", "WH-S03"};

    // 变量名
    public static final String V_OUTCOME = "outcome";
    public static final String V_REJECT_TO = "rejectTo";
    public static final String V_AMOUNT = "amount";
    public static final String V_MOISTURE = "moisture";
    public static final String V_IMPURITY = "impurity";
    public static final String V_FOOD_SAFETY = "foodSafety";
    public static final String V_VARIETY = "variety";
    public static final String V_GRADE = "grade";
    public static final String V_JUDGE = "judge";
    public static final String V_MEMBERS = "members";
}
