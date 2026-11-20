package com.dong.jokerrag.storage.service;

import com.dong.jokerrag.common.exception.BusinessException;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.io.InputStream;

@Service
@Conditional(ObjectStorageConfiguredCondition.Unconfigured.class)
public class MissingObjectStorageService implements ObjectStorageService {

    private final String bucket;

    public MissingObjectStorageService(Environment environment) {
        this.bucket = environment.getProperty("storage.minio.bucket", "joker-rag-documents");
    }

    @Override
    public String getDefaultBucket() {
        return bucket;
    }

    @Override
    public InputStream getObject(String bucket, String objectKey) {
        throw new BusinessException("对象存储未配置");
    }

    @Override
    public void putObject(String bucket, String objectKey, InputStream inputStream, long objectSize, String contentType) {
        throw new BusinessException("对象存储未配置");
    }

    @Override
    public void composeObject(String bucket, String targetObjectKey, java.util.List<String> sourceObjectKeys, String contentType) {
        throw new BusinessException("对象存储未配置");
    }

    @Override
    public void deleteObject(String bucket, String objectKey) {
        throw new BusinessException("对象存储未配置");
    }
}
