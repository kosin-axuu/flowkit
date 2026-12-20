package cn.axuu.flowkit.flowable.boot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * flowkit · Flowable 纯引擎应用（业务案例已统一迁入 axuu-flowkit-biz-example）。
 * 只扫描 cn.axuu.flowkit.flowable.*，与 Camunda 应用完全隔离（ADR-0005）。
 */
@SpringBootApplication(scanBasePackages = "cn.axuu.flowkit.flowable")
public class FlowKitFlowableApplication {
    public static void main(String[] args) {
        SpringApplication.run(FlowKitFlowableApplication.class, args);
    }
}
