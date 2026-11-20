package com.dong.jokerrag.document.controller;

import com.dong.jokerrag.common.api.ApiResponse;
import com.dong.jokerrag.document.model.dto.DocumentQuery;
import com.dong.jokerrag.document.model.dto.UploadDocumentRequest;
import com.dong.jokerrag.document.model.dto.UploadInitRequest;
import com.dong.jokerrag.document.model.dto.UploadChunkRequest;
import com.dong.jokerrag.document.model.vo.DocumentListItemVO;
import com.dong.jokerrag.document.model.vo.DocumentPreviewVO;
import com.dong.jokerrag.document.model.vo.UploadInitResponse;
import com.dong.jokerrag.document.model.vo.UploadStatusResponse;
import com.dong.jokerrag.document.service.DocumentService;
import com.dong.jokerrag.document.service.DocumentUploadService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;
    private final DocumentUploadService documentUploadService;

    public DocumentController(DocumentService documentService, DocumentUploadService documentUploadService) {
        this.documentService = documentService;
        this.documentUploadService = documentUploadService;
    }

    @PostMapping(path = "/upload/init", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<UploadInitResponse> initUpload(
            @RequestBody UploadInitRequest uploadRequest,
            HttpServletRequest request
    ) {
        return ApiResponse.success(documentUploadService.initUpload(request, uploadRequest));
    }

    @PostMapping(path = "/upload/chunks", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UploadStatusResponse> uploadChunk(
            @ModelAttribute UploadChunkRequest uploadRequest,
            HttpServletRequest request
    ) {
        documentUploadService.uploadChunk(request, uploadRequest);
        return ApiResponse.success(documentUploadService.getUploadStatus(request, uploadRequest.uploadId()));
    }

    @GetMapping("/upload/{uploadId}")
    public ApiResponse<UploadStatusResponse> getUploadStatus(
            @PathVariable String uploadId,
            HttpServletRequest request
    ) {
        return ApiResponse.success(documentUploadService.getUploadStatus(request, uploadId));
    }

    @PostMapping("/upload/{uploadId}/complete")
    public ApiResponse<Long> completeUpload(
            @PathVariable String uploadId,
            HttpServletRequest request
    ) {
        return ApiResponse.success(documentUploadService.completeUpload(request, uploadId));
    }

    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Long> uploadDocument(
            @ModelAttribute UploadDocumentRequest uploadRequest,
            HttpServletRequest request
    ) {
        return ApiResponse.success(documentService.uploadDocument(request, uploadRequest));
    }

    @GetMapping
    public List<DocumentListItemVO> listDocuments(
            @ModelAttribute DocumentQuery query,
            HttpServletRequest request
    ) {
        return documentService.listDocuments(request, query);
    }

    @DeleteMapping("/{documentId}")
    public ApiResponse<Void> deleteDocument(
            @PathVariable Long documentId,
            @RequestParam Long groupId,
            HttpServletRequest request
    ) {
        documentService.softDeleteDocument(request, groupId, documentId);
        return ApiResponse.success(null);
    }

    @PostMapping("/{documentId}/retry-ingestion")
    public ApiResponse<Void> retryDocumentIngestion(
            @PathVariable Long documentId,
            @RequestParam Long groupId,
            HttpServletRequest request
    ) {
        documentService.retryFailedDocumentIngestion(request, groupId, documentId);
        return ApiResponse.success(null);
    }

    @GetMapping("/{documentId}/download")
    public ResponseEntity<InputStreamResource> downloadDocument(
            @PathVariable Long documentId,
            @RequestParam Long groupId,
            HttpServletRequest request
    ) {
        DocumentService.Download download = documentService.openDownload(request, groupId, documentId);
        String fileName = safeDownloadFileName(download.fileName(), documentId);
        var response = ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(fileName, StandardCharsets.UTF_8).build().toString());
        if (download.fileSize() != null && download.fileSize() >= 0) response.contentLength(download.fileSize());
        // Spring streams and closes the source; the original object is not buffered in server memory.
        return response.body(new InputStreamResource(download.content()));
    }

    private static String safeDownloadFileName(String original, Long documentId) {
        if (original == null) return "document-" + documentId;
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "_").trim();
        return name.isBlank() || name.equals(".") || name.equals("..") ? "document-" + documentId : name;
    }

    @GetMapping("/{documentId}/preview")
    public DocumentPreviewVO previewDocument(
            @PathVariable Long documentId,
            @RequestParam Long groupId,
            HttpServletRequest request
    ) {
        return documentService.previewDocument(request, groupId, documentId);
    }
}
