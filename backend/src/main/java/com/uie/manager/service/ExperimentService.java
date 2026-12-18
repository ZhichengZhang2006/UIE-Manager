package com.uie.manager.service;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.repository.ExperimentBranchRepository;
import com.uie.manager.repository.ExperimentVersionRepository;
import com.uie.manager.repository.ProjectRepository;
import com.uie.manager.support.FrontMatter;
import com.uie.manager.support.Texts;
import com.uie.manager.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * 课题 / 版本 / 分支的结构化 CRUD，并把正文里的 front matter 同步到实体字段。
 * 所有读写都带 ownerId，保证用户之间的数据互相不可见、不可改。
 */
@Service
public class ExperimentService {

    private static final Set<String> STATUS_VALUES = Set.of(
            "active", "planned", "running", "paused", "done", "failed", "blocked", "parked", "archived");

    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;

    public ExperimentService(ProjectRepository projectRepo,
                             ExperimentVersionRepository versionRepo,
                             ExperimentBranchRepository branchRepo) {
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
    }

    /* ============================================================ */
    /* 课题                                                          */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public List<Project> listProjects(Long ownerId) {
        return projectRepo.findByOwnerIdOrderByOrderNoAscTitleAsc(ownerId);
    }

    @Transactional(readOnly = true)
    public Project getProject(Long ownerId, String slug) {
        return projectRepo.findByOwnerIdAndSlug(ownerId, slug)
                .orElseThrow(() -> ApiException.notFound("课题 " + slug));
    }

    @Transactional
    public Project createProject(Long ownerId, String rawSlug, String title, String summary,
                                 String status, String tags, Integer orderNo, String markdown) {
        String slug = Texts.slugify(rawSlug != null && !rawSlug.isBlank() ? rawSlug : title, 60);
        if (slug.isEmpty()) throw ApiException.badRequest("课题标识不能为空");
        if (projectRepo.existsByOwnerIdAndSlug(ownerId, slug)) {
            throw new ApiException(409, "conflict", "课题 " + slug + " 已存在");
        }

        Project p = new Project();
        p.setOwnerId(ownerId);
        p.setSlug(slug);
        p.setTitle(title == null || title.isBlank() ? slug : title);
        p.setSummary(Texts.nvl(summary));
        p.setStatus(status == null || status.isBlank() ? "active" : status);
        p.setTags(Texts.nvl(tags));
        p.setOrderNo(orderNo == null ? 999 : orderNo);
        p.setDate(java.time.LocalDate.now().toString());
        p.setContent(markdown == null ? "" : markdown);
        stamp(p.getContent(), p::setTitle, p::setStatus, p::setSummary, p::setTags, p::setOrderNo);
        return projectRepo.save(p);
    }

    @Transactional
    public Project updateProject(Long ownerId, String slug, Map<String, Object> patch) {
        Project p = getProject(ownerId, slug);
        String status = patch != null && patch.containsKey("status") ? validateStatus(patch.get("status")) : null;
        applyScalars(patch, p::setTitle, p::setStatus, p::setSummary, p::setTags, p::setOrderNo);
        if (status != null) {
            p.setStatus(status);
            p.setContent(FrontMatter.setTopLevel(p.getContent(), "status", status));
        }
        p.setUpdatedAt(Instant.now());
        return projectRepo.save(p);
    }

    @Transactional
    public void deleteProject(Long ownerId, String slug) {
        Project p = getProject(ownerId, slug);
        for (ExperimentVersion v : versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(p.getId())) {
            branchRepo.deleteByVersionId(v.getId());
        }
        versionRepo.deleteByProjectId(p.getId());
        projectRepo.delete(p);
    }

    @Transactional
    public void saveProjectContent(Project p, String markdown) {
        p.setContent(markdown == null ? "" : markdown);
        stamp(p.getContent(), p::setTitle, p::setStatus, p::setSummary, p::setTags, p::setOrderNo);
        p.setUpdatedAt(Instant.now());
        projectRepo.save(p);
    }

    /* ============================================================ */
    /* 版本                                                          */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public List<ExperimentVersion> listVersions(Long ownerId, String projectSlug) {
        return versionRepo.findByProjectIdOrderByOrderNoAscTitleAsc(getProject(ownerId, projectSlug).getId());
    }

    @Transactional(readOnly = true)
    public ExperimentVersion getVersion(Long ownerId, String projectSlug, String versionSlug) {
        Project p = getProject(ownerId, projectSlug);
        return versionRepo.findByProjectIdAndSlug(p.getId(), versionSlug)
                .orElseThrow(() -> ApiException.notFound("版本 " + versionSlug));
    }

