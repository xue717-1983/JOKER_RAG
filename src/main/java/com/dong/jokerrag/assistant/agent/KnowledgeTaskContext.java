package com.dong.jokerrag.assistant.agent;

import com.dong.jokerrag.assistant.model.vo.task.AgentReportView;
import com.dong.jokerrag.assistant.model.vo.task.AgentToolStep;
import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.modelplatform.runtime.ModelCallCancellation;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse.Citation;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Per-turn server-owned identity, bounded observations and public execution events. */
public final class KnowledgeTaskContext {
    public static final String KEY = "knowledgeTaskContext";
    private final Long userId, sessionId, groupId;
    private final ModelCallCancellation cancellation;
    private final Consumer<AgentToolStep> observer;
    private final Map<Long, Citation> evidence = new LinkedHashMap<>();
    private final List<AgentToolStep> steps = new ArrayList<>();
    private final List<AgentReportView> reports = new ArrayList<>();
    private final Map<String, Map<String, Object>> cache = new HashMap<>();
    private int calls;
    private com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime.Run runtime;
    public void setRuntime(com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime.Run value){runtime=value;}
    public String taskId(){return runtime==null?null:runtime.id();}

    public KnowledgeTaskContext(Long userId, Long sessionId, Long groupId,
                                ModelCallCancellation cancellation, Consumer<AgentToolStep> observer) {
        this.userId=userId; this.sessionId=sessionId; this.groupId=groupId;
        this.cancellation=cancellation; this.observer=observer == null ? step -> {} : observer;
    }
    public Long userId() { return userId; }
    public Long sessionId() { return sessionId; }
    public Long groupId() { return groupId; }
    public synchronized List<Citation> citations() { return List.copyOf(evidence.values()); }
    public synchronized List<AgentToolStep> steps() { return List.copyOf(steps); }
    public synchronized List<AgentReportView> reports() { return List.copyOf(reports); }
    public synchronized void addReport(AgentReportView report) { reports.add(report); }
    public synchronized boolean hasReport() { return !reports.isEmpty(); }
    public synchronized void addEvidence(List<Citation> citations) {
        if (citations == null) return;
        for (Citation citation: citations) {
            if (citation.chunkId()!=null && !evidence.containsKey(citation.chunkId()) && evidence.size()<60)
                evidence.put(citation.chunkId(), citation);
        }
    }
    public void checkCancelled() {
        if(runtime!=null)runtime.check();
        if (cancellation != null && cancellation.isRequested())
            throw new BusinessException(cancellation.isHardTimedOut() ? "CALL_TIMEOUT" : "CALL_CANCELLED");
    }
    private void emit(AgentToolStep step){
        if(runtime!=null)runtime.tool(step);
        observer.accept(step);
    }
    public synchronized Map<String,Object> run(String tool, String label, String signature,
                                               Supplier<Map<String,Object>> action) {
        checkCancelled();
        if (runtime==null && calls>=12) return Map.of("success",false,"code","TOOL_BUDGET_EXHAUSTED",
                "message","工具调用预算已用完，请基于现有证据完成回答或说明缺失信息。");
        int index=++calls; long start=System.nanoTime();
        emit(new AgentToolStep(index,tool,label,"RUNNING","正在执行",0,null));
        try {
            boolean cached=cache.containsKey(tool+":"+signature);
            Map<String,Object> result=cached ? cache.get(tool+":"+signature) : action.get();
            checkCancelled();
            if (Boolean.TRUE.equals(result.get("success"))) cache.put(tool+":"+signature,result);
            String summary=String.valueOf(result.getOrDefault("message","执行完成"));
            if(cached) summary="复用本轮已有结果："+summary;
            AgentReportView report=result.get("report") instanceof AgentReportView r ? r : null;
            AgentToolStep step=new AgentToolStep(index,tool,label,
                    Boolean.TRUE.equals(result.get("success")) ? "COMPLETED" : "FAILED",
                    summary,Math.max(0,(System.nanoTime()-start)/1_000_000),report);
            steps.add(step); emit(step); return result;
        } catch (RuntimeException exception) {
            checkCancelled();
            String message=exception instanceof BusinessException ? exception.getMessage() : "工具执行失败，请调整查询或说明当前无法完成。";
            AgentToolStep step=new AgentToolStep(index,tool,label,"FAILED",message,
                    Math.max(0,(System.nanoTime()-start)/1_000_000),null);
            steps.add(step); emit(step);
            return Map.of("success",false,"code","TOOL_FAILED","message",message);
        }
    }
}
