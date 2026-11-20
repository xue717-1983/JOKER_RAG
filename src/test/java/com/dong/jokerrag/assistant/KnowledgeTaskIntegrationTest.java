package com.dong.jokerrag.assistant;

import com.dong.jokerrag.assistant.agent.*;
import com.dong.jokerrag.assistant.model.enums.AssistantToolMode;
import com.dong.jokerrag.assistant.model.vo.task.*;
import com.dong.jokerrag.assistant.service.*;
import com.dong.jokerrag.assistant.support.config.AssistantPromptContextBuilder;
import com.dong.jokerrag.assistant.support.config.AssistantRunnableConfigFactory;
import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.qa.model.EvidenceLevel;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse.Citation;
import com.dong.jokerrag.qa.rag.EvidenceRetriever;
import com.dong.jokerrag.qa.rag.RetrievedEvidenceBundle;
import com.dong.jokerrag.modelplatform.runtime.ModelCallCancellation;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.ByteArrayInputStream;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.document.Document;
import javax.sql.DataSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@SpringBootTest
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KnowledgeTaskIntegrationTest {
    private static final String DB="joker_rag_agent_"+UUID.randomUUID().toString().replace("-","");
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired KnowledgeTaskTools tools;
    @Autowired KnowledgeReportService reports;
    @Autowired AssistantReactAgentFactory factory;
    @Autowired ReportPublicationService publication;
    @Autowired KnowledgeTaskRuntime runtime;
    @Autowired com.dong.jokerrag.assistant.config.KnowledgeTaskProperties limits;
    @Autowired org.springframework.test.web.servlet.MockMvc mockMvc;
    @MockBean com.dong.jokerrag.storage.service.ObjectStorageService storage;
    @MockBean com.dong.jokerrag.document.service.DocumentIngestionAsyncService ingestion;
    @MockBean EvidenceRetriever retriever;
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        adminSql("create database "+DB);
        String url="jdbc:postgresql://localhost:5433/"+DB;
        registry.add("spring.datasource.url",()->url);
        registry.add("spring.flyway.url",()->url);
        registry.add("spring.datasource.username",()->"root");registry.add("spring.datasource.password",()->"123456");
        registry.add("spring.flyway.user",()->"root");registry.add("spring.flyway.password",()->"123456");
        registry.add("jokerrag.auth.jwt-secret",()->"agent-test-secret-more-than-32-bytes");
    }
    @BeforeEach void seed() {
        reset(storage);
        when(storage.getDefaultBucket()).thenReturn("test-bucket");
        limits.setMaxModelCalls(10);limits.setMaxToolCalls(12);limits.setMaxEstimatedTokens(80000);limits.setTimeoutSeconds(180);
        jdbc.update("delete from assistant_task_cancellations");
        jdbc.update("delete from assistant_reports");jdbc.update("delete from assistant_messages");
        jdbc.update("delete from assistant_session_contexts");jdbc.update("delete from assistant_sessions");
        jdbc.update("delete from document_chunks");jdbc.update("delete from documents");
        jdbc.update("insert into assistant_sessions(id,user_id,title) values(71001,1001,'分析任务')");
        for(int i=0;i<2;i++) {
            jdbc.update("""
                insert into documents(id,group_id,uploader_user_id,file_name,file_ext,file_size,storage_bucket,storage_object_key,status)
                values(?,2001,1001,?,'md',100,'test',?,'READY')
                """,72001+i,i==0?"方案甲.md":"方案乙.md","agent-object-"+i);
            jdbc.update("insert into document_chunks(id,document_id,group_id,chunk_index,chunk_text) values(?,?,2001,0,?)",
                    73001+i,72001+i,i==0?"方案甲分两阶段实施，先试点再推广。":"方案乙分三阶段实施，增加培训与验收。");
        }
        reset(retriever);
    }
    private KnowledgeTaskContext context(List<AgentToolStep> steps) {return new KnowledgeTaskContext(1001L,71001L,2001L,new ModelCallCancellation(),steps::add);}
    private ToolContext input(KnowledgeTaskContext c) {return new ToolContext(Map.of(KnowledgeTaskContext.KEY,c));}
    @Test void shouldAnalyzeTwoDocumentsAndExportCitedReports() throws Exception {
        var events=new ArrayList<AgentToolStep>();var c=context(events);var input=input(c);
        assertThat(tools.listDocuments("方案",0,input).get("documents")).asList().hasSize(2);
        tools.readDocumentSection(72001L,0,1,input);tools.readDocumentSection(72002L,0,1,input);
        var result=tools.createReportDraft("方案比较","## 结论\n方案甲两阶段[E73001]；方案乙三阶段[E73002]。\n成本资料不足。",input);
        assertThat(result.get("success")).isEqualTo(true);
        var report=(AgentReportView)result.get("report");
        assertThat(reports.list(1001L,71001L)).hasSize(1);
        var markdown=reports.download(1001L,report.reportId(),"md");
        assertThat(new String(markdown.data(),java.nio.charset.StandardCharsets.UTF_8)).contains("方案甲.md","方案乙.md","[E73001]","成本资料不足");
        try(var doc=new XWPFDocument(new ByteArrayInputStream(reports.download(1001L,report.reportId(),"docx").data()))) {
            assertThat(doc.getParagraphs().stream().map(p->p.getText()).toList()).anyMatch(t->t.contains("方案比较"));
        }
        assertThat(c.citations()).hasSize(2);assertThat(c.steps()).hasSize(4);
        assertThat(events).hasSize(8);assertThat(events.getFirst().status()).isEqualTo("RUNNING");
        assertThat(events.getLast().status()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select count(*) from documents",Integer.class)).isEqualTo(2);
    }
    @Test void shouldRejectFabricatedReferencesAndCrossUserAccess() {
        var c=context(new ArrayList<>());var input=input(c);
        tools.readDocumentSection(72001L,0,1,input);
        assertThat(tools.createReportDraft("伪造引用","结论[E99999]",input).get("success")).isEqualTo(false);
        assertThat(tools.createReportDraft("无引用","缺乏依据",input).get("success")).isEqualTo(false);
        assertThat(tools.readDocumentSection(99999L,0,1,input).get("success")).isEqualTo(false);
        var report=(AgentReportView)tools.createReportDraft("合法报告","试点后推广[E73001]",input).get("report");
        assertThatThrownBy(()->reports.download(1002L,report.reportId(),"md")).isInstanceOf(BusinessException.class);
        var stranger=new KnowledgeTaskContext(1002L,71001L,2001L,null,null);
        assertThatThrownBy(()->tools.listDocuments("",0,input(stranger))).isInstanceOf(BusinessException.class);
        jdbc.update("delete from group_memberships where user_id=1001 and group_id=2001");
        try {assertThatThrownBy(()->reports.download(1001L,report.reportId(),"md")).isInstanceOf(BusinessException.class);}
        finally {jdbc.update("insert into group_memberships(user_id,group_id,role) values(1001,2001,'OWNER')");}
    }
    @Test void shouldSearchDifferentQuestionsReuseDuplicatesAndRespectBudget() {
        var c=context(new ArrayList<>());var input=input(c);
        var document=Document.builder().text("先试点后推广").metadata(Map.of("documentId",72001L,"chunkId",73001L,"chunkIndex",0,"fileName","方案甲.md")).build();
        when(retriever.retrieve(eq(1001L),eq(2001L),anyString(),eq(6))).thenReturn(new RetrievedEvidenceBundle(List.of(document),EvidenceLevel.SUFFICIENT,"证据充分"));
        tools.searchKnowledge("实施步骤",input);tools.searchKnowledge("风险",input);tools.searchKnowledge("风险",input);
        verify(retriever,times(2)).retrieve(eq(1001L),eq(2001L),anyString(),eq(6));
        assertThat(c.citations()).hasSize(1);
        assertThat(c.citations().getFirst().snippet()).isEqualTo("先试点后推广");
        for(int i=3;i<12;i++)tools.listDocuments("",0,input);
        assertThat(tools.listDocuments("其他",0,input).get("code")).isEqualTo("TOOL_BUDGET_EXHAUSTED");
    }
    @Test void shouldStopToolsAfterCancellation() {
        ModelCallCancellation cancellation=new ModelCallCancellation();
        var c=new KnowledgeTaskContext(1001L,71001L,2001L,cancellation,null);cancellation.request();
        assertThatThrownBy(()->tools.listDocuments("",0,input(c))).hasMessage("CALL_CANCELLED");
        assertThat(c.steps()).isEmpty();
    }
    @Test void shouldExecuteActualReactAgentToolLoopWithScriptedModel() throws Exception {
        // Exercise framework registration, JSON argument binding, observation feedback and final artifact creation.
        var c=context(new ArrayList<>());var holder=new AssistantKnowledgeBaseToolResultHolder();holder.setTaskContext(c);
        AtomicInteger calls=new AtomicInteger();
        ChatModel model=mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenAnswer(invocation->script(calls.getAndIncrement(),invocation.getArgument(0)));
        when(model.stream(any(Prompt.class))).thenAnswer(invocation->reactor.core.publisher.Flux.just(script(calls.getAndIncrement(),invocation.getArgument(0))));
        var agent=factory.createAgent(model,new AssistantPromptContextBuilder().buildChatInstruction(1001L,71001L,AssistantToolMode.AGENT,2001L,null),AssistantToolMode.AGENT,1001L,2001L,holder);
        var reply=agent.call("对比两份方案并生成报告",new AssistantRunnableConfigFactory().create(1001L,71001L,AssistantToolMode.AGENT,2001L));
        assertThat(reply.getText()).contains("报告已生成");
        assertThat(c.steps()).extracting(AgentToolStep::toolName).containsExactly("list_documents","read_document_section","read_document_section","create_report_draft");
        assertThat(c.reports()).hasSize(1);
    }
    private ChatResponse script(int index,Prompt prompt) {
        String observations=prompt.getInstructions().stream()
                .filter(message -> message instanceof org.springframework.ai.chat.messages.ToolResponseMessage)
                .map(message -> ((org.springframework.ai.chat.messages.ToolResponseMessage)message).getResponses().toString())
                .collect(java.util.stream.Collectors.joining("\n"));
        if(index>0)assertThat(observations).contains("success");
        if(index>=3)assertThat(observations).contains("先试点再推广", "增加培训与验收");
        String[] names={"list_documents","read_document_section","read_document_section","create_report_draft"};
        String[] args={"{\"keyword\":\"方案\",\"offset\":0}","{\"documentId\":72001,\"startChunk\":0,\"count\":1}","{\"documentId\":72002,\"startChunk\":0,\"count\":1}","{\"title\":\"方案比较\",\"markdown\":\"甲分两阶段[E73001]，乙分三阶段[E73002]。成本未知。\"}"};
        AssistantMessage message=index<4 ? AssistantMessage.builder().content("").toolCalls(List.of(new AssistantMessage.ToolCall("call-"+index,"function",names[index],args[index]))).build() : new AssistantMessage("报告已生成，请下载核对。");
        return new ChatResponse(List.of(new Generation(message)));
    }
    private AgentReportView draft() {
        var c=context(new ArrayList<>());
        tools.readDocumentSection(72001L,0,1,input(c));
        return (AgentReportView)tools.createReportDraft("确认入库测试","先试点，再推广[E73001]",input(c)).get("report");
    }
    @Test void shouldRequirePreviewAndPublishExactlyOnceUnderConcurrentRetries() throws Exception {
        var report=draft();var approval=publication.prepare(1001L,report.reportId());
        assertThat(approval.markdown()).contains("先试点，再推广");
        assertThat(publication.status(1001L,report.reportId()).canPublish()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from documents",Integer.class)).isEqualTo(2);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash()));
            var second=pool.submit(()->publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash()));
            var a=first.get(15,java.util.concurrent.TimeUnit.SECONDS);var b=second.get(15,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(a.documentId()).isNotNull().isEqualTo(b.documentId());
            assertThat(jdbc.queryForObject("select count(*) from documents",Integer.class)).isEqualTo(3);
            assertThat(publication.status(1001L,report.reportId()).canPublish()).isFalse();
            verify(storage,times(1)).putObject(eq("test-bucket"),contains(report.reportId()),any(),anyLong(),eq("text/markdown"));
        } finally {pool.shutdownNow();}
    }
    @Test void shouldRejectChangedExpiredCancelledOrUnauthorizedApproval() {
        var report=draft();var approval=publication.prepare(1001L,report.reportId());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),approval.approvalId(),"0".repeat(64))).hasMessageContaining("内容已变更");
        jdbc.update("update assistant_report_approvals set expires_at=current_timestamp-interval '1 minute' where id=?",approval.approvalId());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash())).hasMessageContaining("过期");
        var fresh=publication.prepare(1001L,report.reportId());publication.reject(1001L,report.reportId(),fresh.approvalId());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),fresh.approvalId(),fresh.contentHash())).hasMessageContaining("已取消");
        assertThatThrownBy(()->publication.prepare(1002L,report.reportId())).isInstanceOf(BusinessException.class);
        var demoted=publication.prepare(1001L,report.reportId());
        jdbc.update("update group_memberships set role='MEMBER' where user_id=1001 and group_id=2001");
        try {
            assertThat(publication.status(1001L,report.reportId()).canPublish()).isFalse();
            assertThatThrownBy(()->publication.publish(1001L,report.reportId(),demoted.approvalId(),demoted.contentHash()))
                    .isInstanceOf(com.dong.jokerrag.common.exception.ForbiddenException.class);
        } finally {jdbc.update("update group_memberships set role='OWNER' where user_id=1001 and group_id=2001");}
        verify(storage,never()).putObject(any(),any(),any(),anyLong(),any());
    }
    @Test void shouldBindApprovalToFileNameAndContentVersion() {
        var report=draft();var approval=publication.prepare(1001L,report.reportId());
        jdbc.update("update assistant_reports set title='变更后的标题' where id=?",report.reportId());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash())).hasMessageContaining("内容已变更");
        var fresh=publication.prepare(1001L,report.reportId());
        jdbc.update("update assistant_reports set markdown=markdown||'变更内容' where id=?",report.reportId());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),fresh.approvalId(),fresh.contentHash())).hasMessageContaining("内容已变更");
        verify(storage,never()).putObject(any(),any(),any(),anyLong(),any());
    }
    @Test void shouldCancelIdleModelStreamWithoutWaitingForAnotherToken() throws Exception {
        var bridge=new ModelCallCancellation();
        try(var run=runtime.begin(1001L,71001L,2001L,"cancel-idle-stream",bridge)) {
            var subscribed=new java.util.concurrent.CountDownLatch(1);
            ChatModel model=mock(ChatModel.class);
            when(model.stream(any(Prompt.class))).thenReturn(reactor.core.publisher.Flux.<ChatResponse>never().doOnSubscribe(s->subscribed.countDown()));
            var future=run.model(model).stream(new Prompt("等待模型")).collectList().toFuture();
            assertThat(subscribed.await(2,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            runtime.cancel(1001L,"cancel-idle-stream");
            assertThatThrownBy(()->future.get(2,java.util.concurrent.TimeUnit.SECONDS)).hasCauseInstanceOf(BusinessException.class);
            assertThat(run.snapshot().get("status")).isEqualTo("CANCELLED");
        }
    }
    @Test void shouldCompensateFailedStorageAndAllowSafeRetry() {
        var report=draft();var approval=publication.prepare(1001L,report.reportId());
        doThrow(new BusinessException("存储暂时不可用")).doNothing().when(storage).putObject(any(),any(),any(),anyLong(),any());
        assertThatThrownBy(()->publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash())).hasMessage("存储暂时不可用");
        assertThat(jdbc.queryForObject("select count(*) from documents",Integer.class)).isEqualTo(2);
        verify(storage).deleteObject(eq("test-bucket"),contains(report.reportId()));
        var saved=publication.publish(1001L,report.reportId(),approval.approvalId(),approval.contentHash());
        assertThat(saved.documentId()).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from documents",Integer.class)).isEqualTo(3);
        var attempts=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storage,times(2)).putObject(eq("test-bucket"),attempts.capture(),any(),anyLong(),eq("text/markdown"));
        assertThat(attempts.getAllValues().get(0)).isNotEqualTo(attempts.getAllValues().get(1));
        verify(storage,never()).deleteObject(eq("test-bucket"),eq(attempts.getAllValues().get(1)));
    }
    @Test void shouldEnforceModelToolAndEstimatedUsageBudgets() {
        limits.setMaxModelCalls(1);
        ChatModel model=mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("完成")))));
        try(var run=runtime.begin(1001L,71001L,2001L,"budget-model",null)) {
            var guarded=run.model(model);guarded.call(new Prompt("第一步"));
            assertThatThrownBy(()->guarded.call(new Prompt("第二步"))).hasMessage("TASK_MODEL_BUDGET");
            assertThat(run.snapshot().get("status")).isEqualTo("BUDGET_EXCEEDED");
            assertThat(run.snapshot().get("modelCalls")).isEqualTo(1);
        }
        limits.setMaxModelCalls(10);limits.setMaxToolCalls(1);
        try(var run=runtime.begin(1001L,71001L,2001L,"budget-tool",null)) {
            var c=context(new ArrayList<>());c.setRuntime(run);
            tools.listDocuments("",0,input(c));
            assertThatThrownBy(()->tools.listDocuments("方案",0,input(c))).hasMessage("TASK_TOOL_BUDGET");
        }
        limits.setMaxEstimatedTokens(5);
        try(var run=runtime.begin(1001L,71001L,2001L,"budget-token",null)) {
            assertThatThrownBy(()->run.model(model).call(new Prompt("这个输入超过本轮用量预算"))).hasMessage("TASK_TOKEN_BUDGET");
        }
        verify(model,times(1)).call(any(Prompt.class));
    }
    @Test void shouldPersistCancellationEvenBeforeAdmissionAndEnforceTaskDeadline() throws Exception {
        runtime.cancel(1001L,"cancel-early");
        assertThatThrownBy(()->runtime.begin(1001L,71001L,2001L,"cancel-early",null)).hasMessage("CALL_CANCELLED");
        assertThat(runtime.list(1001L,71001L).getFirst().get("status")).isEqualTo("CANCELLED");
        limits.setTimeoutSeconds(1);
        try(var run=runtime.begin(1001L,71001L,2001L,"timeout",null)) {
            Thread.sleep(1200);
            assertThatThrownBy(run::check).hasMessage("TASK_TIMEOUT");
            assertThat(run.snapshot().get("status")).isEqualTo("TIMED_OUT");
        }
        assertThatThrownBy(()->runtime.list(1002L,71001L)).hasMessage("会话不存在");
    }
    @Test void shouldKeepPartialReportsAndStepsWhenTaskIsCancelled() {
        var bridge=new ModelCallCancellation();
        try(var run=runtime.begin(1001L,71001L,2001L,"cancel-after-report",bridge)) {
            var c=new KnowledgeTaskContext(1001L,71001L,2001L,bridge,null);c.setRuntime(run);
            tools.readDocumentSection(72001L,0,1,input(c));
            tools.createReportDraft("部分完成报告","先试点后推广[E73001]",input(c));
            runtime.cancel(1001L,"cancel-after-report");
            assertThatThrownBy(()->tools.listDocuments("",0,input(c))).hasMessage("CALL_CANCELLED");
            var snapshot=runtime.list(1001L,71001L).getFirst();
            assertThat(snapshot.get("status")).isEqualTo("CANCELLED");
            assertThat((List<?>)snapshot.get("steps")).hasSize(2);
            assertThat((List<?>)snapshot.get("reports")).hasSize(1);
        }
    }
    @Test void shouldDenyUnauthenticatedPublicationAndTaskControl() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/assistant/reports/unknown/approval"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/assistant/tasks/unknown/cancel"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    }
    @AfterAll void clean() {
        if(dataSource instanceof HikariDataSource pool)pool.close();
        adminSql("select pg_terminate_backend(pid) from pg_stat_activity where datname='"+DB+"'");adminSql("drop database "+DB);
    }
    private static void adminSql(String sql) {
        try(var c=DriverManager.getConnection("jdbc:postgresql://localhost:5433/postgres","root","123456");var s=c.createStatement()){s.execute(sql);}
        catch(SQLException e){throw new IllegalStateException(e);}
    }
}
