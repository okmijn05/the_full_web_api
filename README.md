# the_full_web_api

`the_full_web` 전용 백엔드 API 프로젝트입니다.

## 기술 스택
- Java 17
- Spring Boot 3.5.x
- MyBatis (Mapper Interface + XML)
- MySQL

## 설정 파일 구조

```bash
src/main/resources/application.properties
src/main/resources/application.properties_local
src/main/resources/application.properties_real
src/main/resources/application-secret-local.properties
src/main/resources/application-secret-real.properties
```

- 기본 실행은 `application.properties` 기준이며 local 설정을 사용합니다.
- local 값은 `application.properties_local`, 운영 참고값은 `application.properties_real`에 정리합니다.
- DB 계정/비밀값은 `application-secret-local.properties`, `application-secret-real.properties`에서 분리합니다.

## 실행

```bash
cd c:\Users\wonu\git\the_full_web_api
.\gradlew.bat bootRun
```

## 주요 API

### Contact
- `GET /api/contact/inquiries` 문의 목록
- `POST /api/contact/inquiries` 문의 등록
- `GET /api/contact/inquiries/{id}` 문의 상세
- `DELETE /api/contact/inquiries/{id}` 문의 소프트삭제(del_yn='Y')
- `GET /api/contact/inquiries/{id}/reply` 문의 답변 조회
- `POST /api/contact/inquiries/{id}/reply` 문의 답변 저장/수정

### Promotion
- `GET /api/promotion/posts?q=&field=title|content|all` 게시글 목록/검색
- `POST /api/promotion/posts` 게시글 등록
- `GET /api/promotion/posts/{id}` 게시글 상세
- `PATCH /api/promotion/posts/{id}` 게시글 수정
- `DELETE /api/promotion/posts/{id}` 게시글 소프트삭제(del_yn='Y')
- `GET /api/promotion/posts/{id}/adjacent` 이전글/다음글

## DB 초기화
`src/main/resources/schema.sql`이 실행되어 테이블이 자동 생성됩니다.
