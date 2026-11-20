package com.dong.jokerrag.assistant.service;

import com.dong.jokerrag.assistant.agent.KnowledgeTaskContext;
import com.dong.jokerrag.assistant.model.vo.task.AgentReportView;
import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse.Citation;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.*;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class KnowledgeReportService {
    private static final Pattern REFERENCE=Pattern.compile("\\[E(\\d+)\\]");
    private final JdbcTemplate jdbc;
    private final KnowledgeTaskAccess access;
    private final ObjectMapper mapper;
    public KnowledgeReportService(JdbcTemplate jdbc, KnowledgeTaskAccess access, ObjectMapper mapper) {
        this.jdbc=jdbc;this.access=access;this.mapper=mapper;
    }
    public AgentReportView create(KnowledgeTaskContext context, String title, String markdown) {
        access.requireScope(context.userId(),context.sessionId(),context.groupId());
        context.checkCancelled();
        if(context.hasReport()) throw new BusinessException("本轮已生成报告，请直接使用已有报告。");
        if(title==null || title.isBlank() || title.length()>120 || markdown==null || markdown.isBlank() || markdown.length()>40000)
            throw new BusinessException("报告标题需为1至120字，正文需为1至40000字。");
        Map<Long,Citation> available=new LinkedHashMap<>();
        context.citations().forEach(c->available.put(c.chunkId(),c));
        Set<Long> cited=new LinkedHashSet<>(); Matcher matcher=REFERENCE.matcher(markdown);
        while(matcher.find()) {
            long id;
            try {id=Long.parseLong(matcher.group(1));} catch(NumberFormatException e) {throw new BusinessException("引用编号非法");}
            if(!available.containsKey(id)) throw new BusinessException("报告包含未读取的证据引用：E"+id);
            cited.add(id);
        }
        if(cited.isEmpty()) throw new BusinessException("报告至少需要一处已读取的证据引用，格式为[E片段ID]。");
        // Recheck that cited documents/chunks still belong to the readable, ready group.
        for(Long id:cited) {
            Integer count=jdbc.queryForObject("""
                select count(*) from document_chunks c join documents d on d.id=c.document_id and d.group_id=c.group_id
                where c.id=? and c.group_id=? and d.status='READY' and d.deleted=false
                """,Integer.class,id,context.groupId());
            if(count==null || count==0)throw new BusinessException("报告引用的文档已不可用，请重新检索。");
        }
        StringBuilder text=new StringBuilder("# ").append(title.trim().replaceAll("[\\r\\n]"," "))
                .append("\n\n> AI 生成的分析草稿，请核对证据后使用。报告未自动加入知识库。\n\n")
                .append(markdown.trim()).append("\n\n## 引用证据\n\n");
        List<Citation> citations=cited.stream().map(available::get).toList();
        for(Citation c:citations) {
            text.append("- [E").append(c.chunkId()).append("] ").append(c.fileName().replaceAll("[\\r\\n]"," "))
                .append(" · 文档 #").append(c.documentId()).append(" · 片段 ").append(c.chunkIndex()).append("\n");
            if(c.snippet()!=null)text.append("  > ").append(c.snippet().replace("\n"," ").replace("\r"," ")).append("\n");
        }
        String id=UUID.randomUUID().toString();LocalDateTime now=LocalDateTime.now();
        try {jdbc.update("""
            insert into assistant_reports(id,user_id,session_id,group_id,title,markdown,citations,created_at,task_id)
            values(?,?,?,?,?,?,cast(? as jsonb),?,?)
            """,id,context.userId(),context.sessionId(),context.groupId(),title.trim(),text.toString(),mapper.writeValueAsString(citations),now,context.taskId());
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
        return new AgentReportView(id,title.trim(),context.groupId(),now);
    }
    public List<AgentReportView> list(Long userId, Long sessionId) {
        Integer owned=jdbc.queryForObject("select count(*) from assistant_sessions where id=? and user_id=? and status<>'DELETED'",Integer.class,sessionId,userId);
        if(owned==null || owned==0) throw new BusinessException("会话不存在");
        return jdbc.query("""
            select r.id,r.title,r.group_id,r.created_at from assistant_reports r
            join group_memberships gm on gm.group_id=r.group_id and gm.user_id=r.user_id
            join groups g on g.id=r.group_id and g.status='ACTIVE'
            where r.user_id=? and r.session_id=? order by r.created_at desc limit 50
            """,(rs,n)->new AgentReportView(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getTimestamp(4).toLocalDateTime()),userId,sessionId);
    }
    public Download download(Long userId, String reportId, String format) {
        if(!"md".equals(format) && !"docx".equals(format))throw new BusinessException("仅支持 md 或 docx 格式");
        List<StoredReport> rows=jdbc.query("select title,markdown,session_id,group_id from assistant_reports where id=? and user_id=?",
                (rs,n)->new StoredReport(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getLong(4)),reportId,userId);
        if(rows.isEmpty())throw new BusinessException("报告不存在或无访问权限");
        StoredReport report=rows.getFirst();access.requireScope(userId,report.sessionId(),report.groupId());
        byte[] data="md".equals(format) ? report.markdown().getBytes(StandardCharsets.UTF_8) : docx(report.markdown());
        String fileName=report.title().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_");
        return new Download(fileName+"."+format,data,"md".equals(format) ? "text/markdown;charset=UTF-8" : "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }
    private byte[] docx(String markdown) {
        try(XWPFDocument document=new XWPFDocument();ByteArrayOutputStream output=new ByteArrayOutputStream()) {
            for(String line:markdown.split("\\R")) {
                XWPFParagraph p=document.createParagraph();var run=p.createRun();run.setFontFamily("Microsoft YaHei");run.setFontSize(11);
                if(line.startsWith("#")) {run.setBold(true);run.setFontSize(line.startsWith("# ")?20:14);line=line.replaceFirst("^#{1,6}\\s+","");}
                run.setText(line);p.setSpacingAfter(120);
            }
            document.write(output);return output.toByteArray();
        } catch(java.io.IOException e){throw new BusinessException("报告导出失败",e);}
    }
    private record StoredReport(String title,String markdown,Long sessionId,Long groupId) { }
    public record Download(String fileName,byte[] data,String contentType) { }
}
