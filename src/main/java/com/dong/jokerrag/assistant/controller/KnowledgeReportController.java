package com.dong.jokerrag.assistant.controller;

import com.dong.jokerrag.assistant.model.vo.task.AgentReportView;
import com.dong.jokerrag.assistant.service.KnowledgeReportService;
import com.dong.jokerrag.common.api.ApiResponse;
import com.dong.jokerrag.identity.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/assistant")
public class KnowledgeReportController {
    private final CurrentUserService users;
    private final KnowledgeReportService reports;
    public KnowledgeReportController(CurrentUserService users,KnowledgeReportService reports) {this.users=users;this.reports=reports;}
    @GetMapping("/sessions/{sessionId}/reports")
    public ApiResponse<List<AgentReportView>> list(@PathVariable Long sessionId,HttpServletRequest request) {
        return ApiResponse.success(reports.list(users.requireBusinessUser(request).userId(),sessionId));
    }
    @GetMapping("/reports/{reportId}/download")
    public ResponseEntity<byte[]> download(@PathVariable String reportId,@RequestParam(defaultValue="md") String format,HttpServletRequest request) {
        var download=reports.download(users.requireBusinessUser(request).userId(),reportId,format);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(download.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(download.fileName(),StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff")
                .body(download.data());
    }
}
