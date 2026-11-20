package com.dong.jokerrag.assistant.model.vo.chat;

import com.dong.jokerrag.assistant.model.enums.AssistantToolMode;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;

import java.util.List;

public record AssistantChatStreamEvent(
        String event,
        Long sessionId,
        AssistantToolMode toolMode,
        Long groupId,
        String delta,
        Long messageId,
        String reply,
        List<AskQuestionResponse.Citation> citations,
        String error,
        com.dong.jokerrag.assistant.model.vo.task.AgentToolStep step,
        String structuredPayload
) {

    public AssistantChatStreamEvent(String event, Long sessionId, AssistantToolMode toolMode, Long groupId,
                                    String delta, Long messageId, String reply, List<AskQuestionResponse.Citation> citations, String error) {
        this(event,sessionId,toolMode,groupId,delta,messageId,reply,citations,error,null,null);
    }
    public AssistantChatStreamEvent withPayload(String payload) {
        return new AssistantChatStreamEvent(event,sessionId,toolMode,groupId,delta,messageId,reply,citations,error,step,payload);
    }
    public static AssistantChatStreamEvent tool(Long sessionId, Long groupId,
            com.dong.jokerrag.assistant.model.vo.task.AgentToolStep step) {
        return new AssistantChatStreamEvent("tool",sessionId,AssistantToolMode.AGENT,groupId,null,null,null,List.of(),null,step,null);
    }

    public static AssistantChatStreamEvent start(
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId
    ) {
        return new AssistantChatStreamEvent(
                "start",
                sessionId,
                toolMode,
                groupId,
                null,
                null,
                null,
                List.of(),
                null
        );
    }

    public static AssistantChatStreamEvent delta(
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String delta
    ) {
        return new AssistantChatStreamEvent(
                "delta",
                sessionId,
                toolMode,
                groupId,
                delta,
                null,
                null,
                List.of(),
                null
        );
    }

    public static AssistantChatStreamEvent done(
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            Long messageId,
            String reply,
            List<AskQuestionResponse.Citation> citations
    ) {
        return new AssistantChatStreamEvent(
                "done",
                sessionId,
                toolMode,
                groupId,
                null,
                messageId,
                reply,
                citations == null ? List.of() : citations,
                null
        );
    }

    public static AssistantChatStreamEvent error(
            Long sessionId,
            AssistantToolMode toolMode,
            Long groupId,
            String error
    ) {
        return new AssistantChatStreamEvent(
                "error",
                sessionId,
                toolMode,
                groupId,
                null,
                null,
                null,
                List.of(),
                error
        );
    }
}
