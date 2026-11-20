package com.dong.jokerrag.assistant.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.streaming.OutputType;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import com.dong.jokerrag.assistant.model.enums.AssistantToolMode;
import com.dong.jokerrag.assistant.model.vo.chat.AssistantAgentResult;
import com.dong.jokerrag.assistant.support.config.AssistantPromptContextBuilder;
import com.dong.jokerrag.assistant.support.config.AssistantRunnableConfigFactory;
import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.modelplatform.runtime.GovernedChatModel;
import com.dong.jokerrag.modelplatform.runtime.ModelInvocationContext;
import com.dong.jokerrag.modelplatform.runtime.ModelInvocationDispatcher;
import com.dong.jokerrag.modelplatform.runtime.ModelCallCancellation;
import com.dong.jokerrag.modelplatform.runtime.ModelRuntimeService;
import com.dong.jokerrag.modelplatform.service.AssistantInstructionProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.function.Consumer;
import java.util.UUID;
import com.dong.jokerrag.assistant.model.vo.task.AgentToolStep;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class AssistantAgentFacade {

    private static final Logger log = LoggerFactory.getLogger(AssistantAgentFacade.class);

    private com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime taskRuntime;
    @org.springframework.beans.factory.annotation.Autowired
    public void setTaskRuntime(com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime runtime){this.taskRuntime=runtime;}

    private final AssistantReactAgentFactory assistantReactAgentFactory;
    private final AssistantRunnableConfigFactory assistantRunnableConfigFactory;
    private final AssistantPromptContextBuilder assistantPromptContextBuilder;
    private final ModelRuntimeService modelRuntimeService;
    private final ModelInvocationDispatcher modelInvocationDispatcher;
    private final AssistantInstructionProfileService instructionProfileService;

    public AssistantAgentFacade(
            AssistantReactAgentFactory assistantReactAgentFactory,
            AssistantRunnableConfigFactory assistantRunnableConfigFactory,
            AssistantPromptContextBuilder assistantPromptContextBuilder,
            ModelRuntimeService modelRuntimeService,
            ModelInvocationDispatcher modelInvocationDispatcher,
            AssistantInstructionProfileService instructionProfileService
    ) {
        this.assistantReactAgentFactory = assistantReactAgentFactory;
        this.assistantRunnableConfigFactory = assistantRunnableConfigFactory;
        this.assistantPromptContextBuilder = assistantPromptContextBuilder;
        this.modelRuntimeService = modelRuntimeService;
        this.modelInvocationDispatcher = modelInvocationDispatcher;
        this.instructionProfileService = instructionProfileService;
    }

    public AssistantAgentResult chat(
            Long userId,
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String userMessage
    ) {
        return chat(userId, sessionId, toolMode, groupId, userMessage, null, null, null);
    }

    public AssistantAgentResult chat(
            Long userId,
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String userMessage,
            String turnId,
            String requestId,
            Long userMessageId
    ) {
        // 这里把“仅对话模式”的运行时输入收口成两部分：
        // 1) instruction：系统提示词
        // 2) runnableConfig：session/user/toolMode 等 metadata，供 hooks 在 BEFORE_MODEL 阶段读取
        ResolvedAgentContext context = resolveContext(userId, sessionId,
                new ModelRuntimeService.InvocationCorrelation(
                        turnId == null ? UUID.randomUUID().toString() : turnId, requestId, userMessageId, null, sessionId
                ), null);
        String instruction = assistantPromptContextBuilder.buildChatInstruction(
                userId,
                sessionId,
                toolMode,
                groupId,
                context.instruction().content()
        );
        RunnableConfig runnableConfig = assistantRunnableConfigFactory.create(
                userId,
                sessionId,
                toolMode,
                groupId
        );
        // 当前虽然是“仅对话模式”，底层仍然使用 ReactAgent，只是 system prompt 已改成纯对话风格。
        AssistantKnowledgeBaseToolResultHolder resultHolder = new AssistantKnowledgeBaseToolResultHolder();
        var task=toolMode==AssistantToolMode.AGENT && taskRuntime!=null ? taskRuntime.begin(userId,sessionId,groupId,requestId,null) : null;
        try {
        if (toolMode == AssistantToolMode.AGENT) {
            var tools=new KnowledgeTaskContext(userId,sessionId,groupId,task==null?null:task.cancellation(),null);
            tools.setRuntime(task);resultHolder.setTaskContext(tools);
        }
        ReactAgent agent = assistantReactAgentFactory.createAgent(task==null?context.chatModel():task.model(context.chatModel()), instruction, toolMode, userId, groupId, resultHolder);
        AssistantMessage assistantMessage;
        try {
            assistantMessage = agent.call(userMessage, runnableConfig);
        } catch (GraphRunnerException exception) {
            throw new BusinessException("助手调用失败", exception);
        }
        if (log.isDebugEnabled()) {
            log.debug(
                    "AssistantAgentFacade.chat result. userId={}, sessionId={}, toolMode={}, groupId={}, replyLength={}, hasToolCalls={}, toolCallCount={}",
                    userId,
                    sessionId,
                    toolMode,
                    groupId,
                    assistantMessage == null || assistantMessage.getText() == null ? 0 : assistantMessage.getText().length(),
                    assistantMessage != null && assistantMessage.hasToolCalls(),
                    assistantMessage == null || assistantMessage.getToolCalls() == null ? 0 : assistantMessage.getToolCalls().size()
            );
        }
        if (assistantMessage == null || assistantMessage.getText() == null || assistantMessage.getText().isBlank()) {
            throw new BusinessException("助手返回内容为空");
        }
        if(task!=null)task.complete();
        return result(assistantMessage.getText(), resultHolder,task);
        } catch(Exception e){if(task!=null)throw task.exception(e);if(e instanceof RuntimeException r)throw r;throw new BusinessException("助手调用失败",e);}
        finally{if(task!=null)task.close();}
    }

    public AssistantAgentResult streamChat(
            Long userId,
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String userMessage,
            Consumer<String> deltaConsumer
    ) {
        return streamChat(userId, sessionId, toolMode, groupId, userMessage, deltaConsumer, new ModelCallCancellation(), null, null, null);
    }

    public AssistantAgentResult streamChat(
            Long userId,
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String userMessage,
            Consumer<String> deltaConsumer,
            ModelCallCancellation cancellation
    ) {
        return streamChat(userId, sessionId, toolMode, groupId, userMessage, deltaConsumer, cancellation, null, null, null);
    }

    public AssistantAgentResult streamChat(
            Long userId,
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String userMessage,
            Consumer<String> deltaConsumer,
            ModelCallCancellation cancellation,
            String turnId,
            String requestId,
            Long userMessageId
    ) {
        return streamChat(userId,sessionId,toolMode,groupId,userMessage,deltaConsumer,cancellation,turnId,requestId,userMessageId,null);
    }

    public AssistantAgentResult streamChat(Long userId, Long sessionId, AssistantToolMode toolMode, Long groupId,
            String userMessage, Consumer<String> deltaConsumer, ModelCallCancellation cancellation,
            String turnId, String requestId, Long userMessageId, Consumer<AgentToolStep> stepConsumer) {
        ResolvedAgentContext context = resolveContext(userId, sessionId,
                new ModelRuntimeService.InvocationCorrelation(
                        turnId == null ? UUID.randomUUID().toString() : turnId, requestId, userMessageId, null, sessionId
                ), cancellation);
        String instruction = assistantPromptContextBuilder.buildChatInstruction(
                userId,
                sessionId,
                toolMode,
                groupId,
                context.instruction().content()
        );
        RunnableConfig runnableConfig = assistantRunnableConfigFactory.create(
                userId,
                sessionId,
                toolMode,
                groupId
        );
        AssistantKnowledgeBaseToolResultHolder resultHolder = new AssistantKnowledgeBaseToolResultHolder();
        var task=toolMode==AssistantToolMode.AGENT && taskRuntime!=null ? taskRuntime.begin(userId,sessionId,groupId,requestId,cancellation) : null;
        try {
        if (toolMode == AssistantToolMode.AGENT) {
            var tools=new KnowledgeTaskContext(userId,sessionId,groupId,cancellation,stepConsumer);
            tools.setRuntime(task);resultHolder.setTaskContext(tools);
        }
        ReactAgent agent = assistantReactAgentFactory.createAgent(task==null?context.chatModel():task.model(context.chatModel()), instruction, toolMode, userId, groupId, resultHolder);
        StringBuilder finalReply = new StringBuilder();
        try {
            // stream() 返回的是图执行过程中的节点输出，这里只抽取模型实际产出的文本 delta。
            Flux<NodeOutput> stream = agent.stream(userMessage, runnableConfig);
            cancellation.bind(() -> stream
                    .doOnNext(output -> {
                        if (!cancellation.isRequested()) {
                            if (toolMode == AssistantToolMode.AGENT) handleTaskStreamingOutput(output, deltaConsumer, finalReply);
                            else handleStreamingOutput(output, deltaConsumer, finalReply);
                        }
                    })
                    .blockLast());
        } catch (BusinessException exception) {
            throw exception;
        } catch (GraphRunnerException exception) {
            throw new BusinessException("助手调用失败", exception);
        }
        String reply = finalReply.toString().trim();
        if (log.isDebugEnabled()) {
            log.debug(
                    "AssistantAgentFacade.streamChat result. userId={}, sessionId={}, toolMode={}, groupId={}, replyLength={}, citationCount={}",
                    userId,
                    sessionId,
                    toolMode,
                    groupId,
                    reply.length(),
                    resultHolder.currentCitations().size()
            );
        }
        if (cancellation.isRequested()) {
            throw new BusinessException(cancellation.isHardTimedOut() ? "CALL_TIMEOUT" : "CALL_CANCELLED");
        }
        if (reply.isBlank()) {
            throw new BusinessException("助手返回内容为空");
        }
        if(task!=null)task.complete();
        return result(reply, resultHolder,task);
        } catch(Exception e){if(task!=null)throw task.exception(e);if(e instanceof RuntimeException r)throw r;throw new BusinessException("助手调用失败",e);}
        finally{if(task!=null)task.close();}
    }

    private AssistantAgentResult result(String reply, AssistantKnowledgeBaseToolResultHolder holder,
            com.dong.jokerrag.assistant.service.KnowledgeTaskRuntime.Run task) {
        String payload=null;
        if(holder.taskContext()!=null) {
            try {
                java.util.Map<String,Object> data=new java.util.LinkedHashMap<>();
                data.put("citations",holder.currentCitations());data.put("steps",holder.taskContext().steps());data.put("reports",holder.taskContext().reports());
                if(task!=null)data.put("task",task.snapshot());
                payload=new ObjectMapper().findAndRegisterModules().writeValueAsString(data);
            } catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
        }
        return new AssistantAgentResult(reply,holder.currentCitations(),payload);
    }

    private void handleTaskStreamingOutput(NodeOutput output, Consumer<String> consumer, StringBuilder reply) {
        if(output instanceof StreamingOutput streaming && streaming.message() instanceof AssistantMessage message
                && streaming.getOutputType()==OutputType.AGENT_MODEL_FINISHED) {
            if(message.hasToolCalls()) { reply.setLength(0); return; }
            if(message.getText()!=null && !message.getText().isBlank()) {
                if(reply.isEmpty())consumer.accept(message.getText());
                reply.setLength(0);reply.append(message.getText());return;
            }
        }
        handleStreamingOutput(output,consumer,reply);
    }

    private void handleStreamingOutput(
            NodeOutput output,
            Consumer<String> deltaConsumer,
            StringBuilder finalReply
    ) {
        if (!(output instanceof StreamingOutput streamingOutput)) {
            return;
        }
        OutputType type = streamingOutput.getOutputType();
        Message message = streamingOutput.message();
        if (!(message instanceof AssistantMessage assistantMessage)) {
            return;
        }
        if (type == OutputType.AGENT_MODEL_STREAMING) {
            // 正常流式路径下，模型边生成边向前端透传文本。
            String delta = normalizeStreamingDelta(assistantMessage.getText(), finalReply.toString());
            if (delta.isBlank()) {
                return;
            }
            finalReply.append(delta);
            deltaConsumer.accept(delta);
            return;
        }
        if (type == OutputType.AGENT_MODEL_FINISHED
                && !assistantMessage.hasToolCalls()
                && finalReply.isEmpty()) {
            // 某些情况下模型不会走 streaming delta，而是一次性在 finished 节点返回完整文本，这里兜底补发。
            String fullText = assistantMessage.getText();
            if (fullText == null || fullText.isBlank()) {
                return;
            }
            finalReply.append(fullText);
            deltaConsumer.accept(fullText);
        }
    }

    private String normalizeStreamingDelta(String candidateText, String accumulatedReply) {
        if (candidateText == null || candidateText.isBlank()) {
            return "";
        }
        if (accumulatedReply.isEmpty()) {
            return candidateText;
        }
        // Spring AI Alibaba 的流式节点在某些模型下会反复返回“截至当前的全文”，
        // 这里需要把累计前缀裁掉，转换成真正的增量 delta，再交给前端做 append。
        if (candidateText.startsWith(accumulatedReply)) {
            return candidateText.substring(accumulatedReply.length());
        }
        return candidateText;
    }

    private String abbreviate(String text) {
        if (text == null) {
            return null;
        }
        String normalized = text.replace("\r\n", "\n").replace('\n', ' ').trim();
        if (normalized.length() > 200) {
            return normalized.substring(0, 200) + "...";
        }
        return normalized;
    }

    private ResolvedAgentContext resolveContext(Long userId, Long sessionId) {
        return resolveContext(userId, sessionId, null, null);
    }

    private ResolvedAgentContext resolveContext(Long userId, Long sessionId, ModelCallCancellation cancellation) {
        return resolveContext(userId, sessionId, null, cancellation);
    }

    private ResolvedAgentContext resolveContext(
            Long userId,
            Long sessionId,
            ModelRuntimeService.InvocationCorrelation correlation,
            ModelCallCancellation cancellation
    ) {
        if (correlation == null) {
            correlation = new ModelRuntimeService.InvocationCorrelation(UUID.randomUUID().toString(), null, null, null, sessionId);
        }
        ModelInvocationContext modelContext = modelRuntimeService.resolveAssistant(userId, sessionId, correlation);
        AssistantInstructionProfileService.ResolvedInstruction instruction =
                instructionProfileService.resolveCurrentForSession(userId, sessionId);
        ModelInvocationContext governedContext = modelContext.withInstruction(new ModelInvocationContext.InstructionSnapshot(
                instruction.profileId(), instruction.versionId(), instruction.version()));
        return new ResolvedAgentContext(new GovernedChatModel(governedContext, modelInvocationDispatcher, cancellation), instruction);
    }

    private record ResolvedAgentContext(GovernedChatModel chatModel,
                                        AssistantInstructionProfileService.ResolvedInstruction instruction) { }
}
