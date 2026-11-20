package com.dong.jokerrag.assistant.agent;

import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;

import java.util.List;

public class AssistantKnowledgeBaseToolResultHolder {

    private KnowledgeTaskContext taskContext;
    public void setTaskContext(KnowledgeTaskContext context) { taskContext=context; }
    public KnowledgeTaskContext taskContext() { return taskContext; }

    private List<AskQuestionResponse.Citation> citations = List.of();
    private KnowledgeBaseSearchState searchState = KnowledgeBaseSearchState.NOT_STARTED;

    public void recordCitations(List<AskQuestionResponse.Citation> citations) {
        this.citations = citations == null ? List.of() : List.copyOf(citations);
        this.searchState = KnowledgeBaseSearchState.COMPLETED;
    }

    public List<AskQuestionResponse.Citation> currentCitations() {
        return taskContext == null ? citations : taskContext.citations();
    }

    public boolean hasCompletedSearch() {
        return searchState == KnowledgeBaseSearchState.COMPLETED;
    }

    enum KnowledgeBaseSearchState {
        NOT_STARTED,
        COMPLETED
    }
}
