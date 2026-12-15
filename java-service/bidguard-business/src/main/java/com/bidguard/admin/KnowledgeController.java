package com.bidguard.admin;

import com.bidguard.admin.dto.KnowledgeDocReq;
import com.bidguard.admin.dto.KnowledgeDocResp;
import com.bidguard.common.Result;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/knowledge")
@PreAuthorize("hasRole('ADMIN')")
public class KnowledgeController {
    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping
    public Result<List<KnowledgeDocResp>> list() {
        return Result.ok(knowledgeService.list());
    }

    @PostMapping
    public Result<KnowledgeDocResp> create(@Valid @RequestBody KnowledgeDocReq req) {
        return Result.ok(knowledgeService.create(req));
    }

    @PutMapping("/{id}")
    public Result<KnowledgeDocResp> update(@PathVariable Long id, @Valid @RequestBody KnowledgeDocReq req) {
        return Result.ok(knowledgeService.update(id, req));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        knowledgeService.delete(id);
        return Result.ok(null);
    }
}
