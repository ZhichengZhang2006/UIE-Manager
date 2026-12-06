package com.uie.manager.web;

import com.uie.manager.entity.ExperimentBranch;
import com.uie.manager.entity.ExperimentVersion;
import com.uie.manager.entity.Project;
import com.uie.manager.service.ExperimentService;
import com.uie.manager.service.HandoffService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 中转站 API，路径与前端保持一致。 */
@RestController
@RequestMapping("/api/handoff")
public class HandoffController {

    private final HandoffService handoff;
    private final ExperimentService experiments;

    public HandoffController(HandoffService handoff, ExperimentService experiments) {
        this.handoff = handoff;
        this.experiments = experiments;
    }

    @GetMapping("/list")
    public Map<String, Object> list() {
        return handoff.listTickets();
    }

    @GetMapping("/by-branch")
    public Map<String, Object> byBranch(@RequestParam(name = "model", defaultValue = "") String model,
                                        @RequestParam(name = "branch", defaultValue = "") String branch,
                                        @RequestParam(name = "path", defaultValue = "") String path) {
        return Map.of("tickets", handoff.listByBranch(model, branch, path));
    }

    @GetMapping("/get")
    public Map<String, Object> get(@RequestParam(name = "ticket", defaultValue = "") String ticket,
                                   @RequestParam(name = "archived", defaultValue = "0") String archived) {
        return handoff.getTicket(ticket, "1".equals(archived));
    }

    @PostMapping("/create")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return Map.of("ok", true, "ticket", handoff.createTicket(body));
    }

    @GetMapping("/nextseq")
    public Map<String, Object> nextSeq(@RequestParam(name = "model", defaultValue = "") String model,
                                       @RequestParam(name = "branch", defaultValue = "") String branch) {
        return Map.of("seq", handoff.nextSeq(model, branch));
    }

    @PostMapping("/intake")
    public Map<String, Object> intake(@RequestBody Map<String, Object> body) {
        return handoff.intake(body);
    }

    @PostMapping("/move")
    public Map<String, Object> move(@RequestBody Map<String, Object> body) {
        return handoff.moveTicket(body);
    }

    @PostMapping("/note")
    public Map<String, Object> note(@RequestBody Map<String, Object> body) {
        return handoff.setNote(body);
    }

    @GetMapping("/export")
    public Map<String, Object> export(@RequestParam(name = "ticket", defaultValue = "") String ticket) {
        return Map.of("ok", true, "ticket", ticket, "markdown", handoff.exportTicket(ticket));
    }

    /** 台账：模型行来自课题，动态读取 */
    @GetMapping("/ledger")
    public Map<String, Object> ledger() {
        List<Map<String, String>> projects = new ArrayList<>();
        for (Project p : experiments.listProjects()) {
            projects.add(Map.of("slug", p.getSlug(),
                    "title", p.getTitle() == null ? p.getSlug() : p.getTitle()));
        }
        return handoff.buildLedger(projects);
    }

    /** 可用分支清单（建档时下拉选） */
    @GetMapping("/branches")
    public Map<String, Object> branches() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Project p : experiments.listProjects()) {
            for (ExperimentVersion v : experiments.listVersions(p.getSlug())) {
                for (ExperimentBranch b : experiments.listBranches(p.getSlug(), v.getSlug())) {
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
