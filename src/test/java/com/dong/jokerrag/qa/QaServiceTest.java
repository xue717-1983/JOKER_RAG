package com.dong.jokerrag.qa;

import com.dong.jokerrag.groupmembership.service.GroupMembershipService;
import com.dong.jokerrag.identity.service.CurrentUserService;
import com.dong.jokerrag.qa.model.dto.AskQuestionRequest;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;
import com.dong.jokerrag.qa.service.QaChatService;
import com.dong.jokerrag.qa.service.QaService;
import com.dong.jokerrag.qa.service.QaHistoryService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QaServiceTest {

    @Test
    void shouldRequireReadablePermissionBeforeAsking() {
        GroupMembershipService groupMembershipService = mock(GroupMembershipService.class);
        QaChatService qaChatService = mock(QaChatService.class);
        CurrentUserService currentUserService = mock(CurrentUserService.class);
        QaHistoryService historyService = mock(QaHistoryService.class);
        QaService qaService = new QaService(groupMembershipService, qaChatService, currentUserService, historyService);
        HttpServletRequest request = mock(HttpServletRequest.class);
        AskQuestionRequest askQuestionRequest = new AskQuestionRequest();
        askQuestionRequest.setGroupId(2001L);
        askQuestionRequest.setQuestion("产品团队如何安排迭代？");
        AskQuestionResponse expected = new AskQuestionResponse(
                true,
                "根据当前资料，产品团队每两周发布一次。",
                null,
                null,
                java.util.List.of()
        );
        when(currentUserService.requireBusinessUser(request)).thenReturn(new CurrentUserService.CurrentUser(7L, "u7", "用户"));
        when(qaChatService.ask(7L, 2001L, "产品团队如何安排迭代？")).thenReturn(expected);

        when(historyService.save(7L, 2001L, "产品团队如何安排迭代？", expected)).thenReturn(21L);
        AskQuestionResponse actual = qaService.ask(request, askQuestionRequest);

        assertThat(actual).isEqualTo(expected.withHistoryId(21L));
        verify(historyService).save(7L, 2001L, "产品团队如何安排迭代？", expected);
        verify(groupMembershipService).requireGroupReadable(request, 2001L);
        verify(currentUserService).requireBusinessUser(request);
        verify(qaChatService).ask(7L, 2001L, "产品团队如何安排迭代？");
    }

    @Test
    void returnsPersistedIdAndDoesNotSaveWhenModelInvocationFails() {
        var membership = mock(GroupMembershipService.class);
        var chat = mock(QaChatService.class);
        var currentUser = mock(CurrentUserService.class);
        var history = mock(QaHistoryService.class);
        var service = new QaService(membership, chat, currentUser, history);
        var request = mock(HttpServletRequest.class);
        var question = new AskQuestionRequest();
        question.setGroupId(2001L);
        question.setQuestion("问题");
        when(currentUser.requireBusinessUser(request)).thenReturn(new CurrentUserService.CurrentUser(7L, "u7", "用户"));
        var refusal = AskQuestionResponse.unanswered("INSUFFICIENT_EVIDENCE", "证据不足", java.util.List.of());
        when(chat.ask(7L, 2001L, "问题")).thenReturn(refusal);
        when(history.save(7L, 2001L, "问题", refusal)).thenReturn(12L);
        assertThat(service.ask(request, question).historyId()).isEqualTo(12L);
        org.mockito.Mockito.clearInvocations(history);
        when(chat.ask(7L, 2001L, "问题")).thenThrow(new IllegalStateException("模型调用失败"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.ask(request, question)).isInstanceOf(IllegalStateException.class);
        org.mockito.Mockito.verifyNoInteractions(history);
    }
}
