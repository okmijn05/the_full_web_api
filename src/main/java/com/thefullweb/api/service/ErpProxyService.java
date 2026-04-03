package com.thefullweb.api.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

// ERP 내부 API/웹훅 프록시 서비스
@Service
public class ErpProxyService {

    // ERP 연동 HTTP 클라이언트
    private final RestClient restClient = RestClient.create();

    @Value("${erp.api.base-url:}")
    private String erpApiBaseUrl;

    @Value("${erp.inquiry.webhook-url:}")
    private String erpInquiryWebhookUrl;

    @Value("${erp.internal-api.secret:}")
    private String erpInternalApiSecret;

    @Value("${erp.webhook.secret:}")
    private String erpWebhookSecret;

    @Value("${erp.contact.routing.priority:user_id,position_type,department}")
    private String defaultPriorityCsv;

    @Value("${erp.contact.routing.user-ids:}")
    private String defaultUserIdsCsv;

    @Value("${erp.contact.routing.position-types:}")
    private String defaultPositionTypesCsv;

    @Value("${erp.contact.routing.departments:}")
    private String defaultDepartmentsCsv;

    // ERP 사용자 존재 여부 조회 프록시
    public Map<String, Object> fetchInternalUserExists(String userId) {
        String endpoint = UriComponentsBuilder
                .fromUriString(resolveErpApiBaseUrl() + "/Internal/User/Exists")
                .queryParam("user_id", normalizeText(userId))
                .toUriString();
        return requestGetMap(endpoint, buildErpInternalHeaders());
    }

    // ERP 메일 계정 조회 프록시
    public Map<String, Object> fetchInternalUserMailAuth(String userId) {
        String endpoint = UriComponentsBuilder
                .fromUriString(resolveErpApiBaseUrl() + "/Internal/User/MailAuth")
                .queryParam("user_id", normalizeText(userId))
                .toUriString();
        return requestGetMap(endpoint, buildErpInternalHeaders());
    }

    // 고객문의 ERP 웹훅 전송 프록시
    public Map<String, Object> triggerContactInquiryWebhook(
            String eventType,
            Map<String, Object> payload,
            List<String> preferredUserIds) {
        String webhookUrl = resolveErpWebhookUrl();
        if (webhookUrl.isEmpty()) {
            return buildWebhookResult(false, "erp_webhook_not_configured", null, "");
        }

        Map<String, Object> normalizedPayload = new LinkedHashMap<>();
        if (payload != null) {
            normalizedPayload.putAll(payload);
        }

        List<String> mergedUserIds = mergeUserIds(preferredUserIds, parseCsvTexts(defaultUserIdsCsv));
        if (!normalizedPayload.containsKey("user_id") && !mergedUserIds.isEmpty()) {
            normalizedPayload.put("user_id", mergedUserIds.get(0));
        }
        if (!normalizedPayload.containsKey("target_user_id") && !mergedUserIds.isEmpty()) {
            normalizedPayload.put("target_user_id", mergedUserIds.get(0));
        }
        if (!normalizedPayload.containsKey("target_user_ids") && !mergedUserIds.isEmpty()) {
            normalizedPayload.put("target_user_ids", mergedUserIds);
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("eventType", normalizeText(eventType).isEmpty() ? "CONTACT_INQUIRY_CREATED" : normalizeText(eventType));
        requestBody.put("sourceSystem", "the_full_web_api");
        requestBody.put("payload", normalizedPayload);
        requestBody.put("routingHints", buildRoutingHints(mergedUserIds));

        try {
            Map<String, Object> erpResponse = requestPostMap(webhookUrl, buildErpWebhookHeaders(), requestBody);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("queued", true);

            String code = normalizeText(erpResponse.get("code"));
            if (!code.isEmpty()) {
                result.put("code", code);
            }

            String message = normalizeText(erpResponse.get("message"));
            if (!message.isEmpty()) {
                result.put("message", message);
            }

            if (erpResponse.containsKey("routing")) {
                result.put("routing", erpResponse.get("routing"));
            }

            return result;
        } catch (ErpProxyException ex) {
            return buildWebhookResult(false, "erp_webhook_failed", ex.getStatusCode(), ex.getDetails());
        } catch (RuntimeException ex) {
            return buildWebhookResult(false, "erp_webhook_exception", null, normalizeText(ex.getMessage()));
        }
    }

    // ERP 웹훅 응답을 the_full_web에서 그대로 사용할 수 있게 정리
    private Map<String, Object> buildWebhookResult(
            boolean queued,
            String reason,
            HttpStatusCode statusCode,
            String errorMessage) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("queued", queued);
        if (!queued) {
            result.put("reason", reason);
        }
        if (statusCode != null) {
            result.put("status", statusCode.value());
        }
        if (!normalizeText(errorMessage).isEmpty()) {
            result.put("error", normalizeText(errorMessage));
        }
        return result;
    }

