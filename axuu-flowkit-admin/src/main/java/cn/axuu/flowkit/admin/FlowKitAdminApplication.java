package cn.axuu.flowkit.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * axuu-flowkit-admin：运行时流程管理应用（ADR-0011）。
 * 只扫自己的包；对两个引擎应用仅通过官方 REST（:10081 /engine-rest、:10082 process-api 等）交互。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan("cn.axuu.flowkit.admin.**.mapper")
public class FlowKitAdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(FlowKitAdminApplication.class, args);
    }
}