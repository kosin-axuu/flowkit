package cn.axuu.flowkit.oa.web;

import cn.axuu.flowkit.oa.common.ApiResponse;
import cn.axuu.flowkit.oa.common.OaDtos;
import cn.axuu.flowkit.oa.service.OaDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 公共组织目录只读端口，供引擎 ExternalOaOrgProvider 与业务方选人调用。 */
@Tag(name = "OA - 公共组织目录（只读）")
@RestController
@RequestMapping("/api/oa")
public class OaDirectoryController {
    private final OaDirectoryService directory;

    public OaDirectoryController(OaDirectoryService directory) { this.directory = directory; }

    @Operation(summary = "部门列表或部门树", description = "tree=true 返回带 children 的部门树；status 可筛选 1/0。")
    @GetMapping("/depts")
    public ApiResponse<List<Map<String, Object>>> depts(@RequestParam(defaultValue = "false") boolean tree,
                                                         @RequestParam(required = false) Integer status) {
        return ApiResponse.ok(directory.listDepts(tree, status));
    }

    @Operation(summary = "部门及全部子部门编码", description = "返回启用态部门集合（含自身），供 DEPT_AND_CHILD 数据范围展开。")
    @GetMapping("/depts/{deptCode}/sub-codes")
    public ApiResponse<List<String>> subCodes(@PathVariable String deptCode) {
        return ApiResponse.ok(directory.subDeptCodes(deptCode));
    }

    @Operation(summary = "检索人员", description = "可按 deptCode / roleCode / status / keyword 组合过滤；keyword 匹配账号、姓名、工号、邮箱、手机。")
    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> users(@RequestParam(required = false) String deptCode,
                                                         @RequestParam(required = false) String roleCode,
                                                         @RequestParam(required = false) Integer status,
                                                         @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(directory.listUsers(deptCode, roleCode, status, keyword));
    }

    @Operation(summary = "人员详情", description = "包含部门、岗位、角色、有效数据范围、可见部门编码集合与部门负责人。")
    @GetMapping("/users/{username}")
    public ApiResponse<Map<String, Object>> user(@PathVariable String username) {
        return ApiResponse.ok(directory.getUser(username));
    }

    @Operation(summary = "批量校验人员/角色/令牌", description = "支持 users+roles，也支持 tokens（username、role:CODE、group:CODE、dept:CODE）。")
    @PostMapping("/users/batch-check")
    public ApiResponse<Map<String, Object>> batchCheck(@RequestBody(required = false) OaDtos.BatchCheckReq req) {
        return ApiResponse.ok(directory.batchCheck(req));
    }

    @Operation(summary = "解析人员部门负责人", description = "本人为负责人或直接负责人停用时，沿部门祖先向上解析首个启用态负责人。")
    @GetMapping("/users/{username}/dept-leader")
    public ApiResponse<Map<String, Object>> deptLeader(@PathVariable String username) {
        return ApiResponse.ok(directory.resolveDeptLeader(username));
    }

    @Operation(summary = "角色目录", description = "返回角色、数据范围、自定义部门、成员账号与启用状态；status 可选。")
    @GetMapping("/roles")
    public ApiResponse<List<Map<String, Object>>> roles(@RequestParam(required = false) Integer status) {
        return ApiResponse.ok(directory.listRoles(status));
    }

    @Operation(summary = "岗位目录", description = "返回岗位编码、名称、排序与启用状态；status 可选。")
    @GetMapping("/positions")
    public ApiResponse<List<Map<String, Object>>> positions(@RequestParam(required = false) Integer status) {
        return ApiResponse.ok(directory.listPositions(status));
    }
}
