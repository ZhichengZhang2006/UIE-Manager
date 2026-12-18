package com.uie.manager.web;

import com.uie.manager.entity.User;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.AuthService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 导师视角：查看自己名下学生的实验进展概览。 */
@RestController
@RequestMapping("/api/mentor")
public class MentorController {

    private final AuthService auth;

    public MentorController(AuthService auth) {
        this.auth = auth;
    }

    @GetMapping("/students")
    public Map<String, Object> students() {
        User me = AuthContext.require();
        List<Map<String, Object>> list;
        if (me.isMentor()) {
            list = auth.listStudents(me.getId());
        } else if (me.isAdmin()) {
            list = new ArrayList<>();
            for (Map<String, Object> u : auth.listAllUsers()) {
                if (User.ROLE_STUDENT.equals(u.get("role"))) list.add(u);
            }
        } else {
            throw new ApiException(403, "forbidden", "只有导师或管理员可以查看学生列表");
        }
        return Map.of("students", list);
    }
}
