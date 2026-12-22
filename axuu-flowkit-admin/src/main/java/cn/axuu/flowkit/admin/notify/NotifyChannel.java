package cn.axuu.flowkit.admin.notify;

/**
 * 通知通道抽象（M5c 扩展点）：SITE=站内信已实装；MAIL/钉钉/企微机器人各做一个实现即可挂进来。
 */
public interface NotifyChannel {
    String name();

    void send(String username, String title, String content);
}