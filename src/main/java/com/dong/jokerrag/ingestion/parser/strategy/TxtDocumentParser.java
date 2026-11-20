package com.dong.jokerrag.ingestion.parser.strategy;

import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.ingestion.parser.support.TextDecodingSupport;

import java.io.InputStream;

public class TxtDocumentParser implements DocumentParser {

    @Override
    public boolean supports(String extension) {
        return "txt".equalsIgnoreCase(extension);
    }

    @Override
    public String parse(InputStream inputStream) {
        return normalizeText(TextDecodingSupport.decode(inputStream, "TXT 文档解析失败"));
    }

    private String normalizeText(String content) {
        return content.replace("\r\n", "\n").replace('\r', '\n').trim();
    }
}