    @Transactional
    public ExperimentVersion createVersion(Long ownerId, String projectSlug, String rawSlug, String title,
                                           String summary, String status, Integer orderNo, String markdown) {
        Project p = getProject(ownerId, projectSlug);
        String slug = Texts.slugify(rawSlug != null && !rawSlug.isBlank() ? rawSlug : title, 60);
        if (slug.isEmpty()) throw ApiException.badRequest("版本标识不能为空");
        if (versionRepo.existsByProjectIdAndSlug(p.getId(), slug)) {
            throw new ApiException(409, "conflict", "版本 " + slug + " 已存在");
        }

        ExperimentVersion v = new ExperimentVersion();
        v.setProjectId(p.getId());
        v.setSlug(slug);
        v.setTitle(title == null || title.isBlank() ? slug : title);
        v.setSummary(Texts.nvl(summary));
        v.setStatus(status == null || status.isBlank() ? "active" : status);
        v.setOrderNo(orderNo == null ? 999 : orderNo);
        v.setDate(java.time.LocalDate.now().toString());
        v.setContent(markdown == null ? "" : markdown);
        stamp(v.getContent(), v::setTitle, v::setStatus, v::setSummary, v::setTags, v::setOrderNo);
        return versionRepo.save(v);
    }

    @Transactional
    public ExperimentVersion updateVersion(Long ownerId, String projectSlug, String versionSlug, Map<String, Object> patch) {
        ExperimentVersion v = getVersion(ownerId, projectSlug, versionSlug);
        String status = patch != null && patch.containsKey("status") ? validateStatus(patch.get("status")) : null;
        applyScalars(patch, v::setTitle, v::setStatus, v::setSummary, v::setTags, v::setOrderNo);
        if (status != null) {
            v.setStatus(status);
            v.setContent(FrontMatter.setTopLevel(v.getContent(), "status", status));
        }
        v.setUpdatedAt(Instant.now());
        return versionRepo.save(v);
    }

    @Transactional
    public void deleteVersion(Long ownerId, String projectSlug, String versionSlug) {
        ExperimentVersion v = getVersion(ownerId, projectSlug, versionSlug);
        branchRepo.deleteByVersionId(v.getId());
        versionRepo.delete(v);
    }

    /** 版本说明保存（由 DocumentController 调用） */
    @Transactional
    public void saveVersionContent(ExperimentVersion v, String markdown) {
        v.setContent(markdown == null ? "" : markdown);
        stamp(v.getContent(), v::setTitle, v::setStatus, v::setSummary, v::setTags, v::setOrderNo);
        v.setUpdatedAt(Instant.now());
        versionRepo.save(v);
    }

    /* ============================================================ */
    /* 分支                                                          */
    /* ============================================================ */

    @Transactional(readOnly = true)
    public List<ExperimentBranch> listBranches(Long ownerId, String projectSlug, String versionSlug) {
        ExperimentVersion v = getVersion(ownerId, projectSlug, versionSlug);
        return branchRepo.findByVersionIdOrderByOrderNoAscTitleAsc(v.getId());
    }

    @Transactional(readOnly = true)
    public ExperimentBranch getBranch(Long ownerId, String projectSlug, String versionSlug, String branchSlug) {
        ExperimentVersion v = getVersion(ownerId, projectSlug, versionSlug);
        return branchRepo.findByVersionIdAndSlug(v.getId(), Texts.slugify(branchSlug, 60))
                .orElseThrow(() -> ApiException.notFound("分支 " + branchSlug));
    }

    @Transactional
    public ExperimentBranch createBranch(Long ownerId, String projectSlug, String versionSlug, String rawSlug,
                                         String title, String summary, String status,
                                         Integer orderNo, String markdown, Map<String, Object> extra) {
        ExperimentVersion v = getVersion(ownerId, projectSlug, versionSlug);
        String slug = Texts.slugify(rawSlug != null && !rawSlug.isBlank() ? rawSlug : title, 60);
        if (slug.isEmpty()) throw ApiException.badRequest("分支标识不能为空");
        if (branchRepo.existsByVersionIdAndSlug(v.getId(), slug)) {
            throw new ApiException(409, "conflict", "分支 " + slug + " 已存在");
        }

        ExperimentBranch b = new ExperimentBranch();
        b.setVersionId(v.getId());
        b.setSlug(slug);
        b.setTitle(title == null || title.isBlank() ? slug : title);
        b.setSummary(Texts.nvl(summary));
        b.setStatus(status == null || status.isBlank() ? "active" : status);
        b.setOrderNo(orderNo == null ? 999 : orderNo);
        b.setDate(java.time.LocalDate.now().toString());
        b.setContent(markdown == null ? "" : markdown);
        b.setDocPath("projects/" + projectSlug + "/" + versionSlug + "/branches/" + slug + ".md");
        if (extra != null) {
            b.setSource(str(extra.get("from")));
            b.setDataset(str(extra.get("dataset")));
            b.setOwner(str(extra.get("owner")));
            b.setSeed(str(extra.get("seed")));
            if (extra.get("metrics") instanceof Map<?, ?> mm) {
                Map<String, Object> tmp = new LinkedHashMap<>();
                mm.forEach((k, val) -> tmp.put(String.valueOf(k), String.valueOf(val)));
                b.setMetrics(DocumentService.joinMetrics(tmp));
            }
        }
        stampBranch(b);
        return branchRepo.save(b);
    }

