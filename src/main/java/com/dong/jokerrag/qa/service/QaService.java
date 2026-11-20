package com.dong.jokerrag.qa.service;

import com.dong.jokerrag.groupmembership.service.GroupMembershipService;
import com.dong.jokerrag.identity.service.CurrentUserService;
import com.dong.jokerrag.qa.model.dto.AskQuestionRequest;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

@Service
public class QaService {

    private final GroupMembershipService groupMembershipService;
    private final QaChatService qaChatService;
    private final CurrentUserService currentUserService;
    private final QaHistoryService historyService;

    public QaService(
            GroupMembershipService groupMembershipService,
            QaChatService qaChatService,
            CurrentUserService currentUserService,
            QaHistoryService historyService
    ) {
        this.groupMembershipService = groupMembershipService;
        this.qaChatService = qaChatService;
        this.currentUserService = currentUserService;
        this.historyService = historyService;
    }

    public AskQuestionResponse ask(HttpServletRequest request, AskQuestionRequest askQuestionRequest) {
        Long groupId = askQuestionRequest.getGroupId();
        groupMembershipService.requireGroupReadable(request, groupId);
        CurrentUserService.CurrentUser currentUser = currentUserService.requireBusinessUser(request);
        AskQuestionResponse result = qaChatService.ask(currentUser.userId(), groupId, askQuestionRequest.getQuestion());
        Long historyId = historyService.save(currentUser.userId(), groupId, askQuestionRequest.getQuestion(), result);
        return result.withHistoryId(historyId);
    }
}
