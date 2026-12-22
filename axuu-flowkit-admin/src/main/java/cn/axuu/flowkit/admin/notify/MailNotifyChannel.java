package cn.axuu.flowkit.admin.notify;

import cn.axuu.flowkit.admin.common.BizException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 邮件通道占位（M5c，诚实交付）：spring-boot-starter-mail 不在本机离线 Gradle 缓存，
 * 无法在不联网的情况下真实发信——因此只保留通道契约与开关。
 * 实装步骤（README 身份与通知章节同步）：
 * 1) build.gradle 取消注释：implementation libs.spring.boot.starter.mail
 * 2) application.yml：flowkit.mail.enabled=true + spring.mail.*（NAS SMTP 或企业邮箱）
 * 3) 此类内注入 JavaMailSender 并完成 send()（模板取 sys_notify_template）
 */
@Component
@ConditionalOnProperty(prefix = "flowkit.mail", name = "enabled", havingValue = "true")
public class MailNotifyChannel implements NotifyChannel {
    @Override
    public String name() {
        return "MAIL";
    }

    @Override
    public void send(String username, String title, String content) {
        throw new BizException("邮件通道已启用但未实装：按类注释接入 JavaMailSender（依赖不在离线缓存）");
    }
}