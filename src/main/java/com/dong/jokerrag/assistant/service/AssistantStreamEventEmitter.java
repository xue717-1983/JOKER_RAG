package com.dong.jokerrag.assistant.service;

import com.dong.jokerrag.assistant.model.vo.chat.AssistantChatStreamEvent;

public interface AssistantStreamEventEmitter {

    void emit(AssistantChatStreamEvent event);
}
