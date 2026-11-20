package com.dong.jokerrag.assistant.model.dto.message;

import com.dong.jokerrag.assistant.model.enums.AssistantToolMode;

public record AssistantMessageCreateDTO(
        Long sessionId,
        AssistantToolMode toolMode,
        Long groupId,
        String content,
        String structuredPayload
) {
}
