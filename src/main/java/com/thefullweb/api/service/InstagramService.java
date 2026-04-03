package com.thefullweb.api.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

// 홈 소셜 섹션 인스타그램 데이터 조회 서비스
@Service
public class InstagramService {

    // 인스타그램 Graph API 호출용 클라이언트
    private final RestClient restClient = RestClient.create();

    // application-secret-*.properties에서 읽는 인스타그램 access token
    @Value("${instagram.access-token:}")
    private String accessToken;

    // 홈 소셜 섹션에 노출할 사용자 정보와 최신 미디어 조회
    public Map<String, Object> getInstagramFeed() {
        String normalizedAccessToken = normalize(accessToken);
        if (normalizedAccessToken.isEmpty()) {
            throw new IllegalStateException("Missing Instagram access token.");
        }

        Map<String, Object> meData = null;
        HttpStatusCode meErrorStatus = HttpStatusCode.valueOf(500);
        String meErrorText = "";
        String[] meFieldsCandidates = {
                "id,username,media_count,profile_picture_url",
                "id,username,media_count",
        };

        for (String fields : meFieldsCandidates) {
            try {
                meData = requestMap(
                        UriComponentsBuilder.fromUriString("https://graph.instagram.com/me")
                                .queryParam("fields", fields)
                                .queryParam("access_token", normalizedAccessToken)
                                .toUriString());
                break;
            } catch (InstagramApiException ex) {
                meErrorStatus = ex.getStatusCode();
                meErrorText = ex.getDetails();
            }
        }

        if (meData == null) {
            throw new InstagramApiException(meErrorStatus, "Failed to fetch Instagram user.", meErrorText);
        }

        String userId = normalize(meData.get("id"));
        if (userId.isEmpty()) {
            throw new InstagramApiException(
                    HttpStatusCode.valueOf(500),
                    "Failed to fetch Instagram user.",
                    "Instagram user id is missing.");
        }

        Map<String, Object> mediaData;
        try {
            mediaData = requestMap(
                    UriComponentsBuilder.fromUriString("https://graph.instagram.com/" + userId + "/media")
                            .queryParam("fields", "id,caption,media_type,media_url,thumbnail_url,permalink,timestamp")
                            .queryParam("limit", 8)
                            .queryParam("access_token", normalizedAccessToken)
                            .toUriString());
        } catch (InstagramApiException ex) {
            throw new InstagramApiException(ex.getStatusCode(), "Failed to fetch Instagram media.", ex.getDetails());
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user", meData);
        payload.put("data", toMediaItems(mediaData.get("data")));
        return payload;
    }

    // 인스타그램 API JSON 응답을 Map 형태로 수신
    @SuppressWarnings("unchecked")
    private Map<String, Object> requestMap(String url) {
        try {
            Map<String, Object> response = restClient.get()
                    .uri(url)
                    .retrieve()
                    .body(Map.class);
            return response == null ? Collections.emptyMap() : response;
        } catch (RestClientResponseException ex) {
            throw new InstagramApiException(
                    ex.getStatusCode(),
                    "Instagram API request failed.",
                    normalize(ex.getResponseBodyAsString()));
        }
    }

    // 미디어 배열 응답 안전 변환
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> toMediaItems(Object value) {
        if (!(value instanceof List<?> mediaItems)) {
            return Collections.emptyList();
        }

        return mediaItems.stream()
                .filter((item) -> item instanceof Map<?, ?>)
                .map((item) -> (Map<String, Object>) item)
                .toList();
    }

    // 문자열 입력값 공백 정리
    private String normalize(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    // 인스타그램 API 오류 상태/본문 전달용 예외
    public static class InstagramApiException extends RuntimeException {

        private final HttpStatusCode statusCode;
        private final String details;

        public InstagramApiException(HttpStatusCode statusCode, String message, String details) {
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
