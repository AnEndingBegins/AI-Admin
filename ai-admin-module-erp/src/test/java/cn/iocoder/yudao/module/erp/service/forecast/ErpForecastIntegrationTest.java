package cn.iocoder.yudao.module.erp.service.forecast;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.erp.controller.admin.forecast.ErpForecastController;
import cn.iocoder.yudao.module.erp.controller.admin.forecast.ErpForecastSubmitReqVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.annotation.Resource;
import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import({ErpForecastDataService.class, ErpForecastIntegrationTest.TestBeans.class})
@TestPropertySource(properties = "yudao.erp.forecast.enabled=true")
class ErpForecastIntegrationTest extends BaseDbUnitTest {

    private static final String PATH = "/erp/forecast/tasks";
    private static final String REQUEST = "{\"warehouseId\":3001,\"historyDays\":90,\"horizon\":14,"
            + "\"items\":[{\"productId\":4001,\"leadTime\":7,\"moq\":12,"
            + "\"orderMultiple\":6,\"inTransitQty\":2}]}";

    @Resource
    private DataSource dataSource;
    @Resource
    private ErpForecastDataService data;
    @Resource
    private ObjectMapper json;

    @TestConfiguration
    static class TestBeans {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void buildsDailyDemandFromApprovedShipmentsAndReadsWarehouseStock() throws Exception {
        LocalDate asOf = LocalDate.of(2026, 12, 20);
        insertFixtures(asOf);
        TenantContextHolder.setTenantId(1L);
        JsonNode payload = data.snapshot(json.readValue(REQUEST, ErpForecastSubmitReqVO.class), asOf);
        JsonNode row = payload.path("series").get(0);
        JsonNode history = row.path("history");
        assertEquals(71, history.size());
        assertEquals(8, history.get(0).path("sale_qty").intValue());
        assertEquals(0, history.get(15).path("sale_qty").intValue());
        assertEquals(10, history.get(70).path("sale_qty").intValue());
        assertEquals(1, history.get(15).path("promo_flag").intValue());
        assertEquals(240, history.get(15).path("available_minutes").intValue());
        assertEquals(14, row.path("future_features").size());
        assertEquals(1, row.path("future_features").get(0).path("holiday_flag").intValue());
        assertEquals("peak", row.path("future_features").get(0).path("promo_phase").asText());
        assertEquals(0, row.path("future_features").get(1).path("holiday_flag").intValue());
        assertEquals(5, row.path("inventory_snapshot").path("current_stock").intValue());
    }

    @Test
    @EnabledIfSystemProperty(named = "erp.forecast.live-url", matches = "https?://.+")
    void submitsPollsAndReadsReplenishmentThroughErpController() throws Exception {
        insertFixtures(LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(1));
        LoginUser user = new LoginUser().setId(17L);
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(user, null));
        TenantContextHolder.setTenantId(1L);
        Set<String> owners = new HashSet<>();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> owners.add(call.getArgument(0))).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.hasKey(anyString())).thenAnswer(call -> owners.contains(call.getArgument(0)));

        ErpForecastClient client = new ErpForecastClient(System.getProperty("erp.forecast.live-url"));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ErpForecastController(data, client, redis, "Asia/Shanghai"))
                .build();
        String accepted = mvc.perform(post(PATH).contentType("application/json").content(REQUEST))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String taskId = json.readTree(accepted).path("data").path("taskId").textValue();
        assertNotNull(taskId);
        JsonNode state = null;
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        do {
            state = response(mvc, PATH + "/" + taskId);
            if (!"queued".equals(state.path("status").asText()) && !"running".equals(state.path("status").asText())) {
                break;
            }
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        assertEquals("succeeded", state.path("status").asText(), state::toString);
        JsonNode result = response(mvc, PATH + "/" + taskId + "/result");
        JsonNode replenishment = result.path("series").get(0).path("replenishment");
        assertEquals(5, replenishment.path("current_stock").intValue());
        assertEquals(2, replenishment.path("eligible_in_transit").intValue());
        assertTrue(replenishment.path("suggested_order_qty").intValue() >= 12);
        assertEquals(0, replenishment.path("suggested_order_qty").intValue() % 6);
        String target = System.getProperty("erp.forecast.result-file");
        if (target != null) {
            json.writerWithDefaultPrettyPrinter().writeValue(Files.newOutputStream(Paths.get(target)),
                    json.createObjectNode().put("dataSource", "erp-h2-test-fixtures").set("result", result));
        }
    }

    private JsonNode response(MockMvc mvc, String path) throws Exception {
        return json.readTree(mvc.perform(get(path)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString()).path("data");
    }

    private void insertFixtures(LocalDate asOf) {
        JdbcTemplate db = new JdbcTemplate(dataSource);
        db.update("INSERT INTO erp_warehouse (id, name, tenant_id) VALUES (3001, 'Test Warehouse', 1)");
        db.update("INSERT INTO erp_product (id, name, tenant_id) VALUES (4001, 'Test SKU', 1)");
        db.update("INSERT INTO erp_stock (product_id, warehouse_id, count, tenant_id) VALUES (4001, 3001, 5, 1)");
        db.update("INSERT INTO erp_stock (product_id, warehouse_id, count, tenant_id) VALUES (4001, 3002, 200, 1)");
        String event = "INSERT INTO erp_forecast_calendar"
                + " (tenant_id, warehouse_id, product_id, event_date, event_name, promo_flag, holiday_flag)"
                + " VALUES (?, 3001, 4001, ?, ?, ?, ?)";
        db.update(event, 1, asOf.minusDays(55), "Promotion", 1, 0);
        db.update(event, 1, asOf.plusDays(1), "Holiday", 0, 1);
        db.update(event, 2, asOf.plusDays(2), "Other tenant", 0, 1);
        db.update("INSERT INTO erp_forecast_day_context"
                + " (tenant_id, warehouse_id, product_id, sale_date, available_minutes) VALUES (1, 3001, 4001, ?, 240)",
                asOf.minusDays(55));
        db.update("INSERT INTO erp_forecast_day_context"
                + " (tenant_id, warehouse_id, product_id, sale_date, discount_rate, promo_phase, known_at)"
                + " VALUES (1, 3001, 4001, ?, 0.2, 'peak', ?)", asOf.plusDays(1), asOf.minusDays(7));
        for (int days = 0; days <= 70; days++) {
            if (days != 55) {
                insertShipment(db, 7000L + days, asOf.minusDays(days), 3001L, 20, 8 + (days + 2) % 3, false);
            }
        }
        insertShipment(db, 8001L, asOf, 3001L, 10, 200, false); // Unapproved
        insertShipment(db, 8002L, asOf, 3002L, 20, 200, false); // Other warehouse
        insertShipment(db, 8003L, asOf, 3001L, 20, 200, true);  // Deleted item
        insertShipment(db, 8004L, asOf.plusDays(1), 3001L, 20, 200, false); // Incomplete day
    }

    private void insertShipment(JdbcTemplate db, long id, LocalDate day, long warehouse, int status,
                                int quantity, boolean deleted) {
        db.update("INSERT INTO erp_sale_out (id, status, out_time, tenant_id) VALUES (?, ?, ?, 1)",
                id, status, day.atTime(10, 0));
        db.update("INSERT INTO erp_sale_out_items (out_id, product_id, warehouse_id, count, deleted, tenant_id)"
                + " VALUES (?, 4001, ?, ?, ?, 1)", id, warehouse, quantity, deleted);
    }
}
