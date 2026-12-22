package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.open.dto.OpenRequests;
import cn.axuu.flowkit.flowable.open.service.OpenAccessService;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 开放接入申请接口（免登录、免授权码、免 HMAC 签名）。
 * <p>
 * 外部业务系统直接向目标引擎提交接入申请并轮询审批状态；本组接口<strong>不会</strong>返回明文授权码。
 * 审批通过后（后台每 8 秒轮询一次，发起后 20 秒内不判定结束），系统生成有效期 365 天的
 * {@code fk_{8位前缀}_{密钥}}：
 * <ul>
 *   <li>若填写了 {@code callbackUrl}，审批结果与（通过时的）{@code authCode} 将 POST 回调给业务系统（失败最多重试 5 次），成功后立即清除明文；</li>
 *   <li>若未填写 {@code callbackUrl}，需由管理员在后台查看并确认交付后清除明文。</li>
 * </ul>
 */
@Tag(name = "Open - 接入申请（免鉴权）", description = "外部业务系统提交接入申请与查询审批状态（不返回明文授权码）")
@RestController
@RequestMapping("/api/open/access-applications")
public class OpenAccessController {
    private final OpenAccessService service;

    public OpenAccessController(OpenAccessService service) {
        this.service = service;
    }

    /**
     * 提交接入申请并自动启动已绑定的接入审批流程。
     * <p>
     * 前置条件：管理员已通过 {@code PUT /api/open/admin/binding}（或管理台「接入申请」）绑定已发布且激活的审批流。
     * 审批流末节点办理时须写入变量 {@code approved=true} 或 {@code false}（缺省按拒绝处理）。
     *
     * @param body 接入申请参数，详见 {@link OpenRequests.AccessApplyReq}
     * @return {@code data} 包含 {@code applyNo}（申请单号，如 {@code ACCESS-XXXXXXXX}）、
     *         {@code status}（初始为 {@code PENDING}）、{@code processInstanceId}（审批流实例 ID）
     */
    @Operation(
            summary = "提交接入申请",
            description = "免登录提交接入申请并触发审批流。同一 (systemCode, env) 存在审批中的申请时会拒绝。"
                    + "返回 applyNo、status(PENDING)、processInstanceId。"
                    + "审批通过回调体：{applyNo, status:\"APPROVED\", systemCode, env, authCode}；拒绝时不含 authCode。")
    @PostMapping
    public ApiResponse<Map<String, Object>> submit(@RequestBody OpenRequests.AccessApplyReq body) {
        return ApiResponse.ok(service.submit(body == null ? Map.of() : body.toMap()));
    }

    /**
     * 按申请单号查询接入审批状态（不含明文授权码）。
     *
     * @param applyNo 申请单号，如 {@code ACCESS-1A2B3C4D}
     * @return {@code data} 包含 {@code applyNo}、{@code status}（{@code PENDING} / {@code APPROVED} / {@code REJECTED}）、
     *         {@code systemCode}、{@code env}、{@code decidedAt}
     */
    @Operation(
            summary = "查询接入申请状态",
            description = "按申请单号查询审批进度与结果（PENDING / APPROVED / REJECTED），出于安全考虑绝不返回明文授权码。")
    @GetMapping("/{applyNo}")
    public ApiResponse<Map<String, Object>> status(
            @Parameter(description = "接入申请单号", example = "ACCESS-1A2B3C4D", required = true)
            @PathVariable String applyNo) {
        return ApiResponse.ok(service.statusOf(applyNo));
    }
}