    @Transactional
    public ExperimentBranch updateBranch(Long ownerId, String projectSlug, String versionSlug, String branchSlug,
                                         Map<String, Object> patch) {
        ExperimentBranch b = getBranch(ownerId, projectSlug, versionSlug, branchSlug);
        applyScalars(patch, b::setTitle, b::setStatus, b::setSummary, b::setTags, b::setOrderNo);
        if (patch.containsKey("from")) b.setSource(str(patch.get("from")));
        if (patch.containsKey("dataset")) b.setDataset(str(patch.get("dataset")));
        if (patch.containsKey("owner")) b.setOwner(str(patch.get("owner")));
        if (patch.containsKey("seed")) b.setSeed(str(patch.get("seed")));
        if (patch.get("metrics") instanceof Map<?, ?> mm) {
            Map<String, Object> tmp = new LinkedHashMap<>();
            mm.forEach((k, val) -> tmp.put(String.valueOf(k), String.valueOf(val)));
            b.setMetrics(DocumentService.joinMetrics(tmp));
        }
        b.setUpdatedAt(Instant.now());
        return branchRepo.save(b);
    }

    @Transactional
    public void deleteBranch(Long ownerId, String projectSlug, String versionSlug, String branchSlug) {
        ExperimentBranch b = getBranch(ownerId, projectSlug, versionSlug, branchSlug);
        branchRepo.delete(b);
    }

    @Transactional
    public void saveBranchContent(ExperimentBranch b, String markdown) {
        b.setContent(markdown == null ? "" : markdown);
        stampBranch(b);
        b.setUpdatedAt(Instant.now());
        branchRepo.save(b);
    }

    /** 从分支正文的 front matter 回填实体字段。 */
    private void stampBranch(ExperimentBranch b) {
        FrontMatter.Parsed p = FrontMatter.parse(Texts.nvl(b.getContent()));
        Map<String, Object> m = p.meta();
        if (m.isEmpty()) return;
        String title = FrontMatter.str(m, "title", null);
        if (title != null) b.setTitle(title);
        b.setStatus(FrontMatter.str(m, "status", b.getStatus()));
        b.setSummary(FrontMatter.str(m, "summary", b.getSummary()));
        b.setOrderNo(FrontMatter.intVal(m, "order", b.getOrderNo() == null ? 999 : b.getOrderNo()));
        b.setDate(FrontMatter.str(m, "date", b.getDate()));
        List<String> tags = FrontMatter.list(m, "tags");
        if (!tags.isEmpty()) b.setTags(String.join(",", tags));
        b.setSource(FrontMatter.str(m, "from", b.getSource()));
        b.setDataset(FrontMatter.str(m, "dataset", b.getDataset()));
        b.setSeed(FrontMatter.str(m, "seed", b.getSeed()));
        b.setOwner(FrontMatter.str(m, "owner", b.getOwner()));
        if (m.get("metrics") instanceof Map<?, ?> mm) {
            Map<String, Object> tmp = new LinkedHashMap<>();
            mm.forEach((k, val) -> tmp.put(String.valueOf(k), String.valueOf(val)));
            b.setMetrics(DocumentService.joinMetrics(tmp));
        }
    }

    /** 从课题/版本正文的 front matter 回填实体字段。 */
    private void stamp(String content, java.util.function.Consumer<String> title,
                       java.util.function.Consumer<String> status,
                       java.util.function.Consumer<String> summary,
                       java.util.function.Consumer<String> tags,
                       java.util.function.Consumer<Integer> order) {
        FrontMatter.Parsed p = FrontMatter.parse(Texts.nvl(content));
        Map<String, Object> m = p.meta();
        if (m.isEmpty()) return;
        String t = FrontMatter.str(m, "title", null);
        if (t != null) title.accept(t);
        status.accept(FrontMatter.str(m, "status", "active"));
        summary.accept(FrontMatter.str(m, "summary", ""));
        List<String> tg = FrontMatter.list(m, "tags");
        tags.accept(String.join(",", tg));
        order.accept(FrontMatter.intVal(m, "order", 999));
    }

    private static String validateStatus(Object raw) {
        String status = str(raw).trim();
        if (!STATUS_VALUES.contains(status)) {
            throw ApiException.badRequest("不支持的状态: " + status);
        }
        return status;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    private void applyScalars(Map<String, Object> patch,
                              java.util.function.Consumer<String> title,
                              java.util.function.Consumer<String> status,
                              java.util.function.Consumer<String> summary,
                              java.util.function.Consumer<String> tags,
                              java.util.function.Consumer<Integer> order) {
        if (patch == null) return;
        if (patch.get("title") != null) title.accept(str(patch.get("title")));
        if (patch.get("status") != null) status.accept(str(patch.get("status")));
        if (patch.get("summary") != null) summary.accept(str(patch.get("summary")));
        if (patch.get("tags") != null) {
            Object t = patch.get("tags");
            if (t instanceof List<?> l) {
                List<String> parts = new ArrayList<>();
                for (Object o : l) if (o != null) parts.add(String.valueOf(o));
                tags.accept(String.join(",", parts));
            } else {
                tags.accept(str(t));
            }
        }
        if (patch.get("order") != null) {
            try { order.accept((int) Double.parseDouble(str(patch.get("order")))); }
            catch (NumberFormatException ignored) { /* keep */ }
        }
    }
}
