package com.dong.jokerrag.document.service;

public record DocumentIngestionRequestedEvent(
        Long documentId,
        Long groupId
) {
}
