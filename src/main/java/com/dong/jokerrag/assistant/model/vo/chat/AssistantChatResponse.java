package com.dong.jokerrag.assistant.model.vo.chat;

import com.dong.jokerrag.assistant.model.enums.AssistantToolMode;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;

import java.util.List;

public record AssistantChatResponse(
        Long sessionId,
        Long messageId,
        String reply,
        AssistantToolMode toolMode,
        Long groupId,
        List<AskQuestionResponse.Citation> citations,
        String turnId,
        String status,
        String structuredPayload
) {
    public AssistantChatResponse(Long sessionId, Long messageId, String reply, AssistantToolMode toolMode,
                                 Long groupId, List<AskQuestionResponse.Citation> citations, String turnId, String status) {
        this(sessionId, messageId, reply, toolMode, groupId, citations, turnId, status, null);
    }

    public AssistantChatResponse(
            Long sessionId,
            Long messageId,
            String reply,
            AssistantToolMode toolMode,
            Long groupId,
            List<AskQuestionResponse.Citation> citations
    ) {
        this(sessionId, messageId, reply, toolMode, groupId, citations, null, "COMPLETED");
    }
}
