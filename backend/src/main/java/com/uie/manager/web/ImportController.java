package com.uie.manager.web;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.repository.ExperimentBranchRepository;
import com.uie.manager.repository.ExperimentVersionRepository;
import com.uie.manager.repository.HandoffTicketRepository;
import com.uie.manager.repository.ProjectRepository;
import com.uie.manager.service.AuthContext;
import com.uie.manager.support.FrontMatter;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * 批量导入：把一整棵 Markdown 文档树一次性灌进当前登录用户的数据空间。
 * 用于「从旧版迁移」和「初始化示例数据」。
 */
@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;
    private final HandoffTicketRepository ticketRepo;

    public ImportController(ProjectRepository projectRepo,
                            ExperimentVersionRepository versionRepo,
                            ExperimentBranchRepository branchRepo,
                            HandoffTicketRepository ticketRepo) {
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
        this.ticketRepo = ticketRepo;
    }

    /**
     * 请求体：
     * { "wipe": true, "projects": [ { slug, content, versions: [ { slug, content, branches: [ {slug, content} ] } ] } ] }
     */
    @PostMapping
    public Map<String, Object> importAll(@RequestBody Map<String, Object> body) {
        Long ownerId = AuthContext.ownerId();
        boolean wipe = Boolean.TRUE.equals(body.get("wipe"));
        int np = 0, nv = 0, nb = 0;

        if (wipe) {
            for (Project p : projectRepo.findByOwnerId(ownerId)) {
                for (ExperimentVersion v : versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId())) {
                    branchRepo.deleteByVersionId(v.getId());
                }
                versionRepo.deleteByProjectId(p.getId());
            }
            projectRepo.deleteByOwnerId(ownerId);
            ticketRepo.deleteByOwnerId(ownerId);
        }

        Object rawProjects = body.get("projects");
        if (!(rawProjects instanceof List<?> projects)) {
            return Map.of("ok", true, "projects", 0, "versions", 0, "branches", 0);
        }

        int order = 0;
        for (Object po : projects) {
            if (!(po instanceof Map<?, ?> pm)) continue;
            String slug = str(pm.get("slug"));
            String content = str(pm.get("content"));

            Project p = projectRepo.findByOwnerIdAndSlug(ownerId, slug).orElseGet(Project::new);
            p.setOwnerId(ownerId);
            p.setSlug(slug);
            p.setContent(content);
            p.setCreatedAt(p.getCreatedAt() == null ? Instant.now() : p.getCreatedAt());
            p.setUpdatedAt(Instant.now());
            applyMeta(p, content, ++order);
            p = projectRepo.save(p);
            np++;

            if (pm.get("versions") instanceof List<?> versions) {
                int vorder = 0;
                for (Object vo : versions) {
                    if (!(vo instanceof Map<?, ?> vm)) continue;
                    String vslug = str(vm.get("slug"));
                    String vcontent = str(vm.get("content"));

                    ExperimentVersion v = versionRepo.findByProjectIdAndSlug(p.getId(), vslug)
                            .orElseGet(ExperimentVersion::new);
                    v.setProjectId(p.getId());
                    v.setSlug(vslug);
                    v.setContent(vcontent);
                    v.setCreatedAt(v.getCreatedAt() == null ? Instant.now() : v.getCreatedAt());
                    v.setUpdatedAt(Instant.now());
                    applyVersionMeta(v, vcontent, ++vorder);
                    v = versionRepo.save(v);
                    nv++;

                    if (vm.get("branches") instanceof List<?> branches) {
                        int border = 0;
                        for (Object bo : branches) {
                            if (!(bo instanceof Map<?, ?> bm)) continue;
                            String bslug = str(bm.get("slug"));
                            String bcontent = str(bm.get("content"));

                            ExperimentBranch b = branchRepo.findByVersionIdAndSlug(v.getId(), bslug)
                                    .orElseGet(ExperimentBranch::new);
                            b.setVersionId(v.getId());
                            b.setSlug(bslug);
                            b.setContent(bcontent);
                            b.setDocPath("projects/" + slug + "/" + vslug + "/branches/" + bslug + ".md");
                            b.setCreatedAt(b.getCreatedAt() == null ? Instant.now() : b.getCreatedAt());
                            b.setUpdatedAt(Instant.now());
                            applyBranchMeta(b, bcontent, ++border);
                            branchRepo.save(b);
                            nb++;
                        }
                    }
                }
            }
        }

        return Map.of("ok", true, "projects", np, "versions", nv, "branches", nb);
    }

    private void applyMeta(Project p, String content, int order) {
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

    @PostMapping("/handoff")
    public Map<String, Object> importHandoff(@RequestBody Map<String, Object> body) {
        if (body.get("tickets") instanceof List<?> list) {
            return Map.of("ok", true, "count", list.size());
        }
        return Map.of("ok", true, "count", 0);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
