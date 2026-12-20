package cn.axuu.flowkit.camunda.boot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * flowkit · Camunda 纯引擎应用（业务案例已统一迁入 axuu-flowkit-biz-example）。
 * 只扫描 cn.axuu.flowkit.camunda.*，与 Flowable 应用完全隔离（ADR-0005）。
 */
@SpringBootApplication(scanBasePackages = "cn.axuu.flowkit.camunda")
public class FlowKitCamundaApplication {
    public static void main(String[] args) {
        SpringApplication.run(FlowKitCamundaApplication.class, args);
    }
}
