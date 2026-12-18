package com.uie.manager;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uie.manager.entity.User;
import com.uie.manager.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:roles;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RoleManagementTest {
    @Autowired MockMvc api;
    @Autowired UserRepository users;
    @Autowired ObjectMapper json;

    private User user(String name) {
        return users.findByUsername(name).orElseThrow();
    }

    private MockHttpSession session(String name) {
        MockHttpSession s = new MockHttpSession();
        s.setAttribute("uid", user(name).getId());
        return s;
    }

    private void change(String actor, String target, Map<String, Object> data, int expected) throws Exception {
        api.perform(post("/api/admin/users/{id}/role", user(target).getId()).session(session(actor))
                        .contentType("application/json").content(json.writeValueAsBytes(data)))
                .andExpect(status().is(expected));
    }

    @Test
    void permissionsFollowRoleInSameSession() throws Exception {
        var student = session("wanghao");
        var mentorId = user("limin").getId();
        api.perform(get("/api/admin/users").session(student)).andExpect(status().isForbidden());
        change("admin", "wanghao", Map.of("role", "ADMIN"), 200);
        assertNull(user("wanghao").getMentorId());
        api.perform(get("/api/admin/users").session(student)).andExpect(status().isOk());
        change("admin", "wanghao", Map.of("role", "STUDENT", "mentorId", mentorId), 200);
        api.perform(get("/api/admin/users").session(student)).andExpect(status().isForbidden());
        api.perform(get("/api/tree").session(student)).andExpect(jsonPath("$.projects.length()").value(3));
        assertEquals(mentorId, user("wanghao").getMentorId());
    }

    @Test
    void protectsSelfAndRejectsInvalidOrStaleRequests() throws Exception {
        change("admin", "admin", Map.of("role", "MENTOR"), 400);
        change("wanghao", "wanghao", Map.of("role", "ADMIN"), 403);
        change("zhangwei", "wanghao", Map.of("role", "ADMIN"), 403);
        change("admin", "wanghao", Map.of("role", "ROOT"), 400);
        change("admin", "wanghao", Map.of("currentRole", "MENTOR", "role", "ADMIN"), 409);
        change("admin", "wanghao", Map.of("role", "STUDENT"), 400);
        change("admin", "wanghao", Map.of("role", "STUDENT", "mentorId", user("chenjing").getId()), 400);
        assertTrue(user("wanghao").isStudent());
        assertTrue(user("admin").isAdmin());
    }

    @Test
    void transferIncludesDisabledStudentsAndUpdatesViewingRights() throws Exception {
        Long old = user("limin").getId(), next = user("zhangwei").getId();
        Long student = user("liuyang").getId();
        change("admin", "limin", Map.of("role", "ADMIN"), 400);
        change("admin", "limin", Map.of("role", "STUDENT", "mentorId", old, "transferMentorId", next), 400);
        change("admin", "limin", Map.of("role", "STUDENT", "mentorId", next, "transferMentorId", old), 400);
        assertEquals(3, users.countByMentorId(old));
        change("admin", "limin", Map.of("role", "STUDENT", "mentorId", next, "transferMentorId", next), 200);
        assertEquals(0, users.countByMentorId(old));
        assertEquals(next, user("sunqi").getMentorId());
        assertFalse(user("sunqi").isEnabled());
        api.perform(get("/api/tree?asUserId=" + student).session(session("limin"))).andExpect(status().isForbidden());
        api.perform(get("/api/tree?asUserId=" + student).session(session("zhangwei"))).andExpect(status().isOk());
    }

    @Test
    void reassignmentAndDisabledMentor() throws Exception {
        Long next = user("limin").getId();
        change("admin", "wanghao", Map.of("role", "STUDENT", "mentorId", next), 200);
        assertEquals(next, user("wanghao").getMentorId());
        api.perform(post("/api/admin/users/{id}/enabled", next).session(session("admin"))
                .contentType("application/json").content("{\"enabled\":false}")).andExpect(status().isOk());
        change("admin", "chenjing", Map.of("role", "STUDENT", "mentorId", next), 400);
        change("admin", "sunqi", Map.of("role", "MENTOR"), 200);
        assertFalse(user("sunqi").isEnabled());
        api.perform(get("/api/mentor/students").session(session("sunqi"))).andExpect(status().isUnauthorized());
    }
}