    // ERP 웹훅 요청용 라우팅 힌트 구성
    private Map<String, Object> buildRoutingHints(List<String> mergedUserIds) {
        Map<String, Object> routingHints = new LinkedHashMap<>();

        List<String> priority = parsePriorityRules(defaultPriorityCsv);
        if (priority.isEmpty()) {
            priority = List.of("user_id", "position_type", "department");
        }

        if (!mergedUserIds.isEmpty()) {
            routingHints.put("priority", priority);
            routingHints.put("userIds", mergedUserIds);
        }

        List<Integer> positionTypes = parseCsvNumbers(defaultPositionTypesCsv);
        if (!positionTypes.isEmpty()) {
            routingHints.put("positionTypes", positionTypes);
        }

        List<Integer> departments = parseCsvNumbers(defaultDepartmentsCsv);
        if (!departments.isEmpty()) {
            routingHints.put("departments", departments);
        }

        return routingHints;
    }

    // ERP API 베이스 주소 결정
    private String resolveErpApiBaseUrl() {
        String configuredBaseUrl = normalizeText(erpApiBaseUrl).replaceAll("/+$", "");
        return configuredBaseUrl.isEmpty() ? "http://127.0.0.1:8080" : configuredBaseUrl;
    }

    // ERP 문의 웹훅 주소 결정
    private String resolveErpWebhookUrl() {
        String explicitWebhookUrl = normalizeText(erpInquiryWebhookUrl);
        if (!explicitWebhookUrl.isEmpty()) {
            return explicitWebhookUrl;
        }

        String baseUrl = resolveErpApiBaseUrl();
        return baseUrl.isEmpty() ? "" : baseUrl + "/ERP/ContactInquiryWebhook";
    }

    // ERP 내부 API 호출 헤더 구성
    private Map<String, String> buildErpInternalHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");

        String internalSecret = normalizeText(erpInternalApiSecret);
        if (!internalSecret.isEmpty()) {
            headers.put("X-THEFULL-INTERNAL-SECRET", internalSecret);
        }

