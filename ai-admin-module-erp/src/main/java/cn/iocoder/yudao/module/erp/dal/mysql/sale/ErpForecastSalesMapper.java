package cn.iocoder.yudao.module.erp.dal.mysql.sale;

import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface ErpForecastSalesMapper {

    // Approved shipments represent demand. Returns are a separate inventory movement.
    @Select({
            "<script>",
            "SELECT i.product_id AS productId, CAST(o.out_time AS DATE) AS saleDate, SUM(i.count) AS quantity",
            "FROM erp_sale_out o JOIN erp_sale_out_items i ON i.out_id = o.id",
            "WHERE o.deleted = 0 AND i.deleted = 0 AND o.status = #{status}",
            "AND i.warehouse_id = #{warehouseId} AND o.out_time &gt;= #{start} AND o.out_time &lt; #{end}",
            "AND i.product_id IN",
            "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "GROUP BY i.product_id, CAST(o.out_time AS DATE)",
            "</script>"
    })
    List<DailySales> selectDailySales(@Param("warehouseId") Long warehouseId,
                                      @Param("productIds") Collection<Long> productIds,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end,
                                      @Param("status") Integer status);

    @Data
    class DailySales {
        private Long productId;
        private LocalDate saleDate;
        private BigDecimal quantity;
    }
}
