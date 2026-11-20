package com.dong.jokerrag.assistant.service;

import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.common.exception.ForbiddenException;
import com.dong.jokerrag.document.service.DocumentService;
import com.dong.jokerrag.storage.service.ObjectStorageService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.io.ByteArrayInputStream;

/** Human approval is bound to immutable server-owned bytes, group and actor; publish is serialized per report. */
@Service
public class ReportPublicationService {
    private final JdbcTemplate jdbc;
    private final KnowledgeTaskAccess access;
    private final ObjectStorageService storage;
    private final DocumentService documents;
    public ReportPublicationService(JdbcTemplate jdbc,KnowledgeTaskAccess access,ObjectStorageService storage,DocumentService documents){
        this.jdbc=jdbc;this.access=access;this.storage=storage;this.documents=documents;
    }
    public record Publication(String reportId,Long groupId,String groupName,String fileName,Long documentId,
                              String documentStatus,boolean canPublish,String reason){}
    public record Approval(String approvalId,String reportId,String contentHash,String title,String markdown,
                           Long groupId,String groupName,String fileName,LocalDateTime expiresAt){}
    private record Report(String id,Long userId,Long sessionId,Long groupId,String title,String markdown,Long documentId){}
    private Report owned(Long userId,String reportId,boolean lock){
        List<Report> rows=jdbc.query("select id,user_id,session_id,group_id,title,markdown,published_document_id from assistant_reports where id=? and user_id=?"+(lock?" for update":""),
                (rs,n)->new Report(rs.getString(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),rs.getString(5),rs.getString(6),rs.getObject(7,Long.class)),reportId,userId);
        if(rows.isEmpty())throw new BusinessException("报告不存在或无访问权限");
        Report report=rows.getFirst();access.requireScope(userId,report.sessionId(),report.groupId());return report;
    }
    public Publication status(Long userId,String reportId){return view(owned(userId,reportId,false));}
    private Publication view(Report r){
        String group=jdbc.queryForObject("select group_name from groups where id=?",String.class,r.groupId());
        String role=jdbc.queryForObject("select role from group_memberships where group_id=? and user_id=?",String.class,r.groupId(),r.userId());
        String state=r.documentId()==null?null:jdbc.queryForObject("select case when deleted then 'DELETED' else status end from documents where id=?",String.class,r.documentId());
        boolean allowed=r.documentId()==null&&"OWNER".equals(role);
        return new Publication(r.id(),r.groupId(),group,fileName(r),r.documentId(),state,allowed,
                r.documentId()!=null?"报告已入库，不会重复创建文档":"OWNER".equals(role)?"确认后将创建文档并开始解析":"只有当前知识库所有者可以将报告入库");
    }
    @Transactional
    public Approval prepare(Long userId,String reportId){
        Report r=owned(userId,reportId,true);requireWriter(r);
        if(r.documentId()!=null)throw new BusinessException("报告已入库，请直接打开已有文档");
        String id=UUID.randomUUID().toString(),hash=approvalHash(r);LocalDateTime expires=LocalDateTime.now().plusMinutes(10);
        // A later preview invalidates an older unsubmitted preview in this account.
        jdbc.update("update assistant_report_approvals set status='REJECTED' where report_id=? and user_id=? and status='PENDING'",reportId,userId);
        jdbc.update("insert into assistant_report_approvals(id,report_id,user_id,content_hash,expires_at) values(?,?,?,?,?)",id,reportId,userId,hash,expires);
        return new Approval(id,r.id(),hash,r.title(),r.markdown(),r.groupId(),view(r).groupName(),fileName(r),expires);
    }
    @Transactional
    public void reject(Long userId,String reportId,String approvalId){
        owned(userId,reportId,true);
        jdbc.update("update assistant_report_approvals set status='REJECTED' where id=? and report_id=? and user_id=? and status='PENDING'",approvalId,reportId,userId);
    }
    @Transactional
    public Publication publish(Long userId,String reportId,String approvalId,String contentHash){
        Report r=owned(userId,reportId,true);
        // Lock the active membership while committing the write. Revocation and publication serialize.
        requireWriter(r);
        List<Map<String,Object>> approvals=jdbc.queryForList("select content_hash,expires_at,status,document_id from assistant_report_approvals where id=? and report_id=? and user_id=? for update",approvalId,reportId,userId);
        if(approvals.isEmpty())throw new BusinessException("确认凭据不存在，请重新预览报告");
        Map<String,Object> approval=approvals.getFirst();
        if(contentHash==null||!contentHash.equals(approval.get("content_hash"))||!contentHash.equals(approvalHash(r)))
            throw new BusinessException("报告内容已变更，请重新预览后确认");
        if("REJECTED".equals(approval.get("status")))throw new BusinessException("本次确认已取消，请重新预览");
        // Successful retry returns the same document even after the confirmation window expires.
        if(r.documentId()!=null)return view(r);
        LocalDateTime expiry=((java.sql.Timestamp)approval.get("expires_at")).toLocalDateTime();
        if(expiry.isBefore(LocalDateTime.now()))throw new BusinessException("确认已过期，请重新预览后提交");
        if(!"PENDING".equals(approval.get("status")))throw new BusinessException("确认状态无效");
        byte[] bytes=r.markdown().getBytes(StandardCharsets.UTF_8);
        String bucket=storage.getDefaultBucket();
        String key="groups/"+r.groupId()+"/users/"+userId+"/agent-reports/"+r.id()+"/"+UUID.randomUUID()+".md";
        // The row lock deduplicates committed publications. Isolated attempt keys ensure rollback cleanup
        // cannot delete a concurrent retry's successful upload after the database releases its lock.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCompletion(int state){
                if(state!=STATUS_COMMITTED)try{storage.deleteObject(bucket,key);}catch(RuntimeException ignored){/* failed-attempt orphan can be collected independently of committed document objects */}
            }
        });
        storage.putObject(bucket,key,new ByteArrayInputStream(bytes),bytes.length,"text/markdown");
        Long documentId=documents.finalizeUploadedDocument(r.groupId(),userId,fileName(r),"md","text/markdown",(long)bytes.length,hash(r.markdown()),bucket,key);
        jdbc.update("update assistant_reports set published_document_id=?,published_at=current_timestamp where id=?",documentId,reportId);
        jdbc.update("update assistant_report_approvals set status='APPROVED',document_id=? where id=?",documentId,approvalId);
        return view(new Report(r.id(),r.userId(),r.sessionId(),r.groupId(),r.title(),r.markdown(),documentId));
    }
    private void requireWriter(Report r){
        List<String> roles=jdbc.query("select gm.role from group_memberships gm join groups g on g.id=gm.group_id where gm.group_id=? and gm.user_id=? and g.status='ACTIVE' for share of gm,g",
                (rs,n)->rs.getString(1),r.groupId(),r.userId());
        if(roles.isEmpty()||!"OWNER".equals(roles.getFirst()))throw new ForbiddenException("只有当前知识库所有者可以将报告入库");
    }
    private String approvalHash(Report r){return hash("PUBLISH_REPORT\n"+r.groupId()+"\n"+fileName(r)+"\n"+r.markdown());}
    private String fileName(Report r){return r.title().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_")+".md";}
    private String hash(String text){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
