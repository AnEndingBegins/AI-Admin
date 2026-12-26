package cn.iocoder.yudao.module.primate.controller.admin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.primate.controller.admin.animal.PrimateAnimalController;
import cn.iocoder.yudao.module.primate.controller.admin.workflow.PrimateWorkflowController;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.format.DateTimeParseException;

/**
 * 为灵长类管理接口返回可直接修正的业务错误信息。
 * 未知系统异常仍交给全局异常处理器，避免将 SQL 或堆栈信息暴露给浏览器。
 */
@RestControllerAdvice(assignableTypes = {PrimateAnimalController.class, PrimateWorkflowController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class PrimateControllerExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public CommonResult<?> businessException(RuntimeException ex, HttpServletRequest request) {
        String message = ex.getMessage();
        log.warn("[primate-business-rejected] {} {}: {}", request.getMethod(), request.getRequestURI(), message);
        return CommonResult.error(400, message == null || message.trim().isEmpty()
                ? "提交的数据或当前业务状态不正确，请检查后重试" : message);
    }

    @ExceptionHandler(DateTimeParseException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public CommonResult<?> invalidDate(DateTimeParseException ex, HttpServletRequest request) {
        log.warn("[primate-invalid-date] {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getParsedString());
        return CommonResult.error(400, "日期格式不正确，请按 YYYY-MM-DD 填写");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public CommonResult<?> dataConflict(DataIntegrityViolationException ex) {
        String detail = rootMessage(ex).toLowerCase();
        log.warn("[primate-data-conflict] {}", rootMessage(ex));
        if (detail.contains("duplicate") || detail.contains("unique") || detail.contains("1062")) {
            return CommonResult.error(409, "保存失败：耳标、芯片号或业务编号已存在，请更换后重试");
        }
        if (detail.contains("foreign key") || detail.contains("constraint fails")) {
            return CommonResult.error(409, "保存失败：关联的动物、栏舍或客户记录不存在，或仍被其他记录引用");
        }
        return CommonResult.error(400, "保存失败：请检查必填字段和关联数据是否完整");
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? "" : current.getMessage();
    }
}
