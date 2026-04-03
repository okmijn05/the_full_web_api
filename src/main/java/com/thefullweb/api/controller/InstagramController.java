package com.thefullweb.api.controller;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.thefullweb.api.service.InstagramService;
import com.thefullweb.api.service.InstagramService.InstagramApiException;

// 홈 소셜 섹션 인스타그램 피드 조회 API
@RestController
@RequestMapping("/api/instagram")
public class InstagramController {

    // 인스타그램 피드 조회 서비스 주입
    private final InstagramService instagramService;

    public InstagramController(InstagramService instagramService) {
        this.instagramService = instagramService;
    }

    // 인스타그램 사용자 정보와 최신 미디어 목록 조회
    @GetMapping
    public ResponseEntity<Map<String, Object>> getInstagramFeed() {
        try {
            return ResponseEntity.ok(instagramService.getInstagramFeed());
        } catch (IllegalStateException ex) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("error", ex.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(payload);
        } catch (InstagramApiException ex) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("error", ex.getMessage());

            if (!ex.getDetails().isBlank()) {
                payload.put("details", ex.getDetails());
            }

            return ResponseEntity.status(ex.getStatusCode()).body(payload);
        }
    }
}
