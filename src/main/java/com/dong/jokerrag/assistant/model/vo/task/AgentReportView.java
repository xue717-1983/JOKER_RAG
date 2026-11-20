package com.dong.jokerrag.assistant.model.vo.task;
import java.time.LocalDateTime;
public record AgentReportView(String reportId, String title, Long groupId, LocalDateTime createdAt) { }
