package com.dong.jokerrag.qa.model.vo;

import java.time.OffsetDateTime;

public record QaHistoryItem(Long historyId, Long groupId, String question, boolean answered,
                            OffsetDateTime createdAt) {
}
