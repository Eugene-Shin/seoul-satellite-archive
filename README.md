# Seoul Satellite Archive

| 구성 | 스택 | 기본 포트 |
| --- | --- | --- |
| `frontend/` | Next.js (TypeScript, Tailwind) | 3000 |
| `backend/` | Spring Boot 4 (Java 21, Gradle) | 8080 |
| postgis | PostgreSQL 18 + PostGIS 3.6 | 5432 |

## 실행

```bash
cp .env.example .env
docker compose up -d --build
```

- 프론트엔드: http://localhost:3000
- 백엔드: http://localhost:8080 (Swagger: `/swagger-ui.html`, 헬스체크: `/health`)
- 종료: `docker compose down` (DB 데이터 삭제: `-v`)

## 로컬 개발

DB만 compose로 띄우고 나머지는 직접 실행한다.

```bash
docker compose up -d postgis
cd backend && ./gradlew bootRun     # Windows: gradlew.bat bootRun

cd frontend
echo "NEXT_PUBLIC_API_URL=http://localhost:8080" > .env.local   # 없으면 dev/build가 시작하자마자 실패 (Bash 기준)
npm ci && npm run dev
```

## 환경변수

`.env.example` 참고. `NEXT_PUBLIC_API_URL`은 프론트 **빌드 시점**에 번들에 박히므로 값을 바꾸면 이미지를 다시 빌드해야 한다.

- 값이 없거나 URL 형식이 아니면 `next.config.ts`에서 빌드(`dev` 포함)가 실패한다.
- 프론트 Docker 빌드는 `--build-arg NEXT_PUBLIC_API_URL=...`이 있으면 그 값을, 없으면 `frontend/`의 env 파일(`.env.production`, `.env`) 값을 쓴다. `.env*.local`은 로컬 전용이라 Docker 빌드에 들어가지 않는다(`.dockerignore`). compose는 항상 빌드 인자로 넘긴다.
- 이 값의 출처(origin)가 CSP `connect-src`에 들어간다.
- `NEXT_PUBLIC_VWORLD_KEY`(선택)는 VWorld 배경지도(WMTS/TMS) 키다. 역시 빌드 시점에 박히고, 없으면 배경 없이 footprint만 표시한다. 로컬 개발은 `frontend/.env.local`, Docker는 루트 `.env` 값을 compose가 빌드 인자로 넘긴다. 키는 브라우저에 노출되는 값이다.

### 파일 아카이빙

- 받은 파일은 아카이브 저장소에 둔다. compose는 호스트 폴더 `ARCHIVE_HOST_DIR`(기본 `~/ssa-archive`)을 컨테이너 `/archive`에 마운트하고 `ARCHIVE_ROOT=/archive`로 넘긴다. 로컬 `bootRun`은 `ARCHIVE_ROOT`, 없으면 `~/ssa-archive`를 쓴다.
- 출처 계정은 백엔드 환경변수로만 받는다. DB에 저장하지 않고 프론트에 넘기지 않는다(`NEXT_PUBLIC_`을 붙이지 않는다). 비워 두면 서버는 정상으로 뜨고 그 출처의 파일만 아카이빙 실패로 남는다.

| 환경변수 | 출처 | 값 |
| --- | --- | --- |
| `PROVIDER_NASA_CMR_TOKEN` | NASA Earthdata (HLS, ECOSTRESS, MODIS, Sentinel-1) | Earthdata 사용자 토큰 |
| `PROVIDER_USGS_USERNAME` | USGS (Landsat) | ERS 아이디 |
| `PROVIDER_USGS_TOKEN` | USGS (Landsat) | M2M 애플리케이션 토큰. M2M API 접근 승인을 받은 계정이어야 한다 |

## 운영 배포

필수 값이 없으면 compose 단계에서 실패한다. postgis 포트는 외부에 열지 않는다.

```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
```

