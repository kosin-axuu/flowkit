package cn.axuu.flowkit.admin.capability;

import java.util.List;

/**
 * 能力注册表贡献者（M16，SPI）：新增策略/通道/引擎特性=加一个 @Component，
 * 前端（设计器/表单/驾驶舱）经 GET /api/admin/capabilities 自动消费，零散硬编码退役。
 */
public interface CapabilityContributor {
    String group();

    List<Capability> list();
}