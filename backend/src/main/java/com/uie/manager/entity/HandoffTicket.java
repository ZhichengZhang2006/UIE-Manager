package com.uie.manager.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * 中转站工单（handoff ticket）—— 一次「方案 → 报告 → 分析」的交接回合。
 */
@Entity
@Table(name = "handoff_ticket",
        uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "ticket"}))
public class HandoffTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属用户（数据隔离键） */
    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    /** <模型>__<分支短名>__<三位回合号> */
    @Column(nullable = false, length = 200)
    private String ticket;

    @Column(length = 120)
    private String model = "";

    @Column(length = 120)
    private String branch = "";

    @Column(length = 300)
    private String branchPath = "";

    @Column(name = "seq_no")
    private Integer seq = 0;

    /** TO_DESKTOP / DESKTOP_DONE / TO_WEB / ARCHIVED */
    @Column(length = 40)
    private String status = "TO_DESKTOP";

    private boolean archived = false;

    @Lob
    @Column(length = 200000)
    private String plan;

    @Lob
    @Column(length = 200000)
    private String report;

    @Lob
    @Column(length = 200000)
    private String review;

    @Column(length = 40)
    private String planHash = "";

    @Column(length = 40)
    private String reviewHash = "";

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }

    public String getTicket() { return ticket; }
    public void setTicket(String ticket) { this.ticket = ticket; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public String getBranchPath() { return branchPath; }
    public void setBranchPath(String branchPath) { this.branchPath = branchPath; }

    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }

    public String getPlan() { return plan; }
    public void setPlan(String plan) { this.plan = plan; }

    public String getReport() { return report; }
    public void setReport(String report) { this.report = report; }

    public String getReview() { return review; }
    public void setReview(String review) { this.review = review; }

    public String getPlanHash() { return planHash; }
    public void setPlanHash(String planHash) { this.planHash = planHash; }

    public String getReviewHash() { return reviewHash; }
    public void setReviewHash(String reviewHash) { this.reviewHash = reviewHash; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
