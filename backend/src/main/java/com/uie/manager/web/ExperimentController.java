package com.uie.manager.web;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.ExperimentService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 课题 / 版本 / 分支的结构化 CRUD（只作用于当前登录用户自己的数据）。 */
@RestController
@RequestMapping("/api")
public class ExperimentController {

    private final ExperimentService service;

    public ExperimentController(ExperimentService service) {
        this.service = service;
    }

    private Long owner() {
        return AuthContext.ownerId();
    }

    /* ---------------- 课题 ---------------- */

    @GetMapping("/projects")
    public List<Map<String, Object>> listProjects() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Project p : service.listProjects(owner())) out.add(projectView(p));
        return out;
    }

    @GetMapping("/projects/{slug}")
    public Map<String, Object> getProject(@PathVariable String slug) {
        return projectView(service.getProject(owner(), slug));
    }

    @PostMapping("/projects")
    public Map<String, Object> createProject(@RequestBody Map<String, Object> b) {
        Project p = service.createProject(owner(),
                str(b.get("slug")), str(b.get("title")), str(b.get("summary")),
                str(b.get("status")), str(b.get("tags")), toInt(b.get("order")), str(b.get("content")));
        return projectView(p);
    }

    @PatchMapping("/projects/{slug}")
    public Map<String, Object> updateProject(@PathVariable String slug, @RequestBody Map<String, Object> b) {
        return projectView(service.updateProject(owner(), slug, b));
    }

    @DeleteMapping("/projects/{slug}")
    public Map<String, Object> deleteProject(@PathVariable String slug) {
        service.deleteProject(owner(), slug);
        return Map.of("ok", true);
    }

    /* ---------------- 版本 ---------------- */

    @GetMapping("/projects/{slug}/versions")
    public List<Map<String, Object>> listVersions(@PathVariable String slug) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExperimentVersion v : service.listVersions(owner(), slug)) out.add(versionView(v));
        return out;
    }

    @PostMapping("/projects/{slug}/versions")
    public Map<String, Object> createVersion(@PathVariable String slug, @RequestBody Map<String, Object> b) {
        ExperimentVersion v = service.createVersion(owner(), slug, str(b.get("slug")), str(b.get("title")),
                str(b.get("summary")), str(b.get("status")), toInt(b.get("order")), str(b.get("content")));
        return versionView(v);
    }

    @PatchMapping("/projects/{slug}/versions/{vslug}")
    public Map<String, Object> updateVersion(@PathVariable String slug, @PathVariable String vslug,
                                             @RequestBody Map<String, Object> b) {
        return versionView(service.updateVersion(owner(), slug, vslug, b));
    }

    @DeleteMapping("/projects/{slug}/versions/{vslug}")
    public Map<String, Object> deleteVersion(@PathVariable String slug, @PathVariable String vslug) {
        service.deleteVersion(owner(), slug, vslug);
        return Map.of("ok", true);
    }

    /* ---------------- 分支 ---------------- */

    @GetMapping("/projects/{slug}/versions/{vslug}/branches")
    public List<Map<String, Object>> listBranches(@PathVariable String slug, @PathVariable String vslug) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExperimentBranch b : service.listBranches(owner(), slug, vslug)) out.add(branchView(b));
        return out;
    }

    @PostMapping("/projects/{slug}/versions/{vslug}/branches")
    public Map<String, Object> createBranch(@PathVariable String slug, @PathVariable String vslug,
                                            @RequestBody Map<String, Object> b) {
        ExperimentBranch br = service.createBranch(owner(), slug, vslug, str(b.get("slug")), str(b.get("title")),
                str(b.get("summary")), str(b.get("status")), toInt(b.get("order")),
                str(b.get("content")), b);
        return branchView(br);
    }

    @PatchMapping("/projects/{slug}/versions/{vslug}/branches/{bslug}")
    public Map<String, Object> updateBranch(@PathVariable String slug, @PathVariable String vslug,
                                            @PathVariable String bslug, @RequestBody Map<String, Object> b) {
        return branchView(service.updateBranch(owner(), slug, vslug, bslug, b));
    }

    @DeleteMapping("/projects/{slug}/versions/{vslug}/branches/{bslug}")
    public Map<String, Object> deleteBranch(@PathVariable String slug, @PathVariable String vslug,
                                            @PathVariable String bslug) {
        service.deleteBranch(owner(), slug, vslug, bslug);
        return Map.of("ok", true);
    }

    /* ---------------- 视图 ---------------- */

    private Map<String, Object> projectView(Project p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slug", p.getSlug());
        m.put("title", p.getTitle());
        m.put("summary", p.getSummary());
        m.put("status", p.getStatus());
        m.put("order", p.getOrderNo());
        m.put("tags", splitTags(p.getTags()));
        m.put("date", p.getDate());
        m.put("content", p.getContent());
        m.put("updatedAt", p.getUpdatedAt() == null ? 0L : p.getUpdatedAt().toEpochMilli());
        return m;
    }

    private Map<String, Object> versionView(ExperimentVersion v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", v.getId());
        m.put("slug", v.getSlug());
        m.put("title", v.getTitle());
        m.put("summary", v.getSummary());
        m.put("status", v.getStatus());
        m.put("order", v.getOrderNo());
        m.put("tags", splitTags(v.getTags()));
        m.put("date", v.getDate());
        m.put("content", v.getContent());
        m.put("updatedAt", v.getUpdatedAt() == null ? 0L : v.getUpdatedAt().toEpochMilli());
        return m;
    }

    private Map<String, Object> branchView(ExperimentBranch b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", b.getId());
        m.put("slug", b.getSlug());
        m.put("title", b.getTitle());
        m.put("summary", b.getSummary());
        m.put("status", b.getStatus());
        m.put("order", b.getOrderNo());
        m.put("tags", splitTags(b.getTags()));
        m.put("date", b.getDate());
        m.put("from", b.getSource());
        m.put("dataset", b.getDataset());
        m.put("seed", b.getSeed());
        m.put("owner", b.getOwner());
        m.put("metrics", com.uie.manager.service.DocumentService.parseMetrics(b.getMetrics()));
        m.put("path", b.getDocPath());
        m.put("content", b.getContent());
        m.put("updatedAt", b.getUpdatedAt() == null ? 0L : b.getUpdatedAt().toEpochMilli());
        return m;
    }

    private static List<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String t : tags.split(",")) if (!t.isBlank()) out.add(t.trim());
        return out;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static Integer toInt(Object o) {
        if (o == null || String.valueOf(o).isEmpty()) return null;
        try { return (int) Double.parseDouble(String.valueOf(o)); }
        catch (NumberFormatException e) { return null; }
    }
}
