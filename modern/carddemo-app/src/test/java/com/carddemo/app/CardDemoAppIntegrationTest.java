package com.carddemo.app;

import com.carddemo.batch.orchestrator.FullBatchCycleService;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.batch.orchestrator.model.JobCatalogResponse;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.loader.CardDemoDataLoaderService;
import com.carddemo.loader.DataFormat;
import com.carddemo.loader.DataLoadReport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CardDemoAppIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardDemoDataLoaderService dataLoaderService;

    @Autowired
    private FullBatchCycleService fullBatchCycleService;

    @Autowired
    private UserSecurityRepository userSecurityRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private String sampleAccountId;
    private String sampleUserId;
    private String sampleUserPassword;
    private String sampleAdminId;
    private String sampleAdminPassword;

    @BeforeAll
    void loadSampleDataOnce() {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();
        DataLoadReport report = dataLoaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);
        assertThat(report.totalRows()).isGreaterThan(0);

        var users = userSecurityRepository.findAll();
        assertThat(users).isNotEmpty();

        var admin = users.stream()
                .filter(u -> "A".equalsIgnoreCase(u.getUserType()))
                .findFirst()
                .orElseThrow();
        sampleAdminId = admin.getUserId().trim();
        sampleAdminPassword = admin.getPassword().trim();

        var regular = users.stream()
                .filter(u -> "U".equalsIgnoreCase(u.getUserType()))
                .findFirst()
                .orElseThrow();
        sampleUserId = regular.getUserId().trim();
        sampleUserPassword = regular.getPassword().trim();

        sampleAccountId = String.format("%011d", accountRepository.findAll().getFirst().getAcctId());
        assertThat(cardRepository.count()).isGreaterThan(0);
        assertThat(transactionRepository.count()).isGreaterThan(0);
    }

    @Test
    void allSpringBatchJobsAreRegisteredInApplicationContext() {
        JobCatalogResponse catalog = fullBatchCycleService.getJobCatalog();

        List<String> expectedJobs = List.of(
                // Full-cycle DAG
                "tranbkpJob", "combtranJob", "posttranJob", "intcalcJob", "creastmtJob", "tranreptJob",
                // Optional batch jobs
                "cbpaup0cJob", "paudblodJob", "paudbunlJob", "cobtupdtJob",
                // Core file readers & utilities
                "readacctJob", "readcardJob", "readxrefJob", "readcustJob", "cbtrn01cJob", "prtcatblJob",
                // Branch migration export/import
                "cbexportJob", "cbimportJob"
        );

        for (String jobName : expectedJobs) {
            assertThat(catalog.registeredBeans())
                    .as("Expected Spring Batch Job bean '%s' to be registered", jobName)
                    .containsEntry(jobName, true);
        }
    }

    @Test
    void rootAndRouteBridgesRedirectProperly() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"));

        mockMvc.perform(get("/ui/cosgn00"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ui/copaus0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/copau00"));

        mockMvc.perform(get("/ui/copaus1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/copau01"));
    }

    @Test
    void onlineModulesRestAndUiWorkEndToEndWithLoadedData() throws Exception {
        MockHttpSession userSession = signon(sampleUserId, sampleUserPassword);

        // Main menu UI
        mockMvc.perform(get("/ui/comen01").session(userSession))
                .andExpect(status().isOk());

        // Accounts REST + UI
        mockMvc.perform(get("/api/accounts/{acctId}", sampleAccountId).session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/coactvw").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/coactup").session(userSession))
                .andExpect(status().isOk());

        // Cards REST + UI
        mockMvc.perform(get("/api/cards").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cocrdli").session(userSession))
                .andExpect(status().isOk());

        // Transactions REST + UI
        mockMvc.perform(get("/api/transactions").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cotrn00").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/corpt00").session(userSession))
                .andExpect(status().isOk());

        // Billpay REST + UI
        mockMvc.perform(get("/api/billpay/{acctId}", sampleAccountId).session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cobil00").session(userSession))
                .andExpect(status().isOk());

        // Extensions (IMS pending auth, DB2 tran types, MQ date)
        mockMvc.perform(get("/ui/copau00").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/transaction-types").session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/mq/date")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        // Admin signon + Users & TranType UI
        MockHttpSession adminSession = signon(sampleAdminId, sampleAdminPassword);
        mockMvc.perform(get("/ui/coadm01").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/users").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cousr00").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cotrtli").session(adminSession))
                .andExpect(status().isOk());
    }

    @Test
    void batchOrchestratorEndpointListsJobsAndExecutesSingleJobAgainstPostgres() throws Exception {
        mockMvc.perform(get("/api/batch/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registeredBeans.posttranJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.intcalcJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.creastmtJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.readacctJob").value(true));

        BatchStepResult result = fullBatchCycleService.runSingleJob("readacctJob", Map.of());
        assertThat(result.status()).isEqualTo(FullBatchCycleService.STATUS_COMPLETED);
        assertThat(result.executionId()).isNotNull();
    }

    private MockHttpSession signon(String userId, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }
}
