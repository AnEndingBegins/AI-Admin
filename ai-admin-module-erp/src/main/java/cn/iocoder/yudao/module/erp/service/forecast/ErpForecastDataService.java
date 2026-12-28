package cn.iocoder.yudao.module.erp.service.forecast;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.erp.controller.admin.forecast.ErpForecastSubmitReqVO;
import cn.iocoder.yudao.module.erp.dal.dataobject.product.ErpProductDO;
import cn.iocoder.yudao.module.erp.dal.dataobject.stock.ErpStockDO;
import cn.iocoder.yudao.module.erp.dal.mysql.product.ErpProductMapper;
import cn.iocoder.yudao.module.erp.dal.mysql.sale.ErpForecastCalendarMapper;
import cn.iocoder.yudao.module.erp.dal.mysql.sale.ErpForecastSalesMapper;
import cn.iocoder.yudao.module.erp.dal.mysql.stock.ErpStockMapper;
import cn.iocoder.yudao.module.erp.dal.mysql.stock.ErpWarehouseMapper;
import cn.iocoder.yudao.module.erp.enums.ErpAuditStatus;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.invalidParamException;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "yudao.erp.forecast", name = "enabled", havingValue = "true")
public class ErpForecastDataService {

    private final ErpWarehouseMapper warehouses;
    private final ErpProductMapper products;
    private final ErpStockMapper stocks;
    private final ErpForecastSalesMapper sales;
    private final ErpForecastCalendarMapper calendar;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public ObjectNode snapshot(ErpForecastSubmitReqVO request, LocalDate asOf) {
        if (warehouses.selectById(request.getWarehouseId()) == null) {
            throw invalidParamException("ERP 仓库不存在");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (ErpForecastSubmitReqVO.Item item : request.getItems()) {
            if (!ids.add(item.getProductId())) {
                throw invalidParamException("ERP 产品编号重复：{}", item.getProductId());
            }
        }
        Map<Long, ErpProductDO> productById = products.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(ErpProductDO::getId, Function.identity()));
        if (productById.size() != ids.size()) {
            throw invalidParamException("部分 ERP 产品不存在或不可访问");
        }

        Map<Long, BigDecimal> available = new HashMap<>();
        for (ErpStockDO stock : stocks.selectList(new LambdaQueryWrapper<ErpStockDO>()
                .eq(ErpStockDO::getWarehouseId, request.getWarehouseId()).in(ErpStockDO::getProductId, ids))) {
            if (available.putIfAbsent(stock.getProductId(), stock.getCount()) != null) {
                throw invalidParamException("ERP 产品 {} 在该仓库存在多条库存记录", stock.getProductId());
            }
        }
        LocalDate start = asOf.minusDays(request.getHistoryDays() - 1L);
        Map<Long, TreeMap<LocalDate, BigDecimal>> history = new HashMap<>();
        for (ErpForecastSalesMapper.DailySales row : sales.selectDailySales(request.getWarehouseId(), ids,
                start.atStartOfDay(), asOf.plusDays(1).atStartOfDay(), ErpAuditStatus.APPROVE.getStatus())) {
            history.computeIfAbsent(row.getProductId(), id -> new TreeMap<>())
                    .put(row.getSaleDate(), row.getQuantity());
        }
        if (history.isEmpty()) {
            throw invalidParamException("所选 ERP 产品在该仓库和日期范围内没有已审核销售出库");
        }

        int longestHorizon = request.getItems().stream().mapToInt(ErpForecastSubmitReqVO.Item::getLeadTime)
                .reduce(request.getHorizon(), Math::max);
        long tenantId = TenantContextHolder.getRequiredTenantId();
        LocalDate end = asOf.plusDays(longestHorizon);
        Map<Long, Map<LocalDate, ErpForecastCalendarMapper.Event>> events = new HashMap<>();
        for (ErpForecastCalendarMapper.Event event : calendar.selectEvents(tenantId, request.getWarehouseId(), ids, start, end)) {
            events.computeIfAbsent(event.getProductId(), key -> new HashMap<>()).put(event.getEventDate(), event);
        }
        Map<Long, Map<LocalDate, ErpForecastCalendarMapper.DayContext>> context = new HashMap<>();
        for (ErpForecastCalendarMapper.DayContext day : calendar.selectDayContext(tenantId, request.getWarehouseId(),
                ids, start, end)) {
            context.computeIfAbsent(day.getProductId(), key -> new HashMap<>()).put(day.getSaleDate(), day);
        }
        ObjectNode payload = json.createObjectNode().put("as_of", asOf.toString());
        payload.putObject("options").put("engine", "statsforecast").put("horizon", request.getHorizon())
                .put("auto_select", request.isAutoSelect()).put("history_days", request.getHistoryDays())
                .put("enhanced_features", request.isEnhancedFeatures())
                .put("selection_target", request.getSelectionTarget())
                .put("export_frepple", false);
        ArrayNode series = payload.putArray("series");
        for (ErpForecastSubmitReqVO.Item item : request.getItems()) {
            Long id = item.getProductId();
            ObjectNode row = series.addObject().put("sku", id.toString())
                    .put("warehouse", request.getWarehouseId().toString());
            Long categoryId = productById.get(id).getCategoryId();
            if (categoryId != null) {
                row.put("category", categoryId.toString());
            }
            if (item.getChannel() != null && !item.getChannel().isBlank()) {
                row.put("channel", item.getChannel().trim());
            }
            ArrayNode observations = row.putArray("history");
            TreeMap<LocalDate, BigDecimal> daily = history.get(id);
            Map<LocalDate, ErpForecastCalendarMapper.Event> productEvents = events.getOrDefault(id, Map.of());
            Map<LocalDate, ErpForecastCalendarMapper.DayContext> productContext = context.getOrDefault(id, Map.of());
            if (daily != null) {
                // Do not invent demand history before the first observed shipment.
                for (LocalDate date = daily.firstKey(); !date.isAfter(asOf); date = date.plusDays(1)) {
                    ObjectNode observation = observations.addObject().put("sale_date", date.toString())
                            .put("sale_qty", quantity(daily.getOrDefault(date, BigDecimal.ZERO), id, "实销"));
                    addCalendar(observation, productEvents.get(date));
                    ErpForecastCalendarMapper.DayContext day = productContext.get(date);
                    addPlan(observation, day);
                    if (day != null && day.getAvailableMinutes() != null) {
                        observation.put("available_minutes", day.getAvailableMinutes());
                    }
                }
            }
            ArrayNode future = row.putArray("future_features");
            for (int step = 1; step <= longestHorizon; step++) {
                LocalDate date = asOf.plusDays(step);
                ObjectNode feature = future.addObject().put("sale_date", date.toString());
                addCalendar(feature, productEvents.get(date));
                addPlan(feature, productContext.get(date));
            }
            ObjectNode inventory = row.putObject("inventory_snapshot")
                    .put("current_stock", quantity(available.getOrDefault(id, BigDecimal.ZERO), id, "库存"))
                    .put("lead_time", item.getLeadTime()).put("moq", item.getMoq())
                    .put("in_transit_qty", item.getInTransitQty() == null ? 0 : item.getInTransitQty());
            if (item.getOrderMultiple() != null) {
                inventory.put("order_multiple", item.getOrderMultiple());
            }
            if (item.getServiceLevel() != null) {
                inventory.put("service_level", item.getServiceLevel());
            }
        }
        return payload;
    }

    private static void addCalendar(ObjectNode row, ErpForecastCalendarMapper.Event event) {
        row.put("promo_flag", event == null ? 0 : event.getPromoFlag())
                .put("holiday_flag", event == null ? 0 : event.getHolidayFlag());
        if (event != null) {
            row.put("event_name", event.getEventName());
        }
    }

    private static void addPlan(ObjectNode row, ErpForecastCalendarMapper.DayContext day) {
        if (day == null) {
            return;
        }
        if (day.getDiscountRate() != null) {
            row.put("discount_rate", day.getDiscountRate());
        }
        if (day.getPromoPhase() != null) {
            row.put("promo_phase", day.getPromoPhase());
        }
        if (day.getKnownAt() != null) {
            row.put("known_at", day.getKnownAt().toString());
        }
    }

    private static int quantity(BigDecimal value, Long productId, String kind) {
        if (value != null && value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(1_000_000_000)) <= 0
                && value.stripTrailingZeros().scale() <= 0) {
            return value.intValueExact();
        }
        throw invalidParamException("ERP 产品 {} 的{}数量必须是 0 到 1000000000 之间的整数", productId, kind);
    }
}
