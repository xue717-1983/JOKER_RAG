package com.dong.jokerrag.assistant.model.vo.chat;

import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;

import java.util.List;

public record AssistantAgentResult(
        String reply,
        List<AskQuestionResponse.Citation> citations,
        String structuredPayload
) {

    public AssistantAgentResult(String reply, List<AskQuestionResponse.Citation> citations) {
        this(reply, citations, null);
    }

    public AssistantAgentResult {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }

    public static AssistantAgentResult withoutCitations(String reply) {
        return new AssistantAgentResult(reply, List.of());
    }
}
