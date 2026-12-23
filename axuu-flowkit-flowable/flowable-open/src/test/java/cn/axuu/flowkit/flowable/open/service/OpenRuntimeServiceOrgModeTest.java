package cn.axuu.flowkit.flowable.open.service;

import cn.axuu.flowkit.flowable.open.engine.OpenEngineAdapter;
import cn.axuu.flowkit.flowable.open.org.OpenOrgRouter;
import cn.axuu.flowkit.flowable.open.org.OrgDirectoryProvider;
import cn.axuu.flowkit.flowable.open.security.OpenContext;
import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import cn.axuu.flowkit.flowable.open.store.OpenStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenRuntimeServiceOrgModeTest {
    @Test
    void publicOaModeUsesRoutedDirectoryForStartAndTodo() {
        OpenStore store = mock(OpenStore.class);
        OpenEngineAdapter engine = mock(OpenEngineAdapter.class);
        OpenOrgRouter router = mock(OpenOrgRouter.class);
        OrgDirectoryProvider directory = mock(OrgDirectoryProvider.class);
        when(router.isManaged()).thenReturn(true);
        when(router.shouldValidateOnStart()).thenReturn(false);
        when(router.resolve(any(OpenContext.class))).thenReturn(directory);
        when(directory.resolveUserDept(null, "zhang")).thenReturn("RD");
        when(directory.resolveActiveDeptLeader(null, "zhang")).thenReturn("wang");
        when(directory.resolveUserGroups(null, "zhang")).thenReturn(List.of("DEPT_MANAGER", "dept-RD"));
        when(engine.latestActiveDef("leave", null)).thenReturn(new OpenEngineAdapter.DefInfo("def-1", "leave", "请假", 1));
        when(engine.startProcess(eq("def-1"), eq("BK-1"), anyMap()))
                .thenReturn(new OpenEngineAdapter.StartedInfo("pid-1", "def-1", "请假"));
        when(engine.engineName()).thenReturn("flowable");
        when(engine.todoTasks("zhang", List.of("DEPT_MANAGER", "dept-RD"))).thenReturn(List.of());
        when(store.pendingSignParentIds()).thenReturn(Set.of());

        OpenRuntimeService service = new OpenRuntimeService(store, engine, router, new ObjectMapper());
        try {
            OpenContext.set(1L, "crm", "dev", null, OpenOrgMode.PUBLIC_OA, null, "server", "zhang", "instance:start");
            Object started = service.start(null, Map.of("processKey", "leave", "businessKey", "BK-1"));
            assertTrue(started instanceof Map);
            verify(directory).assertUserValid(null, "zhang", "发起流程");
            verify(directory).resolveUserDept(null, "zhang");
            verify(directory).resolveActiveDeptLeader(null, "zhang");
            verify(engine).startProcess(eq("def-1"), eq("BK-1"), anyMap());

            OpenContext.set(1L, "crm", "dev", null, OpenOrgMode.PUBLIC_OA, null, "server", "zhang", "task:query");
            assertTrue(service.todo(null).isEmpty());
            verify(directory).resolveUserGroups(null, "zhang");
            verify(engine).todoTasks("zhang", List.of("DEPT_MANAGER", "dept-RD"));
        } finally {
            OpenContext.clear();
            service.shutdown();
        }
    }
}
