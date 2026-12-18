package com.uie.manager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uie.manager.entity.*;
import com.uie.manager.repository.*;
import com.uie.manager.support.FrontMatter;
import com.uie.manager.support.Texts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动时把示例数据灌进数据库：
 * <ol>
 *   <li>用户（管理员 / 导师 / 学生，密码 BCrypt 加密）</li>
 *   <li>每个用户自己的课题 → 版本 → 分支文档</li>
 *   <li>中转站示例工单</li>
 * </ol>
 * 只有在库为空时才执行，不会覆盖用户已经编辑过的内容。
 */
@Component
public class SeedLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedLoader.class);

    private final UserRepository userRepo;
    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;
    private final HandoffTicketRepository ticketRepo;
    private final ObjectMapper mapper = new ObjectMapper();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public SeedLoader(UserRepository userRepo,
                      ProjectRepository projectRepo,
                      ExperimentVersionRepository versionRepo,
                      ExperimentBranchRepository branchRepo,
                      HandoffTicketRepository ticketRepo) {
        this.userRepo = userRepo;
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
        this.ticketRepo = ticketRepo;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepo.count() > 0 || projectRepo.count() > 0) {
            log.info("数据库已有数据（{} 用户 / {} 课题），跳过示例数据装载", userRepo.count(), projectRepo.count());
            return;
        }
        ClassPathResource res = new ClassPathResource("seed/experiments.json");
        if (!res.exists()) {
            log.info("未找到示例数据文件，跳过");
            return;
        }
        try (InputStream in = res.getInputStream()) {
            Map<?, ?> root = mapper.readValue(in, Map.class);
            int[] n = importAll(root);
            log.info("示例数据装载完成：{} 用户，{} 课题，{} 版本，{} 分支，{} 工单",
                    n[0], n[1], n[2], n[3], n[4]);
        } catch (Exception e) {
            log.warn("示例数据装载失败：{}", e.getMessage());
        }
    }

    /** @return [users, projects, versions, branches, tickets] */
    private int[] importAll(Map<?, ?> root) {
        Map<String, User> users = new HashMap<>();
        int nu = 0, np = 0, nv = 0, nb = 0, nt = 0;

        // ---------- 1. 用户 ----------
        if (root.get("users") instanceof List<?> list) {
            // 先建管理员与导师，再建学生（学生需要引用导师）
            for (Object uo : list) {
                if (!(uo instanceof Map<?, ?> um)) continue;
                String role = str(um.get("role"));
                if (User.ROLE_STUDENT.equals(role)) continue;
                users.put(str(um.get("username")), createUser(um, null));
                nu++;
            }
            for (Object uo : list) {
                if (!(uo instanceof Map<?, ?> um)) continue;
                if (!User.ROLE_STUDENT.equals(str(um.get("role")))) continue;
                User mentor = users.get(str(um.get("mentor")));
                users.put(str(um.get("username")), createUser(um, mentor == null ? null : mentor.getId()));
                nu++;
            }
        }

        // ---------- 2. 课题 → 版本 → 分支 ----------
        if (root.get("projects") instanceof List<?> projects) {
            int porder = 0;
            for (Object po : projects) {
                if (!(po instanceof Map<?, ?> pm)) continue;
                User owner = users.get(str(pm.get("owner")));
                if (owner == null) {
                    log.warn("示例课题 {} 的 owner 不存在，跳过", pm.get("slug"));
                    continue;
                }
                String slug = str(pm.get("slug"));
                String content = str(pm.get("content"));

                Project p = new Project();
                p.setOwnerId(owner.getId());
                p.setSlug(slug);
                p.setContent(content);
                p.setCreatedAt(Instant.now());
                p.setUpdatedAt(Instant.now());
                applyProjectMeta(p, content, ++porder);
                p = projectRepo.save(p);
                np++;

                if (pm.get("versions") instanceof List<?> versions) {
                    int vorder = 0;
                    for (Object vo : versions) {
                        if (!(vo instanceof Map<?, ?> vm)) continue;
                        ExperimentVersion v = new ExperimentVersion();
                        v.setProjectId(p.getId());
                        v.setSlug(str(vm.get("slug")));
                        v.setContent(str(vm.get("content")));
                        v.setCreatedAt(Instant.now());
                        v.setUpdatedAt(Instant.now());
                        applyVersionMeta(v, v.getContent(), ++vorder);
                        v = versionRepo.save(v);
                        nv++;

                        if (vm.get("branches") instanceof List<?> branches) {
                            int border = 0;
                            for (Object bo : branches) {
                                if (!(bo instanceof Map<?, ?> bm)) continue;
                                ExperimentBranch b = new ExperimentBranch();
                                b.setVersionId(v.getId());
                                b.setSlug(str(bm.get("slug")));
                                b.setContent(str(bm.get("content")));
                                b.setDocPath("projects/" + slug + "/" + v.getSlug()
                                        + "/branches/" + b.getSlug() + ".md");
                                b.setCreatedAt(Instant.now());
                                b.setUpdatedAt(Instant.now());
                                applyBranchMeta(b, b.getContent(), ++border);
                                branchRepo.save(b);
                                nb++;
                            }
                        }
                    }
                }
            }
        }

        // ---------- 3. 中转站工单 ----------
        if (root.get("tickets") instanceof List<?> tickets) {
            for (Object to : tickets) {
                if (!(to instanceof Map<?, ?> tm)) continue;
                User owner = users.get(str(tm.get("owner")));
                if (owner == null) continue;
                String model = str(tm.get("model"));
                String branch = str(tm.get("branch"));
                Object so = tm.get("seq");
                int seq = so == null ? 1 : (int) Double.parseDouble(String.valueOf(so));
                String ticket = model + "__" + branch + "__" + String.format("%03d", seq);

                HandoffTicket t = new HandoffTicket();
                t.setOwnerId(owner.getId());
                t.setTicket(ticket);
                t.setModel(model);
                t.setBranch(branch);
                t.setBranchPath(str(tm.get("branchPath")));
                t.setSeq(seq);
                String status = str(tm.get("status"));
                t.setStatus(status.isEmpty() ? "TO_DESKTOP" : status);
                t.setArchived(Boolean.parseBoolean(String.valueOf(tm.get("archived"))));
                String plan = str(tm.get("plan"));
                String report = str(tm.get("report"));
                String review = str(tm.get("review"));
                if (!plan.isEmpty()) {
                    t.setPlan(plan);
                    t.setPlanHash(Texts.planHash(plan));
                }
                if (!report.isEmpty()) t.setReport(report);
                if (!review.isEmpty()) {
                    t.setReview(review);
                    t.setReviewHash(Texts.planHash(review));
                }
                t.setCreatedAt(Instant.now());
                t.setUpdatedAt(Instant.now());
                ticketRepo.save(t);
                nt++;
            }
        }

        return new int[]{nu, np, nv, nb, nt};
    }

    private User createUser(Map<?, ?> um, Long mentorId) {
        User u = new User();
        u.setUsername(str(um.get("username")));
        u.setPasswordHash(encoder.encode(str(um.get("password"))));
        u.setDisplayName(str(um.get("displayName")).isEmpty() ? u.getUsername() : str(um.get("displayName")));
        u.setRole(str(um.get("role")));
        u.setMentorId(mentorId);
        u.setEmail(str(um.get("email")));
        Object en = um.get("enabled");
        u.setEnabled(en == null || Boolean.parseBoolean(String.valueOf(en)));
        u.setCreatedAt(Instant.now());
        return userRepo.save(u);
    }

    private void applyProjectMeta(Project p, String content, int order) {
        Map<String, Object> m = FrontMatter.parse(content).meta();
        p.setTitle(FrontMatter.str(m, "title", p.getSlug()));
        p.setSummary(FrontMatter.str(m, "summary", ""));
        p.setStatus(FrontMatter.str(m, "status", "active"));
        p.setOrderNo(FrontMatter.intVal(m, "order", order));
        p.setDate(FrontMatter.str(m, "date", ""));
        p.setTags(String.join(",", FrontMatter.list(m, "tags")));
    }

    private void applyVersionMeta(ExperimentVersion v, String content, int order) {
        Map<String, Object> m = FrontMatter.parse(content).meta();
        v.setTitle(FrontMatter.str(m, "title", v.getSlug()));
        v.setSummary(FrontMatter.str(m, "summary", ""));
        v.setStatus(FrontMatter.str(m, "status", "active"));
        v.setOrderNo(FrontMatter.intVal(m, "order", order));
        v.setDate(FrontMatter.str(m, "date", ""));
        v.setTags(String.join(",", FrontMatter.list(m, "tags")));
    }

    private void applyBranchMeta(ExperimentBranch b, String content, int order) {
        Map<String, Object> m = FrontMatter.parse(content).meta();
        b.setTitle(FrontMatter.str(m, "title", b.getSlug()));
        b.setSummary(FrontMatter.str(m, "summary", ""));
        b.setStatus(FrontMatter.str(m, "status", "active"));
        b.setOrderNo(FrontMatter.intVal(m, "order", order));
        b.setDate(FrontMatter.str(m, "date", ""));
        b.setTags(String.join(",", FrontMatter.list(m, "tags")));
        b.setSource(FrontMatter.str(m, "from", ""));
        b.setDataset(FrontMatter.str(m, "dataset", ""));
        b.setSeed(FrontMatter.str(m, "seed", ""));
        b.setOwner(FrontMatter.str(m, "owner", ""));
        if (m.get("metrics") instanceof Map<?, ?> mm) {
            StringBuilder sb = new StringBuilder();
            mm.forEach((k, val) -> {
                if (sb.length() > 0) sb.append(';');
                sb.append(k).append(':').append(val);
            });
            b.setMetrics(sb.toString());
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
