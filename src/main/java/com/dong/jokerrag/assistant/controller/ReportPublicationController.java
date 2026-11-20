package com.dong.jokerrag.assistant.controller;
import com.dong.jokerrag.assistant.service.ReportPublicationService;
import com.dong.jokerrag.common.api.ApiResponse;
import com.dong.jokerrag.identity.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/assistant/reports/{reportId}")
public class ReportPublicationController {
    private final ReportPublicationService publication;
    private final CurrentUserService users;
    public ReportPublicationController(ReportPublicationService publication,CurrentUserService users){this.publication=publication;this.users=users;}
    @GetMapping("/publication") public ApiResponse<ReportPublicationService.Publication> status(@PathVariable String reportId,HttpServletRequest request){
        return ApiResponse.success(publication.status(users.requireBusinessUser(request).userId(),reportId));
    }
    @PostMapping("/approval") public ApiResponse<ReportPublicationService.Approval> prepare(@PathVariable String reportId,HttpServletRequest request){
        return ApiResponse.success(publication.prepare(users.requireBusinessUser(request).userId(),reportId));
    }
    public record Confirmation(@NotBlank @Size(max=36) String approvalId,@NotBlank @Size(min=64,max=64) String contentHash){}
    @PostMapping("/publish") public ApiResponse<ReportPublicationService.Publication> publish(@PathVariable String reportId,@Valid @RequestBody Confirmation confirmation,HttpServletRequest request){
        return ApiResponse.success(publication.publish(users.requireBusinessUser(request).userId(),reportId,confirmation.approvalId(),confirmation.contentHash()));
    }
    @PostMapping("/approval/{approvalId}/reject") public ApiResponse<Void> reject(@PathVariable String reportId,@PathVariable String approvalId,HttpServletRequest request){
        publication.reject(users.requireBusinessUser(request).userId(),reportId,approvalId);return ApiResponse.success(null);
    }
}