필수: `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `NEXT_PUBLIC_API_URL`

아카이브 저장소는 `ARCHIVE_HOST_DIR`로 용량이 넉넉한 호스트 폴더를 지정한다(없으면 `~/ssa-archive`). 출처 계정(`PROVIDER_*`)은 선택이지만, 없으면 그 출처의 파일은 받지 못한다.

## 백엔드

Spring Boot 4, Spring Data JPA, Flyway, PostGIS(Hibernate Spatial), Testcontainers(테스트).

| 패키지 | 역할 |
| --- | --- |
| `image` | 영상 검색·상세·관리 API |
| `collection`, `provider` | 컬렉션(출처의 제품 단위)과 영상 제공 기관 |
| `collect` | 메타데이터 수집: 수집 대상, 스케줄러, 실행 대기열·워커, 출처별 검색 클라이언트(STAC, CMR)와 매퍼 |
| `archive` | 파일 아카이빙: 대기열·워커, 경로 규칙, 출처별 인증(`DownloadAccess`: Earthdata 토큰, USGS M2M), 아카이빙 작업, 파일·주요 밴드 zip 다운로드 |
| `monitor` | 헬스체크, Swagger 설정 |
| `global` | 설정, 예외·응답 형식, 페이징, 공간 데이터 변환 |

- 테스트는 Testcontainers로 PostGIS를 띄우므로 Docker(Rancher Desktop 등)가 실행 중이어야 한다.
- 수집·아카이빙 워커는 같은 대기열을 여러 서버가 나눠 처리할 수 있게 행 잠금(`SKIP LOCKED`)으로 하나씩 꺼낸다.

## 프론트엔드

Next.js 16 (App Router), React 19, TanStack Query, nuqs(URL 상태), zod, Tailwind CSS 4, shadcn/ui(Base UI).

### 폴더 구조

```
frontend/src/
├── app/                  # 라우트, 레이아웃, 전역 CSS, 에러 화면, Provider
├── features/
│   ├── image/            # 영상 검색·상세·관리
│   │   ├── search/       #   검색 조건, 결과, 상세(파일 목록, 원본 묶음 내부 목록)
│   │   ├── filters/      #   검색 필터 입력
│   │   ├── map/          #   지도(배경지도, footprint, 영역 그리기, 거리·면적 측정)
│   │   └── admin/        #   영상 관리 표, 추가·수정·삭제
│   ├── collect/          # 메타데이터 수집 대상과 실행 이력
│   └── archive/          # 파일 아카이빙 요청, 진행 현황, 실패 목록, 재시도
└── shared/               # 기능과 무관한 공용 코드
    ├── api/              #   API 클라이언트(apiGet, ApiError)
    ├── components/       #   공용 컴포넌트(상세 팝업, 폼 칸, 표 칸 등)
    │   └── ui/           #   shadcn이 생성한 컴포넌트
    └── utils/
```

기능 폴더마다 같은 이름의 파일을 둔다.

| 파일 | 역할 |
| --- | --- |
| `api.ts` | API 호출 |
| `queries.ts` | TanStack Query 훅 |
| `schemas.ts` | zod 스키마 (응답 검증 + 타입의 원본) |
| `types.ts` | 스키마에서 뽑은 타입 |
| `*Text.ts` | 화면 표시 문자열(테스트 대상) |

### 명령

| 명령 | 설명 |
| --- | --- |
| `npm run dev` | 개발 서버 (http://localhost:3000) |
| `npm run build` | 운영 빌드 (`output: "standalone"`) |
| `npm test` | Vitest 단위 테스트 (`npx vitest`: 저장 시 재실행) |
| `npm run lint` / `lint:fix` | ESLint 검사 / 자동 수정 |
| `npm run format` / `format:check` | Prettier 적용 / 검사 |

커밋 전: `format` → `npx tsc --noEmit` → `lint:fix` → `format` → `build` → `test`

### 규칙

- 테스트는 대상 파일 옆에 `*.test.ts`로 둔다.
- 의존성은 정확한 버전으로 추가한다: `npm install -E <패키지>` (개발용은 `-D -E`).
- shadcn 컴포넌트: `npx shadcn@4.21.5 add <이름>` → `src/shared/components/ui`에 생성된다. 생성된 파일의 `cn` import는 `import { cn } from "cn";`으로 바꾼다.
- 색은 `globals.css`의 토큰(`bg-background`, `text-muted-foreground` 등)만 쓰고 고정색·`dark:` 클래스는 쓰지 않는다. 다크 모드는 OS 설정을 따른다.
- 보안 헤더와 CSP는 `next.config.ts`에 있다. 외부 출처(지도 타일 등)를 불러오려면 CSP에 추가해야 한다.

## DB 마이그레이션

Flyway. `backend/src/main/resources/db/migration`(스키마), `db/seed`(초기 데이터)에 `V{n}__설명.sql`로 추가한다.

## CI

- `backend-ci`: Spotless, Flyway 마이그레이션 검증, 빌드/테스트
- `frontend-ci`: ESLint, Prettier, 타입 체크, Vitest, 빌드, Docker 이미지 빌드
