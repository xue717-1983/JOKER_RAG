package com.dong.jokerrag.assistant.model.vo.task;
public record AgentToolStep(int index, String toolName, String label, String status,
                            String summary, long durationMs, AgentReportView report) { }
