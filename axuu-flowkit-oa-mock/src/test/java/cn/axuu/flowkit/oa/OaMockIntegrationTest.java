package cn.axuu.flowkit.oa;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OaMockIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void seedDataAndHealthAreAvailable() throws Exception {
        mvc.perform(get("/api/oa/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok", is(true)))
                .andExpect(jsonPath("$.data.service", is("axuu-flowkit-oa-mock")))
                .andExpect(jsonPath("$.data.authRequired", is(false)))
                .andExpect(jsonPath("$.data.summary.activeEmployeeCount", is(12)))
                .andExpect(jsonPath("$.data.summary.deptCount", is(7)))
                .andExpect(jsonPath("$.data.summary.roleCount", is(7)));
    }

    @Test
    void departmentTreeAndSubCodesAreResolved() throws Exception {
        mvc.perform(get("/api/oa/depts").param("tree", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].deptCode", is("GROUP")))
                .andExpect(jsonPath("$.data[0].children[?(@.deptCode=='DIGITAL')].children[0].deptCode", hasItem("RD")));
        mvc.perform(get("/api/oa/depts/GROUP/sub-codes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasItem("RD")))
                .andExpect(jsonPath("$.data", hasItem("GRAIN")));
    }

    @Test
    void userDetailContainsRolesDataScopeAndLeader() throws Exception {
        mvc.perform(get("/api/oa/users/zhang"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username", is("zhang")))
                .andExpect(jsonPath("$.data.deptCode", is("RD")))
                .andExpect(jsonPath("$.data.dataScope", is("DEPT_AND_CHILD")))
                .andExpect(jsonPath("$.data.roles", hasItem("DEPT_MANAGER")))
                .andExpect(jsonPath("$.data.visibleDeptCodes", hasItem("RD")))
                .andExpect(jsonPath("$.data.deptLeader.leaderUser", is("wang")));
        mvc.perform(get("/api/oa/users/li/dept-leader"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resolved", is(true)))
                .andExpect(jsonPath("$.data.leaderUser", is("zhang")));
    }

    @Test
    void batchCheckReportsInactiveAndUnknownTargets() throws Exception {
        String body = """
                {"users":["zhang","former","ghost"],"roles":["DEPT_MANAGER","NO_ROLE"],
                 "tokens":["role:FINANCE_APPROVER","dept:GRAIN","zhang","ghost"]}
                """;
        mvc.perform(post("/api/oa/users/batch-check").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allValid", is(false)))
                .andExpect(jsonPath("$.data.invalidUsers", contains("former", "ghost")))
                .andExpect(jsonPath("$.data.invalidRoles", hasItem("NO_ROLE")));
    }

    @Test
    @Transactional
    void adminCrudMaintainsOrgAndCustomDataScope() throws Exception {
        mvc.perform(post("/api/oa/admin/depts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deptCode\":\"QA\",\"deptName\":\"质量保障部\",\"parentCode\":\"DIGITAL\",\"leaderUser\":\"li\",\"sort\":55,\"status\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ancestors", is("GROUP,DIGITAL")));

        mvc.perform(post("/api/oa/admin/roles").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"QA_APPROVER\",\"roleName\":\"质量审批人\",\"dataScope\":\"CUSTOM\",\"customDeptCodes\":[\"QA\"],\"sort\":90,\"status\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.dataScope", is("CUSTOM_DEPT")));

        mvc.perform(post("/api/oa/admin/employees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"qa1\",\"employeeNo\":\"E9001\",\"displayName\":\"测试QA\",\"deptCode\":\"QA\",\"positionCode\":\"engineer\",\"status\":1,\"roles\":[\"QA_APPROVER\"]}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/oa/users/qa1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dataScope", is("CUSTOM_DEPT")))
                .andExpect(jsonPath("$.data.visibleDeptCodes", hasItem("QA")));

        mvc.perform(delete("/api/oa/admin/employees/qa1")).andExpect(status().isOk());
        mvc.perform(delete("/api/oa/admin/roles/QA_APPROVER")).andExpect(status().isOk());
        mvc.perform(delete("/api/oa/admin/depts/QA")).andExpect(status().isOk());
    }
}
