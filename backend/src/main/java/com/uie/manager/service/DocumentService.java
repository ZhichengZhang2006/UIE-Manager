package com.uie.manager.service;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.repository.ExperimentBranchRepository;
import com.uie.manager.repository.ExperimentVersionRepository;
import com.uie.manager.repository.ProjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 目录树装配 + 文档读写 + 全文搜索。
 * 所有操作都按 ownerId 做数据隔离：user 只能看到/修改自己的数据。
 */
@Service
public class DocumentService {

    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;
    private final ExperimentService experimentService;

    public DocumentService(ProjectRepository projectRepo,
                           ExperimentVersionRepository versionRepo,
                           ExperimentBranchRepository branchRepo,
                           ExperimentService experimentService) {
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
        this.experimentService = experimentService;
    }

    /* ============================================================ */
    /* 目录树                                                        */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public Map<String, Object> buildTree(Long ownerId) {
        List<Project> projects = projectRepo.findByOwnerIdOrderByOrderNoAscTitleAsc(ownerId);
        List<Map<String, Object>> outProjects = new ArrayList<>();

        for (Project p : projects) {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("slug", p.getSlug());
            pm.put("title", nz(p.getTitle(), p.getSlug()));
            pm.put("order", p.getOrderNo() == null ? 999 : p.getOrderNo());
            pm.put("status", nz(p.getStatus(), "active"));
            pm.put("summary", nz(p.getSummary(), ""));
            pm.put("tags", splitTags(p.getTags()));
            pm.put("date", nz(p.getDate(), ""));
            pm.put("metrics", Map.of());
            pm.put("path", "projects/" + p.getSlug() + "/project.md");

            List<ExperimentVersion> versions = versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId());
            List<Map<String, Object>> outVersions = new ArrayList<>();
            for (ExperimentVersion v : versions) {
                Map<String, Object> vm = new LinkedHashMap<>();
                vm.put("slug", v.getSlug());
                vm.put("title", nz(v.getTitle(), v.getSlug()));
                vm.put("order", v.getOrderNo() == null ? 999 : v.getOrderNo());
                vm.put("status", nz(v.getStatus(), "active"));
                vm.put("summary", nz(v.getSummary(), ""));
                vm.put("tags", splitTags(v.getTags()));
                vm.put("date", nz(v.getDate(), ""));
                vm.put("metrics", Map.of());
                vm.put("path", "projects/" + p.getSlug() + "/" + v.getSlug() + "/version.md");

                List<ExperimentBranch> branches =
                        branchRepo.findByVersionIdOrderByOrderNoAscTitleAsc(v.getId());
                List<Map<String, Object>> outBranches = new ArrayList<>();
                for (ExperimentBranch b : branches) {
                    Map<String, Object> bm = new LinkedHashMap<>();
                    bm.put("slug", b.getSlug());
                    bm.put("title", nz(b.getTitle(), b.getSlug()));
                    bm.put("order", b.getOrderNo() == null ? 999 : b.getOrderNo());
                    bm.put("status", nz(b.getStatus(), "active"));
                    bm.put("summary", nz(b.getSummary(), ""));
                    bm.put("tags", splitTags(b.getTags()));
                    bm.put("date", nz(b.getDate(), ""));
                    bm.put("from", nz(b.getSource(), ""));
                    bm.put("owner", nz(b.getOwner(), ""));
                    bm.put("dataset", nz(b.getDataset(), ""));
                    bm.put("seed", nz(b.getSeed(), ""));
                    bm.put("note", "");
                    bm.put("metrics", parseMetrics(b.getMetrics()));
                    bm.put("path", nz(b.getDocPath(), defaultBranchPath(p.getSlug(), v.getSlug(), b.getSlug())));
                    outBranches.add(bm);
                }
                vm.put("branches", outBranches);
                outVersions.add(vm);
            }
            pm.put("versions", outVersions);
            outProjects.add(pm);
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("projects", outProjects);
        root.put("generatedAt", System.currentTimeMillis());
        return root;
    }

    private String defaultBranchPath(String p, String v, String b) {
        return "projects/" + p + "/" + v + "/branches/" + b + ".md";
    }

    private static String nz(String v, String def) {
        return (v == null || v.isEmpty()) ? def : v;
    }

