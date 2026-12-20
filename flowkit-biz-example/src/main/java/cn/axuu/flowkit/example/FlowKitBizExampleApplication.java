package cn.axuu.flowkit.example;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("cn.axuu.flowkit.example.**.mapper")
public class FlowKitBizExampleApplication {
    public static void main(String[] args) {
        SpringApplication.run(FlowKitBizExampleApplication.class, args);
    }
}
