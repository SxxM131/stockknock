# StocKKnock 운영자 체크리스트

## 필수 설정

- [ ] Docker와 Compose가 설치된 서버를 준비하고 저장소 루트에서 `docker compose version`이 동작하는지 확인하세요.
- [ ] 기존 DB가 있으면 먼저 백업하고 복제 DB에서 JPA 스키마 변경을 검증하세요. 과거 news_analyses·news_stock_relations 또는 created_at 등 별도 열의 기존 데이터는 자동 이전되지 않습니다.
- [ ] 서버에서 `cp -n .env.example .env && chmod 600 .env`를 실행하고 기존 서비스별 .env와 혼동하지 않도록 루트 파일을 편집하세요.
- [ ] `openssl rand -hex 32` 출력값을 DB_PASSWORD에 넣고 기존 볼륨이라면 DB 계정 비밀번호를 먼저 같은 값으로 변경하세요.
- [ ] `openssl rand -hex 48` 출력값을 SKJWT_SECRET에 넣고 이전에 사용한 JWT 키는 재사용하지 마세요.
- [ ] `openssl rand -hex 32`를 한 번 더 실행해 INTERNAL_API_TOKEN에 넣고 브라우저에는 이 값을 전달하지 마세요.
- [ ] 과거 저장소에 노출된 실제 자격증명은 [시크릿 교체 문서](SECRET_ROTATION_CHECKLIST.md)를 참고해 각 서비스에서 폐기하고 재발급하세요.
- [ ] 서버에서 `docker compose config -q && docker compose up -d --build`를 실행한 뒤 `curl -fsS http://127.0.0.1:3000/health`로 기동을 확인하세요.

## 사용할 기능에 필요한 계정

- [ ] AI 기능을 사용하려면 [OpenAI API 키](https://platform.openai.com/api-keys)를 발급하고 결제·사용 한도를 확인한 뒤 OPENAI_API_KEY와 사용 가능한 GPT_MODEL을 설정하세요.
- [ ] 뉴스 탭을 채우려면 [NewsAPI](https://newsapi.org/register)에서 배포 용도와 기사 표시 권한에 맞는 플랜을 선택하고 NEWS_API_KEY를 입력하세요.
- [ ] 유튜브 브리핑을 사용하려면 [Google Cloud 콘솔](https://console.cloud.google.com/)에서 프로젝트를 만들고 YouTube Data API v3를 활성화한 뒤 해당 API로 제한한 키를 YOUTUBE_API_KEY에 입력하세요.
- [ ] 메일을 사용하려면 발신 Google 계정의 2단계 인증을 켜고 [앱 비밀번호](https://myaccount.google.com/apppasswords)를 발급해 MAIL_USERNAME과 MAIL_PASSWORD를 넣으세요.
- [ ] 가격 알림 메일이 필요하면 NOTIFICATION_EMAIL_ENABLED=true로 설정하고 서버에서 smtp.gmail.com의 TCP 587 연결이 허용되는지 확인하세요.
- [ ] 시세를 공개할 경우 공급자의 조회 한도와 재배포 허용 범위를 확인하고 테스트 종목의 가격·시각·통화를 원본과 대조하세요.

## 공개와 확인

- [ ] 도메인 DNS에 서버 주소를 등록하고 HTTPS 인증서를 발급한 뒤 프록시가 요청을 127.0.0.1:3000으로 전달하도록 설정하세요.
- [ ] CORS_ALLOWED_ORIGINS에 공개 주소를 경로 없이 입력하고 로그인·가입·메일 인증·AI 요청에 프록시 호출 제한을 적용하세요.
- [ ] `docker compose up -d`로 변경한 설정을 반영하고 외부에서 DB·FastAPI·Spring 포트에 직접 연결할 수 없는지 확인하세요.
- [ ] 유튜브 관리자 계정으로 가입하고 `docker compose exec postgres psql -U stockknock -d stockknockdb -c 'SELECT id, username FROM users;'`에서 본인 id를 확인한 뒤 ADMIN_USER_ID에 지정하고 `docker compose up -d knockbe`를 실행하세요.
- [ ] 관리자 로그인 JWT를 사용해 `POST /api/admin/youtube/channels`에 Authorization 헤더와 JSON 본문을 보내세요. 아래 예시의 자리표시자를 실제 값으로 바꾸세요.
- [ ] 일반 계정으로 관심 종목·포트폴리오를 추가하고 시세 수집 후 평가액과 알림 상태를 확인하세요.
- [ ] 활성화한 기능별로 실제 AI 답변, 뉴스와 유튜브 수집, 이메일 인증 코드 수신을 확인하고 DB 정기 백업과 복구 테스트를 설정하세요.

```http
POST /api/admin/youtube/channels
Authorization: Bearer <관리자 JWT>
Content-Type: application/json

{"channelId":"UC로 시작하는 실제 채널 ID","channelName":"표시 이름","isActive":true}
```
