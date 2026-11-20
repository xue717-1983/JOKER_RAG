package com.dong.jokerrag;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.dong.jokerrag.ingestion.service.DocumentIngestionProcessor;

@SpringBootTest
class ContextLoadTest {

    @MockBean
    private DocumentIngestionProcessor documentIngestionProcessor;

    @Test
    void contextLoads() {
    }
}
