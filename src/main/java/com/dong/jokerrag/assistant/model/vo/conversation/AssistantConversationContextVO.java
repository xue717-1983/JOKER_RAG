package com.dong.jokerrag.assistant.model.vo.conversation;

import com.dong.jokerrag.assistant.model.vo.message.AssistantMessageVO;

import java.util.List;

public record AssistantConversationContextVO(
        List<AssistantMessageVO> recentMessages
) {
}
