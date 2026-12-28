package cn.iocoder.yudao.module.erp.controller.admin.forecast;

import lombok.Data;

import javax.validation.Valid;
import javax.validation.constraints.DecimalMax;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

@Data
public class ErpForecastSubmitReqVO {

    @NotNull
    @Min(1)
    private Long warehouseId;

    @NotNull
    @Min(42)
    @Max(730)
    private Integer historyDays = 365;

    private boolean autoSelect = true;

    private boolean enhancedFeatures = true;

    @NotNull
    @Pattern(regexp = "daily|lead_time")
    private String selectionTarget = "daily";

    @NotNull
    @Min(1)
    @Max(90)
    private Integer horizon = 30;

    @NotNull
    @Size(min = 1, max = 50)
    @Valid
    private List<@NotNull Item> items;

    @Data
    public static class Item {

        @NotNull
        @Min(1)
        private Long productId;

        @Size(max = 120)
        private String channel;

        @NotNull
        @Min(1)
        @Max(90)
        private Integer leadTime;

        @NotNull
        @Min(0)
        @Max(1_000_000_000)
        private Integer moq = 1;

        @Min(1)
        @Max(1_000_000_000)
        private Integer orderMultiple;

        @DecimalMin(value = "0.5", inclusive = false)
        @DecimalMax(value = "1", inclusive = false)
        private BigDecimal serviceLevel;

        @Min(0)
        @Max(1_000_000_000)
        private Integer inTransitQty;
    }
}
