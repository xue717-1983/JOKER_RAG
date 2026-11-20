package com.dong.jokerrag.ingestion.service;

public interface DocumentIngestionProcessor {

    void process(Long documentId, Long groupId);
}
