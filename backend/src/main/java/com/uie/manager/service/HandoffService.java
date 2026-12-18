package com.uie.manager.service;

import com.uie.manager.entity.HandoffTicket;
import com.uie.manager.repository.HandoffTicketRepository;
import com.uie.manager.support.FrontMatter;
import com.uie.manager.support.Texts;
import com.uie.manager.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * 中转站：只做接收 / 记录 / 归档，不调度、不监控、不判成败。
 * 所有操作按 ownerId 隔离。
 */
@Service
public class HandoffService {

    public static final Map<String, String> STATUS_LABEL = Map.of(
            "TO_DESKTOP", "球在桌面端",
            "DESKTOP_DONE", "待搬给网页端",
            "TO_WEB", "球在网页端",
            "ARCHIVED", "已收档"
    );

    /** 只允许这些人工流转；系统不推断、不自动推进 */
    public static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "TO_DESKTOP", Set.of("DESKTOP_DONE", "ARCHIVED"),
            "DESKTOP_DONE", Set.of("TO_WEB", "TO_DESKTOP", "ARCHIVED"),
            "TO_WEB", Set.of("TO_DESKTOP", "ARCHIVED"),
            "ARCHIVED", Set.of("TO_DESKTOP", "DESKTOP_DONE", "TO_WEB")
    );

    private final HandoffTicketRepository repo;

    public HandoffService(HandoffTicketRepository repo) {
        this.repo = repo;
    }

    /* ---------------- 查询 ---------------- */

    @Transactional(readOnly = true)
    public Map<String, Object> listTickets(Long ownerId) {
        List<Map<String, Object>> active = new ArrayList<>();
        for (HandoffTicket t : repo.findByOwnerIdAndArchivedFalseOrderByModelAscSeqDesc(ownerId)) active.add(brief(t));
        List<Map<String, Object>> archived = new ArrayList<>();
        for (HandoffTicket t : repo.findByOwnerIdAndArchivedTrueOrderByModelAscSeqDesc(ownerId)) archived.add(brief(t));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tickets", active);
        out.put("archived", archived);
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listByBranch(Long ownerId, String model, String branch, String branchPath) {
        List<HandoffTicket> all = new ArrayList<>();
        all.addAll(repo.findByOwnerIdAndArchivedFalseOrderByModelAscSeqDesc(ownerId));
        all.addAll(repo.findByOwnerIdAndArchivedTrueOrderByModelAscSeqDesc(ownerId));
        all.sort(Comparator.comparing(HandoffTicket::getSeq, Comparator.nullsLast(Integer::compareTo)));

        List<Map<String, Object>> out = new ArrayList<>();
        for (HandoffTicket t : all) {
            if (model != null && !model.isEmpty() && !model.equals(t.getModel())) continue;
            if (branchPath != null && !branchPath.isEmpty()) {
                if (!branchPath.equals(t.getBranchPath())) continue;
            } else if (branch != null && !branch.isEmpty() && !branch.equals(t.getBranch())) {
                continue;
            }
            out.add(brief(t));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getTicket(Long ownerId, String ticket, boolean archived) {
        HandoffTicket t = repo.findByOwnerIdAndTicket(ownerId, ticket).orElse(null);
        if (t == null) throw ApiException.notFound("工单 " + ticket);
        return detail(t);
    }

    @Transactional(readOnly = true)
    public int nextSeq(Long ownerId, String model, String branch) {
        String m = Texts.slugify(model, 40);
        String b = Texts.slugify(branch, 40);
        int max = 0;
        for (HandoffTicket t : repo.findByOwnerId(ownerId)) {
            if (m.equals(Texts.slugify(t.getModel(), 40)) && b.equals(Texts.slugify(t.getBranch(), 40))) {
                if (t.getSeq() != null && t.getSeq() > max) max = t.getSeq();
            }
        }
        return max + 1;
    }

    /* ---------------- 建档与流转 ---------------- */

    @Transactional
    public Map<String, Object> createTicket(Long ownerId, Map<String, Object> body) {
        String model = Texts.slugify(str(body.get("model")), 40);
        String branch = Texts.slugify(str(body.get("branch")), 40);
        if (model.isEmpty()) throw ApiException.badRequest("模型名不能为空");
        if (branch.isEmpty()) throw ApiException.badRequest("分支短名不能为空");

        int seq = body.get("seq") == null ? nextSeq(ownerId, model, branch) : toInt(body.get("seq"), 1);
        String ticket = model + "__" + branch + "__" + String.format("%03d", seq);
        if (repo.existsByOwnerIdAndTicket(ownerId, ticket)) {
            throw new ApiException(409, "conflict", "工单 " + ticket + " 已存在");
        }

        HandoffTicket t = new HandoffTicket();
        t.setOwnerId(ownerId);
        t.setTicket(ticket);
        t.setModel(model);
        t.setBranch(branch);
        String branchPath = str(body.get("branchPath"));
        if (branchPath.isEmpty() && body.get("branchRef") instanceof Map<?, ?> ref) {
            branchPath = str(ref.get("path"));
        }
        t.setBranchPath(branchPath);
        t.setSeq(seq);
        t.setStatus("TO_DESKTOP");
        t.setUpdatedAt(Instant.now());
        String plan = str(body.get("plan"));
        if (!plan.isEmpty()) {
            t.setPlan(plan);
            t.setPlanHash(Texts.planHash(plan));
        }
        repo.save(t);
        return detail(t);
    }

    /** 收件：把方案 / 报告 / 分析写进对应槽位。 */
    @Transactional
    public Map<String, Object> intake(Long ownerId, Map<String, Object> body) {
        String ticket = str(body.get("ticket"));
        HandoffTicket t = repo.findByOwnerIdAndTicket(ownerId, ticket)
                .orElseThrow(() -> ApiException.notFound("工单 " + ticket));

        String slot = str(body.get("slot"));
        String text = str(body.get("text"));
        if (text.isBlank()) throw ApiException.badRequest("内容为空");

        switch (slot) {
            case "plan" -> {
                t.setPlan(text);
                t.setPlanHash(Texts.planHash(text));
                if ("TO_DESKTOP".equals(t.getStatus())) t.setStatus("TO_DESKTOP");
            }
            case "report" -> {
                t.setReport(text);
                if ("TO_DESKTOP".equals(t.getStatus())) t.setStatus("DESKTOP_DONE");
            }
            case "review" -> {
                t.setReview(text);
                t.setReviewHash(Texts.planHash(text));
                if (!"ARCHIVED".equals(t.getStatus())) t.setStatus("TO_WEB");
            }
            default -> throw ApiException.badRequest("未知槽位: " + slot);
        }
        t.setUpdatedAt(Instant.now());
        repo.save(t);
        return Map.of("ok", true, "ticket", ticket, "status", t.getStatus());
    }

    @Transactional
    public Map<String, Object> moveTicket(Long ownerId, Map<String, Object> body) {
        String ticket = str(body.get("ticket"));
        String to = str(body.get("to"));
        HandoffTicket t = repo.findByOwnerIdAndTicket(ownerId, ticket)
                .orElseThrow(() -> ApiException.notFound("工单 " + ticket));

        if (!STATUS_LABEL.containsKey(to)) throw ApiException.badRequest("未知状态: " + to);
        Set<String> allowed = TRANSITIONS.getOrDefault(t.getStatus(), Set.of());
        if (!allowed.contains(to)) {
            throw ApiException.badRequest("不允许从 " + t.getStatus() + " 流转到 " + to);
        }
        t.setStatus(to);
        t.setArchived("ARCHIVED".equals(to));
        t.setUpdatedAt(Instant.now());
        repo.save(t);
        return Map.of("ok", true, "ticket", ticket, "status", to);
    }

    @Transactional
    public Map<String, Object> setNote(Long ownerId, Map<String, Object> body) {
        String ticket = str(body.get("ticket"));
        HandoffTicket t = repo.findByOwnerIdAndTicket(ownerId, ticket)
                .orElseThrow(() -> ApiException.notFound("工单 " + ticket));
        t.setUpdatedAt(Instant.now());
        repo.save(t);
        return Map.of("ok", true, "ticket", ticket);
    }

    /** 导出合并 Markdown：方案 + 报告 + 分析。 */
    @Transactional(readOnly = true)
    public String exportTicket(Long ownerId, String ticket) {
        HandoffTicket t = repo.findByOwnerIdAndTicket(ownerId, ticket)
                .orElseThrow(() -> ApiException.notFound("工单 " + ticket));
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(t.getTicket()).append("\n\n");
        sb.append("- 状态：").append(label(t.getStatus())).append('\n');
        sb.append("- 方案哈希：").append(Texts.nvl(t.getPlanHash())).append("\n\n");
        appendSlot(sb, "方案", t.getPlan());
        appendSlot(sb, "报告", t.getReport());
        appendSlot(sb, "分析与下一步", t.getReview());
        return sb.toString();
    }

    private static void appendSlot(StringBuilder sb, String name, String text) {
        if (text == null || text.isBlank()) return;
        sb.append("---\n\n## ").append(name).append("\n\n").append(text).append("\n\n");
    }

    /** 台账：每个课题一行，取该课题最近一个未归档工单的状态。 */
    @Transactional(readOnly = true)
    public Map<String, Object> buildLedger(Long ownerId, List<Map<String, String>> projects) {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<HandoffTicket> all = repo.findByOwnerIdAndArchivedFalseOrderByModelAscSeqDesc(ownerId);

        for (Map<String, String> p : projects) {
            String slug = p.get("slug");
            HandoffTicket latest = null;
            int open = 0;
            for (HandoffTicket t : all) {
                if (!slug.equals(t.getModel())) continue;
                open++;
                if (latest == null || (t.getUpdatedAt() != null && latest.getUpdatedAt() != null
                        && t.getUpdatedAt().isAfter(latest.getUpdatedAt()))) {
                    latest = t;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("model", slug);
            row.put("modelTitle", p.get("title"));
            row.put("openTickets", open);
            row.put("status", latest == null ? "" : latest.getStatus());
            row.put("statusLabel", latest == null ? "暂无回合" : label(latest.getStatus()));
            row.put("lastTicket", latest == null ? "" : latest.getTicket());
            row.put("lastTs", latest == null || latest.getUpdatedAt() == null
                    ? "" : latest.getUpdatedAt().toString());
            rows.add(row);
        }
        return Map.of("rows", rows);
    }

    /* ---------------- 内部 ---------------- */

    public static String label(String status) {
        return STATUS_LABEL.getOrDefault(status, status == null ? "" : status);
    }

    /** 报告对方案的验身结果。 */
    private Map<String, Object> verify(HandoffTicket t) {
        Map<String, Object> v = new LinkedHashMap<>();
        if (t.getReport() == null || t.getReport().isBlank()) {
            v.put("state", "none");
            v.put("message", "还没有报告");
            return v;
        }
        if (t.getPlan() == null || t.getPlan().isBlank()) {
            v.put("state", "no_plan");
            v.put("message", "没有方案可比对");
            return v;
        }
        String declared = FrontMatter.str(FrontMatter.parse(t.getReport()).meta(), "plan_hash", "").trim();
        String actual = Texts.planHash(t.getPlan());

        if (declared.isEmpty()) {
            v.put("state", "unverified");
            v.put("message", "报告未声明 plan_hash，无法验身");
        } else if (declared.equals(actual)) {
            v.put("state", "ok");
            v.put("message", "验身通过 (" + actual + ")");
        } else {
            v.put("state", "mismatch");
            v.put("message", "方案哈希不符：报告声明 " + declared + "，方案实际 " + actual
                    + "。这份报告可能不是这个方案跑出来的。");
        }
        return v;
    }

    private Map<String, Object> brief(HandoffTicket t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ticket", t.getTicket());
        m.put("model", Texts.nvl(t.getModel()));
        m.put("branch", Texts.nvl(t.getBranch()));
        m.put("branchPath", Texts.nvl(t.getBranchPath()));
        m.put("seq", t.getSeq() == null ? 0 : t.getSeq());
        m.put("archived", t.isArchived());
        m.put("status", Texts.nvl(t.getStatus()));
        m.put("statusLabel", label(t.getStatus()));

        Map<String, Object> vv = verify(t);
        m.put("verifyState", vv.get("state"));
        m.put("verifyMessage", vv.get("message"));

        Map<String, Object> has = new LinkedHashMap<>();
        has.put("plan", notBlank(t.getPlan()));
        has.put("report", notBlank(t.getReport()));
        has.put("review", notBlank(t.getReview()));
        m.put("has", has);

        m.put("planHash", Texts.nvl(t.getPlanHash()));
        m.put("mtime", t.getUpdatedAt() == null ? 0L : t.getUpdatedAt().toEpochMilli());
        m.put("lastTs", t.getUpdatedAt() == null ? "" : t.getUpdatedAt().toString());
        m.put("lastAction", "");
        return m;
    }

    private Map<String, Object> detail(HandoffTicket t) {
        Map<String, Object> m = new LinkedHashMap<>(brief(t));
        m.put("verify", verify(t));
        Map<String, Object> slots = new LinkedHashMap<>();
        slots.put("plan", slot(t.getPlan(), t.getPlanHash()));
        slots.put("report", slot(t.getReport(), t.getReport() == null ? "" : Texts.planHash(t.getReport())));
        slots.put("review", slot(t.getReview(), Texts.nvl(t.getReviewHash())));
        m.put("slots", slots);
        m.put("events", List.of());
        return m;
    }

    private static Map<String, Object> slot(String text, String hash) {
        if (text == null || text.isBlank()) return null;
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("text", text);
        s.put("hash", Texts.nvl(hash));
        s.put("mtime", 0L);
        return s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int toInt(Object o, int def) {
        try { return (int) Double.parseDouble(String.valueOf(o)); }
        catch (RuntimeException e) { return def; }
    }
}
