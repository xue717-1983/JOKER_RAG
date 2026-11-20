package com.dong.jokerrag.qa.model.vo;

import java.time.OffsetDateTime;

public record QaHistoryDetail(Long historyId, Long groupId, String question, AskQuestionResponse result,
                              OffsetDateTime createdAt) {
}
