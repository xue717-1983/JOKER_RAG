package com.dong.jokerrag.qa.controller;

import com.dong.jokerrag.common.api.ApiResponse;
import com.dong.jokerrag.qa.model.vo.QaHistoryDetail;
import com.dong.jokerrag.qa.model.vo.QaHistoryPage;
import com.dong.jokerrag.qa.service.QaHistoryService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/qa/history")
public class QaHistoryController {
    private final QaHistoryService historyService;

    public QaHistoryController(QaHistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping
    public ApiResponse<QaHistoryPage> list(@RequestParam Long groupId,
                                          @RequestParam(required = false) Long beforeId,
                                          HttpServletRequest request) {
        return ApiResponse.success(historyService.list(request, groupId, beforeId));
    }

    @GetMapping("/{historyId}")
    public ApiResponse<QaHistoryDetail> detail(@PathVariable Long historyId, HttpServletRequest request) {
        return ApiResponse.success(historyService.detail(request, historyId));
    }

    @DeleteMapping("/{historyId}")
    public ApiResponse<Void> delete(@PathVariable Long historyId, HttpServletRequest request) {
        historyService.delete(request, historyId);
        return ApiResponse.success(null);
    }
}