        return headers;
    }

    // ERP 웹훅 호출 헤더 구성
    private Map<String, String> buildErpWebhookHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");

        String webhookSecret = normalizeText(erpWebhookSecret);
        if (!webhookSecret.isEmpty()) {
            headers.put("X-ERP-WEBHOOK-SECRET", webhookSecret);
        }

        return headers;
    }

    // GET 호출 JSON 응답을 Map 형태로 수신
    @SuppressWarnings("unchecked")
    private Map<String, Object> requestGetMap(String url, Map<String, String> headers) {
        try {
            RestClient.RequestHeadersSpec<?> requestSpec = restClient.get().uri(url);
            for (Map.Entry<String, String> header : headers.entrySet()) {
                requestSpec = requestSpec.header(header.getKey(), header.getValue());
            }

            Map<String, Object> response = requestSpec.retrieve().body(Map.class);
            return response == null ? Collections.emptyMap() : response;
        } catch (RestClientResponseException ex) {
            throw new ErpProxyException(
                    ex.getStatusCode(),
                    "ERP API 호출에 실패했습니다.",
                    normalizeText(ex.getResponseBodyAsString()));
        } catch (ResourceAccessException ex) {
            throw new ErpProxyException(
                    HttpStatusCode.valueOf(502),
                    "ERP API 서버에 연결할 수 없습니다.",
                    normalizeText(ex.getMessage()));
        }
    }

    // POST 호출 JSON 응답을 Map 형태로 수신
    @SuppressWarnings("unchecked")
    private Map<String, Object> requestPostMap(String url, Map<String, String> headers, Object body) {
        try {
            RestClient.RequestBodySpec requestSpec = restClient.post().uri(url);
            for (Map.Entry<String, String> header : headers.entrySet()) {
                requestSpec = requestSpec.header(header.getKey(), header.getValue());
            }

            Map<String, Object> response = requestSpec
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            return response == null ? Collections.emptyMap() : response;
        } catch (RestClientResponseException ex) {
            throw new ErpProxyException(
                    ex.getStatusCode(),
                    "ERP 웹훅 호출에 실패했습니다.",
                    normalizeText(ex.getResponseBodyAsString()));
        } catch (ResourceAccessException ex) {
            throw new ErpProxyException(
                    HttpStatusCode.valueOf(502),
                    "ERP 웹훅 서버에 연결할 수 없습니다.",
                    normalizeText(ex.getMessage()));
        }
    }

    // 문자열 CSV를 중복 없는 문자열 목록으로 변환
    private List<String> parseCsvTexts(Object value) {
        String normalized = normalizeText(value);
        if (normalized.isEmpty()) {
            return List.of();
        }

        Set<String> values = new LinkedHashSet<>();
        for (String item : normalized.split(",")) {
            String text = normalizeText(item);
            if (!text.isEmpty()) {
                values.add(text);
            }
        }
        return new ArrayList<>(values);
    }

    // 문자열 CSV를 정수 목록으로 변환
    private List<Integer> parseCsvNumbers(Object value) {
        List<Integer> values = new ArrayList<>();
        for (String item : parseCsvTexts(value)) {
            try {
                values.add(Integer.valueOf(item));
            } catch (NumberFormatException ignored) {
                // 숫자로 변환되지 않는 값은 라우팅 대상에서 제외
            }
        }
        return values;
    }

    // 허용 라우팅 우선순위만 유지
    private List<String> parsePriorityRules(Object value) {
        List<String> parsed = new ArrayList<>();
        for (String item : parseCsvTexts(value)) {
            String normalized = normalizeText(item).toLowerCase().replace("-", "_").replace(" ", "_");
            if ("user_id".equals(normalized) || "position_type".equals(normalized) || "department".equals(normalized)) {
                parsed.add(normalized);
            }
        }
        return parsed;
    }

    // 요청 우선 user_id와 기본 user_id 설정을 하나로 합침
    private List<String> mergeUserIds(List<String> preferredUserIds, List<String> defaultUserIds) {
        Set<String> merged = new LinkedHashSet<>();

        if (preferredUserIds != null) {
            for (String userId : preferredUserIds) {
                String normalizedUserId = normalizeText(userId);
                if (!normalizedUserId.isEmpty()) {
                    merged.add(normalizedUserId);
                }
            }
        }

        for (String userId : defaultUserIds) {
            String normalizedUserId = normalizeText(userId);
            if (!normalizedUserId.isEmpty()) {
                merged.add(normalizedUserId);
            }
        }

        return new ArrayList<>(merged);
    }

    // 공통 문자열 정리
    private String normalizeText(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    // ERP 프록시 예외 모델
    public static class ErpProxyException extends RuntimeException {

        private final HttpStatusCode statusCode;
        private final String details;

        public ErpProxyException(HttpStatusCode statusCode, String message, String details) {
            super(message);
            this.statusCode = statusCode;
            this.details = details == null ? "" : details;
        }

        public HttpStatusCode getStatusCode() {
            return statusCode;
        }

        public String getDetails() {
            return details;
        }
    }
}
