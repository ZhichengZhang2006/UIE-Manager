package com.uie.manager.web;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.entity.User;
import com.uie.manager.service.AuthContext;
import com.uie.manager.service.AuthService;
import com.uie.manager.service.ExperimentService;
import com.uie.manager.service.HandoffService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 中转站 API。读接口支持 asUserId 只读查看（导师看学生 / 管理员看任意用户），
 * 写接口只作用于当前登录用户自己的数据。
 */
@RestController
@RequestMapping("/api/handoff")
public class HandoffController {

    private final HandoffService handoff;
    private final ExperimentService experiments;
    private final AuthService auth;

    public HandoffController(HandoffService handoff, ExperimentService experiments, AuthService auth) {
        this.handoff = handoff;
        this.experiments = experiments;
        this.auth = auth;
    }

    private Long ownerFor(Long asUserId) {
        User me = AuthContext.require();
        if (asUserId == null || asUserId.equals(me.getId())) return me.getId();
        auth.assertCanView(me, asUserId);
        return asUserId;
    }

    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam(name = "asUserId", required = false) Long asUserId) {
        return handoff.listTickets(ownerFor(asUserId));
    }

    @GetMapping("/by-branch")
    public Map<String, Object> byBranch(@RequestParam(name = "model", defaultValue = "") String model,
                                        @RequestParam(name = "branch", defaultValue = "") String branch,
                                        @RequestParam(name = "path", defaultValue = "") String path,
                                        @RequestParam(name = "asUserId", required = false) Long asUserId) {
        return Map.of("tickets", handoff.listByBranch(ownerFor(asUserId), model, branch, path));
    }

    @GetMapping("/get")
    public Map<String, Object> get(@RequestParam(name = "ticket", defaultValue = "") String ticket,
                                   @RequestParam(name = "archived", defaultValue = "0") String archived,
                                   @RequestParam(name = "asUserId", required = false) Long asUserId) {
        return handoff.getTicket(ownerFor(asUserId), ticket, "1".equals(archived));
    }

    @PostMapping("/create")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        Map<String, Object> detail = new LinkedHashMap<>(handoff.createTicket(AuthContext.ownerId(), body));
        detail.put("ok", true);
        return detail;
    }

    @GetMapping("/nextseq")
    public Map<String, Object> nextSeq(@RequestParam(name = "model", defaultValue = "") String model,
                                       @RequestParam(name = "branch", defaultValue = "") String branch) {
        return Map.of("seq", handoff.nextSeq(AuthContext.ownerId(), model, branch));
    }

    @PostMapping("/intake")
    public Map<String, Object> intake(@RequestBody Map<String, Object> body) {
        return handoff.intake(AuthContext.ownerId(), body);
    }

    @PostMapping("/move")
    public Map<String, Object> move(@RequestBody Map<String, Object> body) {
        return handoff.moveTicket(AuthContext.ownerId(), body);
    }

    @PostMapping("/note")
    public Map<String, Object> note(@RequestBody Map<String, Object> body) {
        return handoff.setNote(AuthContext.ownerId(), body);
    }

    @GetMapping("/export")
    public Map<String, Object> export(@RequestParam(name = "ticket", defaultValue = "") String ticket,
                                      @RequestParam(name = "asUserId", required = false) Long asUserId) {
        return Map.of("ok", true, "ticket", ticket, "markdown", handoff.exportTicket(ownerFor(asUserId), ticket));
    }

    /** 台账：模型行来自课题，动态读取 */
    @GetMapping("/ledger")
    public Map<String, Object> ledger(@RequestParam(name = "asUserId", required = false) Long asUserId) {
        Long owner = ownerFor(asUserId);
        List<Map<String, String>> projects = new ArrayList<>();
        for (Project p : experiments.listProjects(owner)) {
            projects.add(Map.of("slug", p.getSlug(),
                    "title", p.getTitle() == null ? p.getSlug() : p.getTitle()));
        }
        return handoff.buildLedger(owner, projects);
    }

    /** 可用分支清单（建档时下拉选） */
    @GetMapping("/branches")
    public Map<String, Object> branches(@RequestParam(name = "asUserId", required = false) Long asUserId) {
        Long owner = ownerFor(asUserId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Project p : experiments.listProjects(owner)) {
            for (ExperimentVersion v : experiments.listVersions(owner, p.getSlug())) {
                for (ExperimentBranch b : experiments.listBranches(owner, p.getSlug(), v.getSlug())) {
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("model", p.getSlug());
                    one.put("modelTitle", p.getTitle());
                    one.put("version", v.getSlug());
                    one.put("versionTitle", v.getTitle());
                    one.put("branch", b.getSlug());
                    one.put("branchTitle", b.getTitle());
                    one.put("status", b.getStatus());
                    one.put("path", b.getDocPath());
                    out.add(one);
                }
            }
        }
        return Map.of("branches", out);
    }
}
