package com.dong.jokerrag.assistant.controller;
import com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime;
import com.dong.jokerrag.common.api.ApiResponse;
import com.dong.jokerrag.identity.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/assistant")
public class KnowledgeTaskController {
    private final KnowledgeTaskRuntime runtime;
    private final CurrentUserService users;
    public KnowledgeTaskController(KnowledgeTaskRuntime runtime,CurrentUserService users){this.runtime=runtime;this.users=users;}
    @GetMapping("/sessions/{sessionId}/tasks")
    public ApiResponse<List<Map<String,Object>>> list(@PathVariable Long sessionId,HttpServletRequest request){
        return ApiResponse.success(runtime.list(users.requireBusinessUser(request).userId(),sessionId));
    }
    @PostMapping("/tasks/{requestId}/cancel")
    public ApiResponse<Void> cancel(@PathVariable String requestId,HttpServletRequest request){
        runtime.cancel(users.requireBusinessUser(request).userId(),requestId);return ApiResponse.success(null);
    }
}
