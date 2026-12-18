package com.uie.manager;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.repository.ExperimentBranchRepository;
import com.uie.manager.repository.ExperimentVersionRepository;
import com.uie.manager.repository.HandoffTicketRepository;
import com.uie.manager.repository.ProjectRepository;
import com.uie.manager.service.DocumentService;
import com.uie.manager.service.ExperimentService;
import com.uie.manager.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 面向内存库的集成测试：树装配、文档读写、搜索、级联删除、多用户数据隔离。 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExperimentIntegrationTest {

    private static final Long OWNER = 1L;
    private static final Long OTHER = 2L;

    @Autowired ProjectRepository projectRepo;
    @Autowired ExperimentVersionRepository versionRepo;
    @Autowired ExperimentBranchRepository branchRepo;
    @Autowired HandoffTicketRepository ticketRepo;
    @Autowired ExperimentService experiments;
    @Autowired DocumentService docs;

    @BeforeEach
    void clean() {
        ticketRepo.deleteAll();
        branchRepo.deleteAll();
        versionRepo.deleteAll();
        projectRepo.deleteAll();
    }

    private Project seedTree() {
        Project p = experiments.createProject(OWNER, "demo", "演示课题", "说明", "active", "a,b", 1,
                """
                        ---
                        title: 演示课题
                        order: 1
                        status: active
                        summary: 说明
                        tags: [a, b]
                        ---

                        # 演示
                        """);
        experiments.createVersion(OWNER, "demo", "v1", "第一版", "版本说明", "done", 1,
                "---\ntitle: 第一版\norder: 1\n---\n\n版本正文\n");
        experiments.createBranch(OWNER, "demo", "v1", "b1", "分支一", "分支说明", "done", 1,
                """
                        ---
                        title: 分支一
                        order: 1
                        status: done
                        metrics:
                          PSNR: 30.02
                          SSIM: 0.936
                        ---

                        # 分支一
                        这里有散射相关的内容。
                        """, null);
        experiments.createBranch(OWNER, "demo", "v1", "b2", "分支二", "", "active", 2,
                "---\ntitle: 分支二\norder: 2\n---\n\n# 分支二\n别的正文\n", null);
        return p;
    }

    @Test
    @DisplayName("目录树按层级与 order 正确装配")
    void buildTree() {
        seedTree();
        Map<String, Object> tree = docs.buildTree(OWNER);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> projects = (List<Map<String, Object>>) tree.get("projects");
        assertEquals(1, projects.size());

        Map<String, Object> p = projects.get(0);
        assertEquals("demo", p.get("slug"));
        assertEquals("演示课题", p.get("title"));
        assertEquals(List.of("a", "b"), p.get("tags"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> versions = (List<Map<String, Object>>) p.get("versions");
        assertEquals(1, versions.size());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> branches = (List<Map<String, Object>>) versions.get(0).get("branches");
        assertEquals(2, branches.size());
        assertEquals("b1", branches.get(0).get("slug"));
        assertEquals("b2", branches.get(1).get("slug"));

        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = (Map<String, Object>) branches.get(0).get("metrics");
        assertEquals("30.02", metrics.get("PSNR"));
        assertEquals("0.936", metrics.get("SSIM"));

        assertEquals("projects/demo/v1/branches/b1.md", branches.get(0).get("path"));
    }

    @Test
    @DisplayName("保存正文会把 front matter 回填到列")
    void saveContentStampsColumns() {
        seedTree();
        String path = "projects/demo/v1/branches/b2.md";
        docs.writeDoc(OWNER, path, """
                ---
                title: 改过的标题
                order: 7
                status: failed
                summary: 新摘要
                tags: [x, y]
                metrics:
                  AP: 0.447
                ---

                新正文
                """);

        ExperimentBranch b = experiments.getBranch(OWNER, "demo", "v1", "b2");
        assertEquals("改过的标题", b.getTitle());
        assertEquals("failed", b.getStatus());
        assertEquals("新摘要", b.getSummary());
        assertEquals(7, b.getOrderNo());
        assertEquals("x,y", b.getTags());
        assertTrue(b.getMetrics().contains("AP:0.447"));
    }

    @Test
    @DisplayName("三级文档读写往返一致")
    void docRoundTrip() {
        seedTree();
        String projPath = "projects/demo/project.md";
        assertEquals(true, docs.readDoc(OWNER, projPath).get("content").toString().contains("# 演示"));

        String verPath = "projects/demo/v1/version.md";
        assertTrue(docs.readDoc(OWNER, verPath).get("content").toString().contains("版本正文"));

        docs.writeDoc(OWNER, verPath, "---\ntitle: 改\n---\n新内容");
        assertTrue(docs.readDoc(OWNER, verPath).get("content").toString().contains("新内容"));
    }

    @Test
    @DisplayName("通过写文档接口可以新建课题/版本/分支")
    void writeDocAutoCreates() {
        docs.writeDoc(OWNER, "projects/fresh/project.md", "---\ntitle: 新课题\n---\n\n# 新课题\n");
        assertTrue(projectRepo.existsByOwnerIdAndSlug(OWNER, "fresh"));
        docs.writeDoc(OWNER, "projects/fresh/v1/version.md", "---\ntitle: V1\n---\n\n版本");
        docs.writeDoc(OWNER, "projects/fresh/v1/branches/b1.md", "---\ntitle: B1\n---\n\n分支");
        assertEquals(1, experiments.listBranches(OWNER, "fresh", "v1").size());
    }

    @Test
    @DisplayName("搜索能命中正文并返回片段")
    void searchHits() {
        seedTree();
        List<Map<String, Object>> hits = docs.search(OWNER, "散射");
        assertEquals(1, hits.size());
        assertEquals("projects/demo/v1/branches/b1.md", hits.get(0).get("path"));

        @SuppressWarnings("unchecked")
        List<String> sn = (List<String>) hits.get(0).get("snippets");
        assertFalse(sn.isEmpty());
        assertTrue(sn.get(0).contains("散射"));

        assertTrue(docs.search(OWNER, "完全不存在的词").isEmpty());
        assertTrue(docs.search(OWNER, "").isEmpty());
    }

    @Test
    @DisplayName("重复标识被拒绝")
    void duplicateSlug() {
        seedTree();
        ApiException e = assertThrows(ApiException.class,
                () -> experiments.createProject(OWNER, "demo", "又一个", "", "active", "", 2, ""));
        assertEquals(409, e.getStatus());
    }

    @Test
    @DisplayName("不同用户可以拥有同名课题，但彼此数据互不可见")
    void ownerIsolation() {
        seedTree();
        // 另一个用户可以创建同名课题
        experiments.createProject(OTHER, "demo", "另一个人的演示课题", "隔离测试", "active", "", 1,
                "---\ntitle: 另一个人的演示课题\n---\n\n# 私有内容\n这里也有散射。\n");

        // 各自目录树只看到自己的
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mine = (List<Map<String, Object>>) docs.buildTree(OWNER).get("projects");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> others = (List<Map<String, Object>>) docs.buildTree(OTHER).get("projects");
        assertEquals("演示课题", mine.get(0).get("title"));
        assertEquals("另一个人的演示课题", others.get(0).get("title"));

        // 用别人的 ownerId 读不到我的分支文档
        assertThrows(ApiException.class, () -> docs.readDoc(OTHER, "projects/demo/v1/branches/b1.md"));
        // 搜索也只命中自己的
        assertEquals(1, docs.search(OWNER, "散射").size());
        assertEquals(1, docs.search(OTHER, "散射").size());
        assertEquals(0, docs.search(OTHER, "分支一").size());
        // 删除别人的课题不影响我的
        experiments.deleteProject(OTHER, "demo");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mineAfter = (List<Map<String, Object>>) docs.buildTree(OWNER).get("projects");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> othersAfter = (List<Map<String, Object>>) docs.buildTree(OTHER).get("projects");
        assertEquals(1, mineAfter.size());
        assertEquals(0, othersAfter.size());
    }

    @Test
    @DisplayName("删除课题会级联清掉版本与分支")
    void cascadeDelete() {
        seedTree();
        assertTrue(versionRepo.count() > 0);
        assertTrue(branchRepo.count() > 0);

        experiments.deleteProject(OWNER, "demo");
        assertEquals(0, projectRepo.count());
        assertEquals(0, versionRepo.count());
        assertEquals(0, branchRepo.count());
    }

    @Test
    @DisplayName("快速修改课题/版本状态会同步 front matter，并拒绝非法状态")
    void updateStatusSyncsFrontMatter() {
        seedTree();
        experiments.updateProject(OWNER, "demo", Map.of("status", "paused"));
        Project p = experiments.getProject(OWNER, "demo");
        assertEquals("paused", p.getStatus());
        assertTrue(p.getContent().contains("status: paused"));

        experiments.updateVersion(OWNER, "demo", "v1", Map.of("status", "running"));
        ExperimentVersion v = experiments.getVersion(OWNER, "demo", "v1");
        assertEquals("running", v.getStatus());
        assertTrue(v.getContent().contains("status: running"));

        ApiException bad = assertThrows(ApiException.class,
                () -> experiments.updateProject(OWNER, "demo", Map.of("status", "not-a-status")));
        assertEquals(400, bad.getStatus());
        assertEquals("paused", experiments.getProject(OWNER, "demo").getStatus());
    }

    @Test
    @DisplayName("非法路径被拒绝")
    void badPath() {
        seedTree();
        assertThrows(ApiException.class, () -> docs.readDoc(OWNER, "etc/passwd"));
        assertThrows(ApiException.class, () -> docs.readDoc(OWNER, "projects/demo/nope/project.md"));
    }

    @Test
    @DisplayName("只有分支文档可删除，结构说明不能被单独删")
    void deleteRules() {
        seedTree();
        ApiException e = assertThrows(ApiException.class,
                () -> docs.deleteDoc(OWNER, "projects/demo/v1/version.md"));
        assertEquals(400, e.getStatus());

        docs.deleteDoc(OWNER, "projects/demo/v1/branches/b2.md");
        assertEquals(1, experiments.listBranches(OWNER, "demo", "v1").size());
    }

    @Test
    @DisplayName("指标字符串与 Map 互转")
    void metricsRoundTrip() {
        Map<String, Object> m = DocumentService.parseMetrics("PSNR:30.02;SSIM:0.936;带空格:1");
        assertEquals("30.02", m.get("PSNR"));
        assertEquals("0.936", m.get("SSIM"));
        assertEquals("1", m.get("带空格"));

        String s = DocumentService.joinMetrics(m);
        assertEquals(m, DocumentService.parseMetrics(s));
    }
}
