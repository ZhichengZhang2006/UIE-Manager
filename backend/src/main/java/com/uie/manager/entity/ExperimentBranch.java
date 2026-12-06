package com.uie.manager.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * 分支（branch）—— 同一版本下的并行探索路线，正文是 Markdown 文档。
 */
@Entity
@Table(name = "experiment_branch",
        uniqueConstraints = @UniqueConstraint(columnNames = {"version_id", "slug"}))
public class ExperimentBranch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "version_id", nullable = false)
    private Long versionId;

    @Column(nullable = false, length = 120)
    private String slug;

    @Column(nullable = false, length = 200)
    private String title = "";

    @Column(length = 1000)
    private String summary = "";

    @Column(length = 40)
    private String status = "active";

    @Column(name = "order_no")
    private Integer orderNo = 999;

    @Column(length = 500)
    private String tags = "";

    @Column(length = 60)
    private String date = "";

    @Column(length = 120)
    private String source = "";

    @Column(length = 120)
    private String dataset = "";

    @Column(length = 60)
    private String seed = "";

    @Column(length = 200)
    private String owner = "";

    /** 关键指标，形如 PSNR:30.02;SSIM:0.936 */
    @Column(length = 1000)
    private String metrics = "";

    @Lob
    @Column(length = 200000)
    private String content = "";

    /** 逻辑路径，保持与原版文档树一致的展示形式 */
    @Column(length = 300)
    private String docPath = "";

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getVersionId() { return versionId; }
    public void setVersionId(Long versionId) { this.versionId = versionId; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Integer getOrderNo() { return orderNo; }
    public void setOrderNo(Integer orderNo) { this.orderNo = orderNo; }

    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getDataset() { return dataset; }
    public void setDataset(String dataset) { this.dataset = dataset; }

    public String getSeed() { return seed; }
    public void setSeed(String seed) { this.seed = seed; }

    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }

    public String getMetrics() { return metrics; }
    public void setMetrics(String metrics) { this.metrics = metrics; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getDocPath() { return docPath; }
    public void setDocPath(String docPath) { this.docPath = docPath; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
