package cn.iocoder.yudao.module.erp.dal.mysql.sale;

import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Mapper
public interface ErpForecastCalendarMapper {

    @Select({
            "<script>",
            "SELECT product_id AS productId, event_date AS eventDate, event_name AS eventName,",
            "promo_flag AS promoFlag, holiday_flag AS holidayFlag FROM erp_forecast_calendar",
            "WHERE tenant_id = #{tenantId} AND warehouse_id = #{warehouseId} AND event_date BETWEEN #{start} AND #{end}",
            "AND product_id IN",
            "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "</script>"
    })
    List<Event> selectEvents(@Param("tenantId") long tenantId, @Param("warehouseId") Long warehouseId,
                             @Param("productIds") Collection<Long> productIds,
                             @Param("start") LocalDate start, @Param("end") LocalDate end);

    @Data
    class Event {
        private Long productId;
        private LocalDate eventDate;
        private String eventName;
        private int promoFlag;
        private int holidayFlag;
    }

    @Select({
            "<script>",
            "SELECT product_id AS productId, sale_date AS saleDate, available_minutes AS availableMinutes,",
            "discount_rate AS discountRate, promo_phase AS promoPhase, known_at AS knownAt",
            "FROM erp_forecast_day_context WHERE tenant_id = #{tenantId} AND warehouse_id = #{warehouseId}",
            "AND sale_date BETWEEN #{start} AND #{end} AND product_id IN",
            "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "</script>"
    })
    List<DayContext> selectDayContext(@Param("tenantId") long tenantId, @Param("warehouseId") Long warehouseId,
                                      @Param("productIds") Collection<Long> productIds,
                                      @Param("start") LocalDate start, @Param("end") LocalDate end);

    @Data
    class DayContext {
        private Long productId;
        private LocalDate saleDate;
        private Integer availableMinutes;
        private BigDecimal discountRate;
        private String promoPhase;
        private LocalDate knownAt;
    }
}
