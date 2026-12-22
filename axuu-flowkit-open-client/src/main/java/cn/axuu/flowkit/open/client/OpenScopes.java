package cn.axuu.flowkit.open.client;

import java.util.List;

/**
 * 开放接口可申请的动作权限（scope）、调用端与环境常量。
 */
public final class OpenScopes {
    private OpenScopes() {
    }

    public static final String INSTANCE_START = "instance:start";
    public static final String INSTANCE_QUERY = "instance:query";
    public static final String INSTANCE_WITHDRAW = "instance:withdraw";
    public static final String INSTANCE_VARIABLE = "instance:variable";
    public static final String TASK_QUERY = "task:query";
    public static final String TASK_CLAIM = "task:claim";
    public static final String TASK_COMPLETE = "task:complete";
    public static final String TASK_RETURN = "task:return";
    public static final String TASK_TRANSFER = "task:transfer";
    public static final String TASK_DELEGATE = "task:delegate";
    public static final String TASK_SIGN = "task:sign";
    public static final String TASK_URGE = "task:urge";
    public static final String TASK_CC = "task:cc";
    public static final String ORG_SYNC = "org:sync";
    public static final String ORG_QUERY = "org:query";

    public static final List<String> ALL_ACTIONS = List.of(
            INSTANCE_START, INSTANCE_QUERY, INSTANCE_WITHDRAW, INSTANCE_VARIABLE,
            TASK_QUERY, TASK_CLAIM, TASK_COMPLETE, TASK_RETURN,
            TASK_TRANSFER, TASK_DELEGATE, TASK_SIGN, TASK_URGE, TASK_CC,
            ORG_SYNC, ORG_QUERY);

    public static final String CLIENT_WEB = "web";
    public static final String CLIENT_APP = "app";
    public static final String CLIENT_SERVER = "server";

    public static final String ENV_DEV = "dev";
    public static final String ENV_TEST = "test";
    public static final String ENV_PROD = "prod";
}
