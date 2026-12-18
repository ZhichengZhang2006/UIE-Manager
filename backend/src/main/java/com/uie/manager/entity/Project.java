package com.uie.manager.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * 课题（project）——一级容器，例如 "TOMA-Net (DUO-Task)"。
 */
@Entity
@Table(name = "project", uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "slug"}))
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属用户（数据隔离键）：每个用户看到的课题树只包含 ownerId 为自己的记录 */
    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    /** 文件夹式标识，唯一 */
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

    /** front matter 里的 tags，逗号分隔 */
    @Column(length = 500)
    private String tags = "";

    @Column(length = 60)
    private String date = "";

    /** 课题说明正文（Markdown） */
    @Lob
    @Column(length = 100000)
    private String content = "";

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }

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

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
