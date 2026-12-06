package com.uie.manager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.repository.ExperimentBranchRepository;
import com.uie.manager.repository.ExperimentVersionRepository;
import com.uie.manager.repository.ProjectRepository;
import com.uie.manager.support.FrontMatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 首次启动时把示例数据灌进数据库。
 * 只有在库为空时才执行，不会覆盖用户已经编辑过的内容。
 */
@Component
public class SeedLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedLoader.class);

    private final ProjectRepository projectRepo;
    private final ExperimentVersionRepository versionRepo;
    private final ExperimentBranchRepository branchRepo;
    private final ObjectMapper mapper = new ObjectMapper();

    public SeedLoader(ProjectRepository projectRepo,
                      ExperimentVersionRepository versionRepo,
                      ExperimentBranchRepository branchRepo) {
        this.projectRepo = projectRepo;
        this.versionRepo = versionRepo;
        this.branchRepo = branchRepo;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (projectRepo.count() > 0) {
            log.info("数据库已有 {} 个课题，跳过示例数据装载", projectRepo.count());
            return;
        }
        ClassPathResource res = new ClassPathResource("seed/experiments.json");
        if (!res.exists()) {
            log.info("未找到示例数据文件，跳过");
            return;
        }
        try (InputStream in = res.getInputStream()) {
            Map<?, ?> root = mapper.readValue(in, Map.class);
            int n = importTree(root);
            log.info("示例数据装载完成：{} 个课题", n);
        } catch (Exception e) {
            log.warn("示例数据装载失败：{}", e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public int importTree(Map<?, ?> root) {
        Object rawProjects = root.get("projects");
        if (!(rawProjects instanceof List<?> projects)) return 0;

        int count = 0;
        int porder = 0;
        for (Object po : projects) {
            if (!(po instanceof Map<?, ?> pm)) continue;
            String slug = str(pm.get("slug"));
            String content = str(pm.get("content"));

            Project p = new Project();
            p.setSlug(slug);
            p.setContent(content);
            p.setCreatedAt(Instant.now());
            p.setUpdatedAt(Instant.now());
            applyProjectMeta(p, content, ++porder);
            p = projectRepo.save(p);
            count++;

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
                        }
                    }
                }
            }
        }
        return count;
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
