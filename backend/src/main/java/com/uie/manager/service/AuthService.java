package com.uie.manager.service;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.entity.User;
import com.uie.manager.repository.*;
import com.uie.manager.web.ApiException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 注册、登录与用户资料管理。密码使用 BCrypt 哈希存储，不保存明文。
 */
@Service
public class AuthService {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,20}$");

    public static final Map<String, String> ROLE_LABEL = Map.of(
            User.ROLE_ADMIN, "超级管理员",
            User.ROLE_MENTOR, "导师",
            User.ROLE_STUDENT, "学生"
    );

    private final UserRepository userRepo;
    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;
    private final HandoffTicketRepository ticketRepo;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(UserRepository userRepo, ProjectRepository projectRepo,
                       ExperimentVersionRepository versionRepo,
                       ExperimentBranchRepository branchRepo,
                       HandoffTicketRepository ticketRepo) {
        this.userRepo = userRepo;
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
        this.ticketRepo = ticketRepo;
    }

    /* ============================================================ */
    /* 注册 / 登录                                                   */
    /* ============================================================ */

    /** 公开注册：只允许注册为学生或导师；学生必须挂在一位有效导师名下。 */
    @Transactional
    public User register(Map<String, Object> body) {
        String role = str(body.get("role")).trim().toUpperCase();
        if (!User.ROLE_STUDENT.equals(role) && !User.ROLE_MENTOR.equals(role)) {
            throw ApiException.badRequest("角色只能选择学生或导师");
        }
        return doCreate(body, role, false);
    }

    /** 管理员创建账号：可以创建任意角色。 */
    @Transactional
    public User adminCreate(Map<String, Object> body) {
        String role = str(body.get("role")).trim().toUpperCase();
        if (!ROLE_LABEL.containsKey(role)) throw ApiException.badRequest("未知角色: " + role);
        return doCreate(body, role, true);
    }

    private User doCreate(Map<String, Object> body, String role, boolean allowAdmin) {
        String username = str(body.get("username")).trim();
        String password = str(body.get("password"));
        String displayName = str(body.get("displayName")).trim();
        String email = str(body.get("email")).trim();

        if (!USERNAME.matcher(username).matches()) {
            throw ApiException.badRequest("用户名需为 3~20 位字母、数字或下划线");
        }
        if (password.length() < 6 || password.length() > 64) {
            throw ApiException.badRequest("密码长度需为 6~64 位");
        }
        if (userRepo.existsByUsername(username)) {
            throw new ApiException(409, "conflict", "用户名 " + username + " 已被注册");
        }
        if (displayName.isEmpty()) displayName = username;
        if (displayName.length() > 30) throw ApiException.badRequest("显示名称过长");

        Long mentorId = null;
        if (User.ROLE_STUDENT.equals(role)) {
            mentorId = toLong(body.get("mentorId"));
            if (mentorId == null) throw ApiException.badRequest("学生注册必须选择一位导师");
            User mentor = userRepo.lockUser(mentorId)
                    .orElseThrow(() -> ApiException.badRequest("所选导师不存在"));
            if (!mentor.isMentor()) throw ApiException.badRequest("所选用户不是导师");
            if (!mentor.isEnabled()) throw ApiException.badRequest("所选导师已被停用");
        }

        User u = new User();
        u.setUsername(username);
        u.setPasswordHash(encoder.encode(password));
        u.setDisplayName(displayName);
        u.setRole(role);
        u.setMentorId(mentorId);
        u.setEmail(email);
        u.setEnabled(true);
        u.setCreatedAt(Instant.now());
        return userRepo.save(u);
    }

    @Transactional(readOnly = true)
    public User login(String username, String password) {
        User u = userRepo.findByUsername(username == null ? "" : username.trim()).orElse(null);
        if (u == null || !encoder.matches(password == null ? "" : password, u.getPasswordHash())) {
            throw new ApiException(401, "bad_credentials", "用户名或密码错误");
        }
        if (!u.isEnabled()) {
            throw new ApiException(403, "disabled", "账号已被停用，请联系管理员");
        }
        return u;
    }

    /** 注册页的导师下拉列表（公开接口，只返回必要字段）。 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listMentors() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (User u : userRepo.findByRoleAndEnabledTrueOrderByDisplayNameAsc(User.ROLE_MENTOR)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("displayName", u.getDisplayName());
            out.add(m);
        }
        return out;
    }

    /* ============================================================ */
    /* 资料视图与查看授权                                             */
    /* ============================================================ */

    public static String roleLabel(String role) {
        return ROLE_LABEL.getOrDefault(role, role);
    }

    public Map<String, Object> view(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("displayName", u.getDisplayName());
        m.put("role", u.getRole());
        m.put("roleLabel", roleLabel(u.getRole()));
        m.put("mentorId", u.getMentorId());
        String mentorName = "";
        if (u.getMentorId() != null) {
            mentorName = userRepo.findById(u.getMentorId())
                    .map(User::getDisplayName).orElse("");
        }
        m.put("mentorName", mentorName);
        m.put("email", u.getEmail() == null ? "" : u.getEmail());
        m.put("enabled", u.isEnabled());
        m.put("createdAt", u.getCreatedAt() == null ? null : u.getCreatedAt().toEpochMilli());
        return m;
    }

    /** 校验 actor 是否有权只读查看 targetId 的实验数据；返回目标用户。 */
    @Transactional(readOnly = true)
    public User assertCanView(User actor, Long targetId) {
        if (actor == null) throw new ApiException(401, "unauthorized", "请先登录");
        User target = userRepo.findById(targetId)
                .orElseThrow(() -> ApiException.notFound("用户 " + targetId));
        if (actor.getId().equals(target.getId())) return target;
        if (actor.isAdmin()) return target;
        if (actor.isMentor() && target.isStudent()
                && actor.getId().equals(target.getMentorId())) {
            return target;
        }
        throw new ApiException(403, "forbidden", "无权查看该用户的数据");
    }

    /** 统计某用户的数据规模（课题/版本/分支/工单数 + 最近更新时间）。 */
    @Transactional(readOnly = true)
    public Map<String, Object> stats(Long userId) {
        List<Project> projects = projectRepo.findByOwnerIdOrderByOrderNoAscTitleAsc(userId);
        int versions = 0, branches = 0;
        Instant last = null;
        for (Project p : projects) {
            if (p.getUpdatedAt() != null && (last == null || p.getUpdatedAt().isAfter(last))) last = p.getUpdatedAt();
            for (ExperimentVersion v : versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId())) {
                versions++;
                if (v.getUpdatedAt() != null && (last == null || v.getUpdatedAt().isAfter(last))) last = v.getUpdatedAt();
                List<ExperimentBranch> bs = branchRepo.findByVersionIdOrderByOrderNoAscTitleAsc(v.getId());
                branches += bs.size();
                for (ExperimentBranch b : bs) {
                    if (b.getUpdatedAt() != null && (last == null || b.getUpdatedAt().isAfter(last))) last = b.getUpdatedAt();
                }
            }
        }
        Map<String, Object> st = new LinkedHashMap<>();
        st.put("projects", projects.size());
        st.put("versions", versions);
        st.put("branches", branches);
        st.put("tickets", ticketRepo.countByOwnerId(userId));
        st.put("lastUpdated", last == null ? null : last.toEpochMilli());
        return st;
    }

    /* ============================================================ */
    /* 管理员操作                                                    */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAllUsers() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (User u : userRepo.findAllByOrderByIdAsc()) {
            Map<String, Object> m = view(u);
            m.put("stats", stats(u.getId()));
            out.add(m);
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listStudents(Long mentorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (User s : userRepo.findByMentorIdOrderByDisplayNameAsc(mentorId)) {
            Map<String, Object> m = view(s);
            m.put("stats", stats(s.getId()));
            out.add(m);
        }
        return out;
    }

    private Map<Long, User> accessRows(User admin, Long target, Long... mentors) {
        List<Long> ids = new ArrayList<>(List.of(admin.getId(), target));
        for (Long id : mentors) if (id != null) ids.add(id);
        Map<Long, User> rows = new LinkedHashMap<>();
        for (User user : userRepo.lockAccessRows(ids, target)) rows.put(user.getId(), user);
        // 等待其他管理员提交后，按库中最新身份重新鉴权。
        User actor = rows.get(admin.getId());
        if (actor == null || !actor.isAdmin() || !actor.isEnabled()) {
            throw new ApiException(403, "forbidden", "当前账号已没有管理权限");
        }
        if (!rows.containsKey(target)) throw ApiException.notFound("用户 " + target);
        return rows;
    }

    private Long requireMentor(Map<Long, User> rows, Long id, Long target) {
        User mentor = rows.get(id);
        if (mentor == null || !mentor.isMentor() || !mentor.isEnabled() || id.equals(target)) {
            throw ApiException.badRequest("请选择其他已启用的导师");
        }
        return id;
    }

    @Transactional
    public Map<String, Object> setRole(User admin, Long userId, Map<String, Object> body) {
        String role = str(body.get("role")).trim().toUpperCase(Locale.ROOT);
        if (!ROLE_LABEL.containsKey(role)) throw ApiException.badRequest("请选择有效身份");
        if (userId.equals(admin.getId())) throw ApiException.badRequest("不能修改自己的管理员身份");
        Long mentorId = toLong(body.get("mentorId"));
        Long transferId = toLong(body.get("transferMentorId"));
        Map<Long, User> rows = accessRows(admin, userId, mentorId, transferId);
        User u = rows.get(userId);
        if (body.containsKey("currentRole") && !u.getRole().equals(body.get("currentRole"))) {
            throw new ApiException(409, "role_changed", "该用户身份已变更，请刷新后重试");
        }
        Long nextMentor = User.ROLE_STUDENT.equals(role) ? requireMentor(rows, mentorId, userId) : null;
        if (u.isMentor() && !User.ROLE_MENTOR.equals(role)) {
            List<User> students = rows.values().stream().filter(s -> userId.equals(s.getMentorId())).toList();
            if (!students.isEmpty()) {
                if (transferId == null) throw ApiException.badRequest("请为名下学生指定接收导师");
                Long receiver = requireMentor(rows, transferId, userId);
                for (User student : students) student.setMentorId(receiver);
            }
        }
        // 操作人必须是另一个已启用的管理员，变更后始终保留管理员。
        u.setMentorId(nextMentor);
        u.setRole(role);
        return view(u);
    }

    @Transactional
    public Map<String, Object> setEnabled(User admin, Long userId, boolean enabled) {
        User u = accessRows(admin, userId).get(userId);
        if (u.getId().equals(admin.getId())) {
            throw ApiException.badRequest("不能停用当前登录的管理员账号");
        }
        u.setEnabled(enabled);
        userRepo.save(u);
        return view(u);
    }

    @Transactional
    public void resetPassword(Long userId, String newPassword) {
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 64) {
            throw ApiException.badRequest("密码长度需为 6~64 位");
        }
        User u = userRepo.lockUser(userId)
                .orElseThrow(() -> ApiException.notFound("用户 " + userId));
        u.setPasswordHash(encoder.encode(newPassword));
        userRepo.save(u);
    }

    /** 删除用户及其全部实验数据。管理员账号与仍有学生的导师不允许删除。 */
    @Transactional
    public void deleteUser(User admin, Long userId) {
        User u = accessRows(admin, userId).get(userId);
        if (u.getId().equals(admin.getId())) throw ApiException.badRequest("不能删除当前登录的账号");
        if (u.isAdmin()) throw ApiException.badRequest("不能删除管理员账号");
        if (u.isMentor() && userRepo.countByMentorId(u.getId()) > 0) {
            throw ApiException.badRequest("该导师名下仍有学生，请先调整学生归属");
        }
        // 级联清理：分支 → 版本 → 课题；工单
        for (Project p : projectRepo.findByOwnerId(u.getId())) {
            for (ExperimentVersion v : versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId())) {
                branchRepo.deleteByVersionId(v.getId());
            }
            versionRepo.deleteByProjectId(p.getId());
        }
        projectRepo.deleteByOwnerId(u.getId());
        ticketRepo.deleteByOwnerId(u.getId());
        userRepo.delete(u);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static Long toLong(Object o) {
        if (o == null) return null;
        try { return Long.valueOf(String.valueOf(o)); }
        catch (NumberFormatException e) { return null; }
    }
}
