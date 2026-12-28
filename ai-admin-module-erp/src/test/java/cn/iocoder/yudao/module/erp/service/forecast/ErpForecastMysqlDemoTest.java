package cn.iocoder.yudao.module.erp.service.forecast;

import cn.iocoder.yudao.framework.mybatis.core.util.MyBatisUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.config.TenantProperties;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.db.TenantDatabaseInterceptor;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.erp.controller.admin.forecast.ErpForecastController;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.annotation.Resource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Opt-in, read-only smoke test against already seeded MySQL data and a running FastAPI.
 * This class does not inherit the H2 test's initialization and cleanup hooks.
 */
@EnabledIfEnvironmentVariable(named = "ERP_DEMO_MYSQL_URL", matches = "jdbc:mysql://127\\.0\\.0\\.1:.+")
@ActiveProfiles("unit-test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = {BaseDbUnitTest.Application.class, ErpForecastDataService.class, ErpForecastMysqlDemoTest.TestBeans.class},
        properties = {"spring.sql.init.mode=never", "spring.datasource.druid.default-read-only=true",
                "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver", "yudao.erp.forecast.enabled=true"})
class ErpForecastMysqlDemoTest {

    private static final String PATH = "/erp/forecast/tasks";

    @Resource
    private ErpForecastDataService data;
    @Resource
    private ObjectMapper json;

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("ERP_DEMO_MYSQL_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("ERP_DEMO_MYSQL_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("ERP_DEMO_MYSQL_PASSWORD"));
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        @Lazy(false)
        TenantLineInnerInterceptor demoTenantInterceptor(MybatisPlusInterceptor interceptor) {
            TenantLineInnerInterceptor inner = new TenantLineInnerInterceptor(
                    new TenantDatabaseInterceptor(new TenantProperties()));
            MyBatisUtils.addInterceptor(interceptor, inner, 0);
            return inner;
        }
    }

    @Test
    void runsBothDemoWarehousesFromMysql() throws Exception {
        Path directory = Paths.get(System.getProperty("erp.forecast.demo-dir"));
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        Set<String> owners = new HashSet<>();
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> owners.add(call.getArgument(0))).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.hasKey(anyString())).thenAnswer(call -> owners.contains(call.getArgument(0)));

        ErpForecastClient client = new ErpForecastClient(System.getProperty("erp.forecast.live-url"));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ErpForecastController(data, client, redis, "Asia/Shanghai"))
                .build();
        JsonNode manifest = json.readTree(directory.resolve("manifest.json").toFile());
        TenantContextHolder.setTenantId(manifest.path("tenant_id").asLong());
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(new LoginUser().setId(17L), null));
        ObjectNode report = json.createObjectNode().put("dataSource", "local-mysql-erp-demo");
        ArrayNode jobs = report.putArray("jobs");
        try {
            for (int group = 1; group <= 2; group++) {
                byte[] request = Files.readAllBytes(directory.resolve("request-warehouse-" + group + ".json"));
                String accepted = mvc.perform(post(PATH).contentType("application/json").content(request))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                String taskId = json.readTree(accepted).path("data").path("taskId").textValue();
                assertNotNull(taskId, accepted);
                ObjectNode job = jobs.addObject();
                JsonNode state = await(mvc, taskId, job.putArray("observedStatuses"));
                assertEquals("succeeded", state.path("status").asText(), state::toString);
                assertEquals(10, state.path("summary").path("succeeded").asInt());
                JsonNode result = read(mvc, PATH + "/" + taskId + "/result");
                JsonNode first = result.path("series").get(0);
                assertEquals(4, first.path("replenishment").path("current_stock").asInt());
                assertEquals(30, first.path("forecast").size());
                assertTrue(first.path("replenishment").path("suggested_order_qty").asInt() > 0);
                job.set("result", result);
            }
            try (java.io.OutputStream output = Files.newOutputStream(directory.resolve("forecast-results.json"))) {
                json.writerWithDefaultPrettyPrinter().writeValue(output, report);
            }
        } finally {
            SecurityContextHolder.clearContext();
            TenantContextHolder.clear();
        }
    }

    private JsonNode await(MockMvc mvc, String id, ArrayNode statuses) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        String previous = "";
        while (System.nanoTime() < deadline) {
            JsonNode state = read(mvc, PATH + "/" + id);
            String current = state.path("status").asText();
            if (!previous.equals(current)) {
                statuses.add(current);
                previous = current;
            }
            if (!"queued".equals(current) && !"running".equals(current)) {
                return state;
            }
            Thread.sleep(100);
        }
        throw new IOException("Forecast task did not finish within 120 seconds: " + id);
    }

    private JsonNode read(MockMvc mvc, String path) throws Exception {
        return json.readTree(mvc.perform(get(path)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).path("data");
    }
}
