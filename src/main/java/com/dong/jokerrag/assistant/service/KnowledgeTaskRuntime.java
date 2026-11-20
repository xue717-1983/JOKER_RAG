package com.dong.jokerrag.assistant.service;

import com.dong.jokerrag.assistant.config.KnowledgeTaskProperties;
import com.dong.jokerrag.assistant.model.vo.task.AgentToolStep;
import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.modelplatform.runtime.ModelCallCancellation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import jakarta.annotation.PreDestroy;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.Disposable;
import reactor.core.scheduler.Schedulers;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Durable task outcome/usage records; running Java/model stacks are not resumed after restart. */
@Service
public class KnowledgeTaskRuntime {
    private final JdbcTemplate jdbc;
    private final KnowledgeTaskAccess access;
    private final KnowledgeTaskProperties limits;
    private final ObjectMapper mapper;
    private final ConcurrentMap<String,Run> active=new ConcurrentHashMap<>();
    public KnowledgeTaskRuntime(JdbcTemplate jdbc,KnowledgeTaskAccess access,KnowledgeTaskProperties limits,ObjectMapper mapper){
        this.jdbc=jdbc;this.access=access;this.limits=limits;this.mapper=mapper;
    }
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterrupted(){
        jdbc.update("update assistant_task_runs set status='FAILED',error_code='SERVER_RESTARTED',finished_at=current_timestamp where status='RUNNING'");
        jdbc.update("delete from assistant_task_cancellations where created_at<current_timestamp-interval '1 day'");
    }
    public Run begin(Long userId,Long sessionId,Long groupId,String requestId,ModelCallCancellation cancellation){
        access.requireScope(userId,sessionId,groupId);
        String id=UUID.randomUUID().toString();
        String request=requestId==null?UUID.randomUUID().toString():requestId;
        ModelCallCancellation bridge=cancellation==null?new ModelCallCancellation():cancellation;
        LocalDateTime deadline=LocalDateTime.now().plusSeconds(limits.getTimeoutSeconds());
        jdbc.update("""
            insert into assistant_task_runs(id,user_id,session_id,group_id,request_id,max_model_calls,max_tool_calls,max_estimated_tokens,deadline_at)
            values(?,?,?,?,?,?,?,?,?)
            """,id,userId,sessionId,groupId,request,limits.getMaxModelCalls(),limits.getMaxToolCalls(),limits.getMaxEstimatedTokens(),deadline);
        Run run=new Run(id,userId,request,deadline,bridge);active.put(id,run);
        bridge.onRequest(()->run.end(bridge.isBusinessTimedOut()||bridge.isHardTimedOut()?"TIMED_OUT":"CANCELLED",
                bridge.isBusinessTimedOut()||bridge.isHardTimedOut()?"TASK_TIMEOUT":"CALL_CANCELLED"));
        run.timer=Schedulers.parallel().schedule(()->{run.end("TIMED_OUT","TASK_TIMEOUT");bridge.requestBusinessTimeout();},limits.getTimeoutSeconds(),TimeUnit.SECONDS);
        try{run.check();}catch(RuntimeException e){run.close();throw e;}
        return run;
    }
    public void cancel(Long userId,String requestId){
        if(requestId==null||requestId.isBlank()||requestId.length()>128)throw new BusinessException("任务请求编号非法");
        // The intent is durable even when cancel arrives just before task admission.
        jdbc.update("insert into assistant_task_cancellations(user_id,request_id) values(?,?) on conflict do nothing",userId,requestId);
        active.values().stream().filter(r->r.userId.equals(userId)&&r.requestId.equals(requestId)).forEach(r->r.cancellation.request());
    }
    public List<Map<String,Object>> list(Long userId,Long sessionId){
        Integer owned=jdbc.queryForObject("select count(*) from assistant_sessions where id=? and user_id=? and status<>'DELETED'",Integer.class,sessionId,userId);
        if(owned==null||owned==0)throw new BusinessException("会话不存在");
        return jdbc.query("select id from assistant_task_runs where user_id=? and session_id=? order by created_at desc limit 20",
                (rs,n)->rs.getString(1),userId,sessionId).stream().map(this::snapshot).toList();
    }
    private Map<String,Object> snapshot(String id){
        Map<String,Object> snapshot=jdbc.queryForObject("""
            select id,request_id,status,error_code,model_calls,tool_calls,estimated_tokens,max_model_calls,max_tool_calls,max_estimated_tokens,
                deadline_at,steps::text from assistant_task_runs where id=?
            """,(rs,n)->{
            Map<String,Object> out=new LinkedHashMap<>();
            out.put("taskId",rs.getString(1));out.put("requestId",rs.getString(2));out.put("status",rs.getString(3));out.put("errorCode",rs.getString(4));
            out.put("modelCalls",rs.getInt(5));out.put("toolCalls",rs.getInt(6));out.put("estimatedTokens",rs.getLong(7));
            out.put("maxModelCalls",rs.getInt(8));out.put("maxToolCalls",rs.getInt(9));out.put("maxEstimatedTokens",rs.getLong(10));
            out.put("deadlineAt",rs.getTimestamp(11).toLocalDateTime().toString());
            try{out.put("steps",mapper.readValue(rs.getString(12),List.class));}catch(Exception e){throw new IllegalStateException(e);}
            return out;
        },id);
        snapshot.put("reports",jdbc.query("select id,title,group_id,created_at from assistant_reports where task_id=? order by created_at",
                (rs,n)->new com.dong.jokerrag.assistant.model.vo.task.AgentReportView(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getTimestamp(4).toLocalDateTime()),id));
        return snapshot;
    }
    @PreDestroy public void shutdown(){active.values().forEach(r->r.cancellation.request());}
    public final class Run implements AutoCloseable {
        private final String id,requestId;
        private final Long userId;
        private final LocalDateTime deadline;
        private final ModelCallCancellation cancellation;
        private final AtomicReference<String> failure=new AtomicReference<>();
        private final AtomicInteger modelCalls=new AtomicInteger(),toolCalls=new AtomicInteger();
        private final AtomicLong tokens=new AtomicLong(),savedTokens=new AtomicLong();
        private volatile long lastCancelPoll;
        private final Map<Integer,AgentToolStep> steps=new TreeMap<>();
        private Disposable timer;
        Run(String id,Long userId,String requestId,LocalDateTime deadline,ModelCallCancellation cancellation){
            this.id=id;this.userId=userId;this.requestId=requestId;this.deadline=deadline;this.cancellation=cancellation;
        }
        public String id(){return id;}
        public Map<String,Object> snapshot(){return KnowledgeTaskRuntime.this.snapshot(id);}
        public ModelCallCancellation cancellation(){return cancellation;}
        public void check(){
            if(failure.get()!=null)throw new BusinessException(failure.get());
            if(LocalDateTime.now().isAfter(deadline)){end("TIMED_OUT","TASK_TIMEOUT");cancellation.requestBusinessTimeout();}
            if(cancellation.isRequested())throw new BusinessException(failure.get()==null?"CALL_CANCELLED":failure.get());
            long now=System.nanoTime();
            if(now-lastCancelPoll>200_000_000L){
                lastCancelPoll=now;
                Integer requested=jdbc.queryForObject("select count(*) from assistant_task_cancellations where user_id=? and request_id=?",Integer.class,userId,requestId);
                if(requested!=null&&requested>0){cancellation.request();throw new BusinessException("CALL_CANCELLED");}
            }
        }
        public synchronized void tool(AgentToolStep step){
            if("RUNNING".equals(step.status())){
                check();if(toolCalls.get()>=limits.getMaxToolCalls())exhausted("TASK_TOOL_BUDGET");
                toolCalls.incrementAndGet();
            }
            steps.put(step.index(),step);
            try{jdbc.update("update assistant_task_runs set tool_calls=?,steps=cast(? as jsonb) where id=?",toolCalls.get(),mapper.writeValueAsString(steps.values()),id);}
            catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}
        }
        private void exhausted(String code){end("BUDGET_EXCEEDED",code);cancellation.request();throw new BusinessException(code);}
        private void charge(long amount){
            if(amount<=0)return;
            long total=tokens.addAndGet(amount);
            long prior=savedTokens.get();
            if((total-prior>=256 || total>limits.getMaxEstimatedTokens()) && savedTokens.compareAndSet(prior,total))
                jdbc.update("update assistant_task_runs set estimated_tokens=? where id=?",total,id);
            if(total>limits.getMaxEstimatedTokens())exhausted("TASK_TOKEN_BUDGET");
        }
        private synchronized void beforeModel(Prompt prompt){
            check();if(modelCalls.get()>=limits.getMaxModelCalls())exhausted("TASK_MODEL_BUDGET");
            int calls=modelCalls.incrementAndGet();
            jdbc.update("update assistant_task_runs set model_calls=? where id=?",calls,id);
            // Conservative character estimate, explicitly not provider billing tokens.
            charge(prompt.getInstructions().stream().mapToLong(m->m.toString().length()).sum());
        }
        private long outputSize(ChatResponse reply){
            var message=reply.getResult().getOutput();
            return (message.getText()==null?0:message.getText().length())+
                    (message.getToolCalls()==null?0:message.getToolCalls().stream().mapToLong(t->t.arguments()==null?0:t.arguments().length()).sum());
        }
        public ChatModel model(ChatModel delegate){
            return new ChatModel(){
                @Override public ChatResponse call(Prompt prompt){
                    beforeModel(prompt);
                    ChatResponse reply=Mono.fromCallable(()->delegate.call(prompt)).subscribeOn(Schedulers.boundedElastic())
                            .takeUntilOther(Mono.create(sink->cancellation.onRequest(sink::success)))
                            .timeout(Duration.ofMillis(Math.max(1,Duration.between(LocalDateTime.now(),deadline).toMillis())))
                            .onErrorMap(TimeoutException.class,e->{end("TIMED_OUT","TASK_TIMEOUT");cancellation.requestBusinessTimeout();return new BusinessException("TASK_TIMEOUT");}).block();
                    check();if(reply!=null&&reply.getResult()!=null)charge(outputSize(reply));return reply;
                }
                @Override public Flux<ChatResponse> stream(Prompt prompt){
                    return Flux.defer(()->{
                        beforeModel(prompt);
                        return delegate.stream(prompt)
                                .takeUntilOther(Mono.create(sink->cancellation.onRequest(sink::success)))
                                .doOnNext(reply->{check();if(reply.getResult()!=null)charge(outputSize(reply));})
                                .doOnComplete(Run.this::check);
                    });
                }
                @Override public ChatOptions getDefaultOptions(){return delegate.getDefaultOptions();}
            };
        }
        public void complete(){check();jdbc.update("update assistant_task_runs set status='COMPLETED',estimated_tokens=?,finished_at=current_timestamp where id=? and status='RUNNING'",tokens.get(),id);}
        public void fail(Throwable throwable){
            if(failure.get()!=null)return;
            String code="TASK_FAILED";
            for(Throwable cause=throwable;cause!=null;cause=cause.getCause())if(cause instanceof BusinessException){code=cause.getMessage();break;}
            end("FAILED",code!=null&&code.length()<=64?code:"TASK_FAILED");
        }
        private void end(String state,String code){
            if(failure.compareAndSet(null,code))jdbc.update("""
                update assistant_task_runs set status=?,error_code=?,estimated_tokens=?,finished_at=current_timestamp,
                steps=coalesce((select jsonb_agg(case when value->>'status'='RUNNING'
                    then value || jsonb_build_object('status','FAILED','summary','任务已停止，当前步骤未完成') else value end)
                    from jsonb_array_elements(steps)), '[]'::jsonb)
                where id=? and status='RUNNING'
                """,state,code,tokens.get(),id);
        }
        public RuntimeException exception(Throwable original){fail(original);return new BusinessException(failure.get()==null?"TASK_FAILED":failure.get(),original);}
        @Override public void close(){if(timer!=null)timer.dispose();active.remove(id);}
    }
}
