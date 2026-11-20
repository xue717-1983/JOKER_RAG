package com.dong.jokerrag.document;

import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.common.exception.GlobalExceptionHandler;
import com.dong.jokerrag.document.controller.DocumentController;
import com.dong.jokerrag.document.mapper.DocumentMapper;
import com.dong.jokerrag.document.model.entity.DocumentEntity;
import com.dong.jokerrag.document.service.DocumentService;
import com.dong.jokerrag.document.service.DocumentUploadService;
import com.dong.jokerrag.groupmembership.service.GroupMembershipService;
import com.dong.jokerrag.identity.service.CurrentUserService;
import com.dong.jokerrag.ingestion.vector.VectorIngestionService;
import com.dong.jokerrag.retrieval.elasticsearch.ElasticsearchChunkIndexService;
import com.dong.jokerrag.storage.service.ObjectStorageService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DocumentDownloadTest {
    private final DocumentMapper mapper = mock(DocumentMapper.class);
    private final GroupMembershipService membership = mock(GroupMembershipService.class);
    private final ObjectStorageService storage = mock(ObjectStorageService.class);
    private final DocumentService service = new DocumentService(mapper, membership, mock(CurrentUserService.class), storage,
            mock(VectorIngestionService.class), mock(ElasticsearchChunkIndexService.class), mock(ApplicationEventPublisher.class));
    private final HttpServletRequest request = new MockHttpServletRequest();

    private DocumentEntity document(String status) {
        var doc = new DocumentEntity();
        doc.setId(12L);
        doc.setGroupId(2001L);
        doc.setFileName("原始部署文档.docx");
        doc.setFileSize(5L);
        doc.setStorageBucket("private-documents");
        doc.setStorageObjectKey("groups/2001/original.docx");
        doc.setStatus(status);
        doc.setDeleted(false);
        return doc;
    }

    @Test
    void readsOriginalStoredBytesForReadyProcessingAndFailedDocuments() throws Exception {
        for (String status : new String[]{"READY", "PROCESSING", "FAILED"}) {
            var doc = document(status);
            byte[] bytes = new byte[]{0, 1, 2, (byte) 255, 90};
            when(mapper.selectByIdAndGroupId(12L, 2001L)).thenReturn(doc);
            when(storage.getObject(doc.getStorageBucket(), doc.getStorageObjectKey())).thenReturn(new ByteArrayInputStream(bytes));
            var download = service.openDownload(request, 2001L, 12L);
            try (var content = download.content()) {
                assertThat(content.readAllBytes()).isEqualTo(bytes);
            }
            assertThat(download.fileName()).isEqualTo(doc.getFileName());
            assertThat(download.fileSize()).isEqualTo(5L);
        }
        var order = inOrder(membership, mapper, storage);
        order.verify(membership).requireGroupReadable(request, 2001L);
        order.verify(mapper).selectByIdAndGroupId(12L, 2001L);
        order.verify(storage).getObject("private-documents", "groups/2001/original.docx");
    }

    @Test
    void deniesNonMembersBeforeAccessingMetadataOrStorage() {
        doThrow(new BusinessException("当前用户不是目标群组成员")).when(membership).requireGroupReadable(request, 2001L);
        assertThatThrownBy(() -> service.openDownload(request, 2001L, 12L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(mapper, storage);
    }

    @Test
    void neverReadsDeletedMissingOrWrongGroupFiles() {
        when(mapper.selectByIdAndGroupId(12L, 2001L)).thenReturn(null);
        assertThatThrownBy(() -> service.openDownload(request, 2001L, 12L)).hasMessage("文档不存在或已删除");
        var deleted = document("READY");
        deleted.setDeleted(true);
        when(mapper.selectByIdAndGroupId(12L, 2001L)).thenReturn(deleted);
        assertThatThrownBy(() -> service.openDownload(request, 2001L, 12L)).hasMessage("文档不存在或已删除");
        verifyNoInteractions(storage);
    }

    @Test
    void rejectsInvalidIdsWithoutReadingStorage() {
        assertThatThrownBy(() -> service.openDownload(request, 0L, 12L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.openDownload(request, 2001L, -1L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(mapper, storage);
    }

    @Test
    void reportsStorageFailureBeforeSendingAnAttachment() {
        var doc = document("FAILED");
        when(mapper.selectByIdAndGroupId(12L, 2001L)).thenReturn(doc);
        when(storage.getObject(doc.getStorageBucket(), doc.getStorageObjectKey())).thenThrow(new BusinessException("对象存储读取失败"));
        assertThatThrownBy(() -> service.openDownload(request, 2001L, 12L)).hasMessage("对象存储读取失败");
    }

    @Test
    void streamsBinaryAttachmentWithUnicodeFilenameAndClosesSource() throws Exception {
        byte[] bytes = "原始文件包含中文与完整内容，不是预览截断。".repeat(30).getBytes(StandardCharsets.UTF_8);
        var stream = new TrackedStream(bytes);
        var mockedService = mock(DocumentService.class);
        String fileName = "部署步骤（修订版）2026.docx";
        when(mockedService.openDownload(any(), eq(2001L), eq(12L)))
                .thenReturn(new DocumentService.Download(fileName, (long) bytes.length, stream));
        var mvc = MockMvcBuilders.standaloneSetup(new DocumentController(mockedService, mock(DocumentUploadService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var response = mvc.perform(get("/api/documents/12/download").param("groupId", "2001"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/octet-stream"))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(bytes.length)))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse();
        var disposition = ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertThat(disposition.getType()).isEqualTo("attachment");
        assertThat(disposition.getFilename()).isEqualTo(fileName);
        assertThat(stream.closed).isTrue();
    }

    @Test
    void stripsPathAndControlCharactersFromAttachmentName() throws Exception {
        var mockedService = mock(DocumentService.class);
        when(mockedService.openDownload(any(), eq(2001L), eq(12L)))
                .thenReturn(new DocumentService.Download("../备份\r\n.docx", 1L, new ByteArrayInputStream(new byte[]{1})));
        var mvc = MockMvcBuilders.standaloneSetup(new DocumentController(mockedService, mock(DocumentUploadService.class))).build();
        String header = mvc.perform(get("/api/documents/12/download").param("groupId", "2001"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(header).doesNotContain("\r", "\n", "../");
        assertThat(ContentDisposition.parse(header).getFilename()).isEqualTo("备份__.docx");
    }

    @Test
    void returnsJsonErrorsWithoutPretendingTheyAreDownloadedFiles() throws Exception {
        var mockedService = mock(DocumentService.class);
        when(mockedService.openDownload(any(), eq(2001L), eq(12L))).thenThrow(new BusinessException("文档不存在或已删除"));
        var mvc = MockMvcBuilders.standaloneSetup(new DocumentController(mockedService, mock(DocumentUploadService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/documents/12/download").param("groupId", "2001"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("文档不存在或已删除"))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
    }

    private static class TrackedStream extends ByteArrayInputStream {
        boolean closed;
        TrackedStream(byte[] bytes) { super(bytes); }
        @Override public void close() throws IOException { closed = true; super.close(); }
    }
}
