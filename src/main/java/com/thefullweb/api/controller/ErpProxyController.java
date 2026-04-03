package com.thefullweb.api.controller;

import com.thefullweb.api.service.ErpProxyService;
import com.thefullweb.api.service.ErpProxyService.ErpProxyException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// the_full_web 서버 전용 ERP 프록시 컨트롤러
@RestController
@RequestMapping("/api/internal/erp")
public class ErpProxyController {

    private final ErpProxyService erpProxyService;
    private final String internalApiSecret;

    public ErpProxyController(
            ErpProxyService erpProxyService,
            @Value("${internal.api.secret:}") String internalApiSecret) {
        this.erpProxyService = erpProxyService;
        this.internalApiSecret = internalApiSecret == null ? "" : internalApiSecret.trim();
    }

    // ERP 사용자 존재 여부 조회 프록시
    @GetMapping("/user/exists")
    public ResponseEntity<Map<String, Object>> getUserExists(
            @RequestParam("user_id") String userId,
            HttpServletRequest request) {
        if (!hasInternalAccess(request)) {
            return forbiddenInternalApi();
        }

        String normalizedUserId = normalizeText(userId);
        if (normalizedUserId.isEmpty() || !isValidInternalUserId(normalizedUserId)) {
            return ResponseEntity.badRequest().body(Map.of("error", "user_id가 올바르지 않습니다."));
        }

        try {
            return ResponseEntity.ok(erpProxyService.fetchInternalUserExists(normalizedUserId));
        } catch (ErpProxyException ex) {
            return toErrorResponse(ex);
        }
    }

    // ERP 메일 계정 조회 프록시
    @GetMapping("/user/mail-auth")
    public ResponseEntity<Map<String, Object>> getUserMailAuth(
            @RequestParam("user_id") String userId,
            HttpServletRequest request) {
        if (!hasInternalAccess(request)) {
            return forbiddenInternalApi();
        }

        String normalizedUserId = normalizeText(userId);
        if (normalizedUserId.isEmpty() || !isValidInternalUserId(normalizedUserId)) {
            return ResponseEntity.badRequest().body(Map.of("error", "user_id가 올바르지 않습니다."));
        }

        try {
            return ResponseEntity.ok(erpProxyService.fetchInternalUserMailAuth(normalizedUserId));
        } catch (ErpProxyException ex) {
            return toErrorResponse(ex);
        }
    }

    // ERP 고객문의 웹훅 전송 프록시
    @PostMapping("/contact-inquiry/webhook")
    public ResponseEntity<Map<String, Object>> triggerContactInquiryWebhook(
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        if (!hasInternalAccess(request)) {
            return forbiddenInternalApi();
        }

        Map<String, Object> requestBody = body == null ? new LinkedHashMap<>() : body;
        Map<String, Object> payload = toMap(requestBody.get("payload"));
        if (payload.isEmpty()) {
            payload = extractPayloadFallback(requestBody);
        }

        String eventType = normalizeText(requestBody.get("eventType"));
        List<String> preferredUserIds = parseStringList(requestBody.get("preferredUserIds"));
        return ResponseEntity.ok(erpProxyService.triggerContactInquiryWebhook(eventType, payload, preferredUserIds));
    }

    // 내부 연동 전용 접근 차단 응답
    private ResponseEntity<Map<String, Object>> forbiddenInternalApi() {
        return ResponseEntity.status(403).body(Map.of("error", "내부 연동 전용 ERP 프록시 API입니다."));
    }

    // ERP 오류 상태/메시지를 그대로 응답으로 변환
    private ResponseEntity<Map<String, Object>> toErrorResponse(ErpProxyException ex) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("error", normalizeText(ex.getMessage()));
        if (!normalizeText(ex.getDetails()).isEmpty()) {
            payload.put("details", ex.getDetails());
        }
        return ResponseEntity.status(ex.getStatusCode()).body(payload);
    }

    // the_full_web 내부 서버 호출 또는 공유 시크릿만 허용
    private boolean hasInternalAccess(HttpServletRequest request) {
        String remoteAddr = normalizeText(request.getRemoteAddr());
        if ("127.0.0.1".equals(remoteAddr) || "::1".equals(remoteAddr) || "0:0:0:0:0:0:0:1".equals(remoteAddr)) {
            return true;
        }

        String requestSecret = normalizeText(request.getHeader("X-THEFULL-INTERNAL-SECRET"));
        return !internalApiSecret.isEmpty() && internalApiSecret.equals(requestSecret);
    }

    // ERP 내부 연동 user_id 형식 검증
    private boolean isValidInternalUserId(String userId) {
        return userId.matches("^[A-Za-z0-9._-]{1,40}$");
    }

    // payload 키가 없을 때 요청 본문을 payload로 간주
    private Map<String, Object> extractPayloadFallback(Map<String, Object> requestBody) {
        Map<String, Object> payload = new LinkedHashMap<>(requestBody);
        payload.remove("eventType");
        payload.remove("preferredUserIds");
        return payload;
    }

    // Object를 Map으로 안전 변환
    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object value) {
        if (value instanceof Map<?, ?> mapValue) {
            return (Map<String, Object>) mapValue;
        }
        return new LinkedHashMap<>();
    }

    // preferredUserIds 입력을 문자열 목록으로 정리
    private List<String> parseStringList(Object value) {
        List<String> userIds = new ArrayList<>();
        if (value instanceof List<?> listValue) {
            for (Object item : listValue) {
                String normalizedValue = normalizeText(item);
                if (!normalizedValue.isEmpty()) {
                    userIds.add(normalizedValue);
                }
            }
            return userIds;
        }

        String normalizedValue = normalizeText(value);
        if (normalizedValue.isEmpty()) {
            return userIds;
        }

        for (String item : normalizedValue.split(",")) {
            String userId = normalizeText(item);
            if (!userId.isEmpty()) {
                userIds.add(userId);
            }
        }
        return userIds;
    }

    // 공통 문자열 정리
    private String normalizeText(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
