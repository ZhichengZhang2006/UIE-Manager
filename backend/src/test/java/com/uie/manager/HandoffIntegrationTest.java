package com.uie.manager;

import com.uie.manager.service.HandoffService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class HandoffIntegrationTest {

    private static final Long OWNER = 1001L;

    @Autowired
    HandoffService handoff;

    @Test
    @DisplayName("前端通过 branchRef.path 建档后可按分支路径查到回合，并带回验身结果")
    void createRoundWithBranchRef() {
        String path = "projects/demo/v1/branches/b1.md";
        Map<String, Object> created = handoff.createTicket(OWNER, Map.of(
                "model", "demo",
                "branch", "b1",
                "branchRef", Map.of("path", path),
                "plan", "## 方案\n\n先跑基线。"
        ));
        String ticket = String.valueOf(created.get("ticket"));
        assertEquals(path, created.get("branchPath"));
        assertEquals("TO_DESKTOP", created.get("status"));

        List<Map<String, Object>> tickets = handoff.listByBranch(OWNER, "demo", null, path);
        assertEquals(1, tickets.size());
        assertEquals(ticket, tickets.get(0).get("ticket"));

        Map<String, Object> detail = handoff.getTicket(OWNER, ticket, false);
        assertTrue(detail.get("verify") instanceof Map<?, ?>);
        assertEquals("none", ((Map<?, ?>) detail.get("verify")).get("state"));

        handoff.intake(OWNER, Map.of(
                "ticket", ticket,
                "slot", "report",
                "text", "---\ntitle: 报告\nplan_hash: bad-hash\n---\n\n报告正文"
        ));
        Map<String, Object> after = handoff.getTicket(OWNER, ticket, false);
        assertEquals("mismatch", ((Map<?, ?>) after.get("verify")).get("state"));
    }
}
