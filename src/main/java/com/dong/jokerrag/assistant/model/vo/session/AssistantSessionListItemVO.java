package com.dong.jokerrag.assistant.model.vo.session;

import java.time.LocalDateTime;

public record AssistantSessionListItemVO(
        Long sessionId,
        String title,
        LocalDateTime lastMessageAt,
        Long currentModelConnectionId,
        Long currentModelId,
        Long currentInstructionProfileId
) {
}
