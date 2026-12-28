package cn.iocoder.yudao.module.erp.service.forecast;

import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;

@Component
@Slf4j
@ConditionalOnProperty(prefix = "yudao.erp.forecast", name = "enabled", havingValue = "true")
public class ErpForecastClient {

    private final URI endpoint;
    private final RestTemplate http;

    public ErpForecastClient(@Value("${yudao.erp.forecast.url:http://127.0.0.1:18765}") String url) {
        endpoint = URI.create(url);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(30000);
        http = new RestTemplate(factory);
    }

    public String submit(ObjectNode payload, String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", key);
        ObjectNode response = exchange("/v1/tasks", HttpMethod.POST, new HttpEntity<>(payload, headers),
                HttpStatus.ACCEPTED);
        String taskId = response.path("taskId").asText();
        if (!taskId.matches("[0-9a-f]{32}")) {
            throw exception0(502, "预测服务返回了无效任务编号");
        }
        return taskId;
    }

    public ObjectNode status(String taskId) {
        ObjectNode state = exchange("/v1/tasks/" + taskId, HttpMethod.GET, HttpEntity.EMPTY, HttpStatus.OK);
        // The FastAPI URLs are internal. ERP callers use this application's task routes.
        state.remove("resultUrl");
        state.remove("exports");
        return state;
    }

    public ObjectNode result(String taskId) {
        return exchange("/v1/tasks/" + taskId + "/result", HttpMethod.GET, HttpEntity.EMPTY, HttpStatus.OK);
    }

    private ObjectNode exchange(String path, HttpMethod method, HttpEntity<?> request, HttpStatus expected) {
        try {
            ResponseEntity<ObjectNode> response = http.exchange(endpoint.resolve(path), method, request, ObjectNode.class);
            if (response.getStatusCode() != expected || response.getBody() == null) {
                throw exception0(502, "预测服务返回了无效响应");
            }
            return response.getBody();
        } catch (HttpStatusCodeException ex) {
            int status = ex.getRawStatusCode();
            if (status == 404) {
                throw exception0(404, "预测任务或结果不存在");
            }
            if (status == 409) {
                throw exception0(409, method == HttpMethod.POST ? "该提交编号已用于不同的预测数据" : "预测任务尚无结果，请查询任务状态");
            }
            if (status == 429) {
                throw exception0(429, "预测队列已满，请稍后重试");
            }
            log.warn("Forecast service rejected {} {} with status {}", method, path, status);
            throw exception0(502, "预测服务未接受请求，请检查数据或服务配置");
        } catch (RestClientException ex) {
            log.warn("Forecast service request failed: {} {}", method, path);
            throw exception0(502, "预测服务暂不可用");
        }
    }
}