    private static List<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String t : tags.split(",")) {
            String s = t.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /** "PSNR:30.02;SSIM:0.936" -> {PSNR: "30.02", SSIM: "0.936"} */
    public static Map<String, Object> parseMetrics(String raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return m;
        for (String part : raw.split(";")) {
            int i = part.indexOf(':');
            if (i <= 0) continue;
            String k = part.substring(0, i).trim().replace("\"", "");
            String v = part.substring(i + 1).trim().replace("\"", "");
            if (!k.isEmpty() && !v.isEmpty()) m.put(k, v);
        }
        return m;
    }

    public static String joinMetrics(Map<String, Object> metrics) {
        if (metrics == null || metrics.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> e : metrics.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        return sb.toString();
    }

    /* ============================================================ */
    /* 文档读取                                                      */
    /* ============================================================ */

    /** 按逻辑路径读文档，返回 path/content/mtime。仅能读取 ownerId 自己的数据。 */
    @Transactional(readOnly = true)
    public Map<String, Object> readDoc(Long ownerId, String path) {
        DocRef ref = resolve(ownerId, path);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("path", ref.path());
        out.put("content", ref.content());
        out.put("mtime", ref.mtimeMillis());
        return out;
    }

    @Transactional(readOnly = true)
    public boolean docExists(Long ownerId, String path) {
        try {
            resolve(ownerId, path);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public record DocRef(String path, String content, long mtimeMillis) {}

    /** 把 projects/<p>[/<v>[/branches/<b>.md]] 映射到实体，并校验归属。 */
    @Transactional(readOnly = true)
    public DocRef resolve(Long ownerId, String rawPath) {
        String path = normalizePath(rawPath);
        String[] seg = path.split("/");
        if (seg.length < 2 || !"projects".equals(seg[0])) {
            throw com.uie.manager.web.ApiException.badRequest("非法路径: " + rawPath);
        }
        String pSlug = seg[1];
        Project p = projectRepo.findByOwnerIdAndSlug(ownerId, pSlug)
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("课题 " + pSlug));

        // projects/<p>/project.md
        if (seg.length == 3 && "project.md".equals(seg[2])) {
            return new DocRef(path, p.getContent() == null ? "" : p.getContent(), toMillis(p.getUpdatedAt()));
        }
        if (seg.length < 3) throw com.uie.manager.web.ApiException.notFound("文档 " + path);

        String vSlug = seg[2];
        ExperimentVersion v = versionRepo.findByProjectIdAndSlug(p.getId(), vSlug)
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("版本 " + vSlug));

        // projects/<p>/<v>/version.md
        if (seg.length == 4 && "version.md".equals(seg[3])) {
            return new DocRef(path, v.getContent() == null ? "" : v.getContent(), toMillis(v.getUpdatedAt()));
        }

        // projects/<p>/<v>/branches/<b>.md
        String bSlug;
        if (seg.length == 5 && "branches".equals(seg[3])) {
            bSlug = stripMd(seg[4]);
        } else if (seg.length == 4) {
            bSlug = stripMd(seg[3]);
        } else {
            throw com.uie.manager.web.ApiException.notFound("文档 " + path);
        }

        ExperimentBranch b = branchRepo.findByVersionIdAndSlug(v.getId(), bSlug)
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("分支 " + bSlug));
        return new DocRef(path, b.getContent() == null ? "" : b.getContent(), toMillis(b.getUpdatedAt()));
    }

    private static long toMillis(java.time.Instant i) {
        return i == null ? 0L : i.toEpochMilli();
    }

    private static String stripMd(String s) {
        return s.endsWith(".md") ? s.substring(0, s.length() - 3) : s;
    }

    public static String normalizePath(String p) {
        if (p == null) return "";
        String s = p.replace('\\', '/').trim();
        while (s.startsWith("/")) s = s.substring(1);
        s = s.replaceAll("/{2,}", "/");
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /* ============================================================ */
    /* 文档写入（新建课题/版本/分支也走这里，自动补齐缺失的上级节点）   */
    /* ============================================================ */

    @Transactional
    public Map<String, Object> writeDoc(Long ownerId, String rawPath, String content) {
        String path = normalizePath(rawPath);
        String[] seg = path.split("/");
        if (seg.length < 3 || !"projects".equals(seg[0])) {
            throw com.uie.manager.web.ApiException.badRequest("非法路径: " + rawPath);
        }
        String pSlug = seg[1];
        Project p = projectRepo.findByOwnerIdAndSlug(ownerId, pSlug).orElse(null);

        if (seg.length == 3 && "project.md".equals(seg[2])) {
            if (p == null) {
                p = experimentService.createProject(ownerId, pSlug, pSlug, "", "active", "", null, content);
                return Map.of("ok", true, "path", path, "mtime", toMillis(p.getUpdatedAt()));
            }
            experimentService.saveProjectContent(p, content);
            return Map.of("ok", true, "path", path, "mtime", toMillis(p.getUpdatedAt()));
        }
        if (p == null) {
            throw com.uie.manager.web.ApiException.notFound("课题 " + pSlug);
        }

        String vSlug = seg[2];
        ExperimentVersion v = versionRepo.findByProjectIdAndSlug(p.getId(), vSlug).orElse(null);

        if (seg.length == 4 && "version.md".equals(seg[3])) {
            if (v == null) {
                v = experimentService.createVersion(ownerId, p.getSlug(), vSlug, vSlug, "", "active", null, content);
                return Map.of("ok", true, "path", path, "mtime", toMillis(v.getUpdatedAt()));
            }
            experimentService.saveVersionContent(v, content);
            return Map.of("ok", true, "path", path, "mtime", toMillis(v.getUpdatedAt()));
        }
        if (v == null) {
            throw com.uie.manager.web.ApiException.notFound("版本 " + vSlug);
        }

        String bSlug = (seg.length == 5 && "branches".equals(seg[3])) ? stripMd(seg[4]) : stripMd(seg[3]);
        ExperimentBranch b = branchRepo.findByVersionIdAndSlug(v.getId(), bSlug).orElse(null);
        if (b == null) {
            b = experimentService.createBranch(ownerId, p.getSlug(), v.getSlug(), bSlug, bSlug, "", "active", null, content, null);
            return Map.of("ok", true, "path", path, "mtime", toMillis(b.getUpdatedAt()));
        }
        experimentService.saveBranchContent(b, content);
        return Map.of("ok", true, "path", path, "mtime", toMillis(b.getUpdatedAt()));
    }

    @Transactional
    public void deleteDoc(Long ownerId, String rawPath) {
        String path = normalizePath(rawPath);
        String[] seg = path.split("/");
        if (seg.length == 4 && "version.md".equals(seg[3])) {
            throw com.uie.manager.web.ApiException.badRequest("版本说明不能单独删除，请删除整个版本");
        }
        if (seg.length == 3 && "project.md".equals(seg[2])) {
            throw com.uie.manager.web.ApiException.badRequest("课题说明不能单独删除，请删除整个课题");
        }
        if (seg.length < 3) throw com.uie.manager.web.ApiException.badRequest("非法路径: " + rawPath);

        Project p = projectRepo.findByOwnerIdAndSlug(ownerId, seg[1])
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("课题 " + seg[1]));
        ExperimentVersion v = versionRepo.findByProjectIdAndSlug(p.getId(), seg[2])
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("版本 " + seg[2]));
        String bSlug = (seg.length == 5 && "branches".equals(seg[3])) ? stripMd(seg[4]) : stripMd(seg[3]);
        ExperimentBranch b = branchRepo.findByVersionIdAndSlug(v.getId(), bSlug)
                .orElseThrow(() -> com.uie.manager.web.ApiException.notFound("分支 " + bSlug));
        branchRepo.delete(b);
    }

    /* ============================================================ */
    /* 搜索                                                          */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public List<Map<String, Object>> search(Long ownerId, String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return List.of();
        String needle = q.toLowerCase();
        List<Map<String, Object>> hits = new ArrayList<>();

        for (Project p : projectRepo.findByOwnerIdOrderByOrderNoAscTitleAsc(ownerId)) {
            String body = p.getContent() == null ? "" : p.getContent();
            String title = p.getTitle() == null ? p.getSlug() : p.getTitle();
            List<String> sn = snippets(body, needle);
            if (!sn.isEmpty() || title.toLowerCase().contains(needle)) {
                hits.add(hit("projects/" + p.getSlug() + "/project.md", title, "课题说明", sn));
            }
            for (ExperimentVersion v : versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId())) {
                String vbody = v.getContent() == null ? "" : v.getContent();
                String vtitle = v.getTitle() == null ? v.getSlug() : v.getTitle();
                List<String> vsn = snippets(vbody, needle);
                if (!vsn.isEmpty() || vtitle.toLowerCase().contains(needle)) {
                    hits.add(hit("projects/" + p.getSlug() + "/" + v.getSlug() + "/version.md", vtitle,
                            p.getTitle() + " · 版本说明", vsn));
                }
                for (ExperimentBranch b : branchRepo.findByVersionIdOrderByOrderNoAscTitleAsc(v.getId())) {
                    String bbody = b.getContent() == null ? "" : b.getContent();
                    String btitle = b.getTitle() == null ? b.getSlug() : b.getTitle();
                    List<String> bsn = snippets(bbody, needle);
                    if (!bsn.isEmpty() || btitle.toLowerCase().contains(needle)) {
                        String path = b.getDocPath() != null && !b.getDocPath().isEmpty()
                                ? b.getDocPath()
                                : defaultBranchPath(p.getSlug(), v.getSlug(), b.getSlug());
                        hits.add(hit(path, btitle, p.getTitle() + " · " + v.getTitle(), bsn));
                    }
                }
            }
        }
        return hits;
    }

    private static Map<String, Object> hit(String path, String title, String crumb, List<String> snippets) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("path", path);
        m.put("title", title);
        m.put("crumb", crumb);
        m.put("snippets", snippets);
        return m;
    }

    private static List<String> snippets(String body, String needle) {
        List<String> out = new ArrayList<>();
        if (body == null || needle.isEmpty()) return out;
        String lower = body.toLowerCase();
        int idx = lower.indexOf(needle);
        int guard = 0;
        while (idx >= 0 && out.size() < 3 && guard++ < 20) {
            int start = Math.max(0, idx - 40);
            int end = Math.min(body.length(), idx + needle.length() + 70);
            String s = body.substring(start, end).replaceAll("\\s+", " ");
            out.add((start > 0 ? "…" : "") + s + (end < body.length() ? "…" : ""));
            idx = lower.indexOf(needle, idx + needle.length() + 1);
        }
        return out;
    }
}
