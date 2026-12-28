package cn.iocoder.yudao.module.erp.controller.admin.forecast;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.erp.service.forecast.ErpForecastClient;
import cn.iocoder.yudao.module.erp.service.forecast.ErpForecastDataService;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import javax.validation.constraints.Pattern;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - ERP 销量预测与补货")
@RestController
@RequestMapping("/erp/forecast/tasks")
@Validated
@Slf4j
@ConditionalOnProperty(prefix = "yudao.erp.forecast", name = "enabled", havingValue = "true")
public class ErpForecastController {

    private static final String READ_PERMISSIONS =
            "@ss.hasPermission('erp:stock:query') and @ss.hasPermission('erp:sale-out:query')";

    private final ErpForecastDataService data;
    private final ErpForecastClient client;
    private final StringRedisTemplate redis;
    private final ZoneId businessZone;

    public ErpForecastController(ErpForecastDataService data, ErpForecastClient client, StringRedisTemplate redis,
                                  @Value("${yudao.erp.forecast.zone:Asia/Shanghai}") String businessZone) {
        this.data = data;
        this.client = client;
        this.redis = redis;
        this.businessZone = ZoneId.of(businessZone);
    }

    @PostMapping
    @Operation(summary = "按 ERP 销售出库和当前库存提交预测任务")
    @PreAuthorize(READ_PERMISSIONS)
    public CommonResult<ObjectNode> submit(@RequestBody @Valid ErpForecastSubmitReqVO request,
            @RequestHeader(value = "Idempotency-Key", required = false)
            @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestKey) {
        String owner = owner();
        LocalDate asOf = LocalDate.now(businessZone).minusDays(1);
        ObjectNode payload = data.snapshot(request, asOf);
        String key = requestKey == null ? UUID.randomUUID().toString() : requestKey;
        String taskId = client.submit(payload, "erp:" + owner + ":" + key);
        redis.opsForValue().set(taskKey(owner, taskId), "1", Duration.ofDays(7));
        log.info("ERP forecast accepted taskId={} owner={} warehouse={} series={}",
                taskId, owner, request.getWarehouseId(), request.getItems().size());
        return success(JsonNodeFactory.instance.objectNode().put("taskId", taskId).put("asOf", asOf.toString())
                .put("requestKey", key));
    }

    @GetMapping("/{taskId}")
    @Operation(summary = "查询预测任务状态")
    @PreAuthorize(READ_PERMISSIONS)
    public CommonResult<ObjectNode> status(@PathVariable("taskId") @Pattern(regexp = "[0-9a-f]{32}") String taskId) {
        checkOwner(taskId);
        return success(client.status(taskId));
    }

    @GetMapping("/{taskId}/result")
    @Operation(summary = "查询销量预测和建议补货量")
    @ApiAccessLog(responseEnable = false)
    @PreAuthorize(READ_PERMISSIONS)
    public CommonResult<ObjectNode> result(@PathVariable("taskId") @Pattern(regexp = "[0-9a-f]{32}") String taskId) {
        checkOwner(taskId);
        return success(client.result(taskId));
    }

    private void checkOwner(String taskId) {
        if (!Boolean.TRUE.equals(redis.hasKey(taskKey(owner(), taskId)))) {
            throw exception0(404, "ERP 预测任务不存在或已过期");
        }
    }

    private static String owner() {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (userId == null) {
            throw exception0(401, "请登录后查询预测任务");
        }
        return TenantContextHolder.getTenantId() + ":" + userId;
    }

    private static String taskKey(String owner, String taskId) {
        return "erp:forecast:owner:" + owner + ":" + taskId;
    }
}
