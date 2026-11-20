package com.dong.jokerrag.qa.model.vo;

import java.util.List;

public record QaHistoryPage(List<QaHistoryItem> items, boolean hasMore) {
}
