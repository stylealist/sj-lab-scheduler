# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 프로젝트 개요

Spring Boot 3.3.2 기반 REST + 스케줄러 서비스. 공공데이터포털, 국가교통정보센터(ITS), 안전지도(Safemap) 등 외부 공공 API에서 데이터를 수집해 PostgreSQL/PostGIS DB에 적재하는 배치성 백엔드다. Eureka에 등록되는 MSA 구성원 중 하나(`sj-lab-scheduler`)이며, 자체 화면 없이 스케줄러 + 관리용 REST 엔드포인트만 제공한다.

## 빌드 및 실행

- 빌드: `./mvnw.cmd clean package` (Windows) / `./mvnw clean package`
- 로컬 실행: `./mvnw.cmd spring-boot:run` 또는 `java -jar target/sj-lab-scheduler.jar`
- 전체 테스트: `./mvnw.cmd test`
- 단일 테스트 클래스: `./mvnw.cmd test -Dtest=NewFirstServiceApplicationTests`
- Docker 이미지: `docker build -t sj-lab-scheduler .` (Dockerfile은 `target/sj-lab-scheduler.jar`를 그대로 복사하므로 반드시 먼저 `package`로 jar를 만들어야 함)
- `server.port: 0`(랜덤 포트) + `context-path: /scheduler` 조합으로 기동되며, Eureka(`http://localhost:8761/eureka`)가 없으면 등록 실패 로그만 나고 앱 자체는 정상 기동됨
- `local` 프로파일(`application-local.yml`)은 Eureka 설정과 Swagger UI 프록시 경로(`/scheduler/v3/api-docs`)만 오버라이드함

## 아키텍처

계층 흐름은 `Controller(@RestController + @Scheduled) → Service/ServiceImpl → Mapper(MyBatis interface) → mapper/*.xml(SQL)` 이다. DTO는 Lombok `@Builder`/`@Data` 조합을 쓴다. 다만 이 프로젝트는 controller-heavy 구조로, 외부 API 호출·XML/JSON 파싱·페이징 수집 로직까지 컨트롤러(예: `ApisDataSchedulerController`)에 들어 있고, Service는 주로 `Map → DTO` 변환과 배치 insert만 담당한다.

도메인은 3개 컨트롤러/매퍼 세트로 나뉜다:
- **Apis** (`ApisDataSchedulerController`/`ApisDataService`/`ApisDataMapper`): 공공데이터포털 — 버스노선, 약국, 병원, 아파트 매매·전월세, 공공기관 시설정보
- **Its** (`ItsDataSchedulerController`/`ItsDataService`/`ItsDataMapper`): 국가교통정보센터 — CCTV
- **Safemap** (`SafemapSchedulerController`/`SafemapService`/`SafemapMapper`): 생활안전지도 — 편의점, 관공서

### 새 수집 스케줄러를 추가할 때 반드시 따라야 하는 반복 패턴

새 배치를 추가하기 전에 `ApisDataSchedulerController.fcltList()` (가장 최근/깔끔한 예시)와 `ApisDataServiceImpl.insertFcltInfo()`를 먼저 참고할 것.

1. `@Scheduled(cron = "...")`와 동일 경로의 `@RequestMapping`을 함께 붙여, 수동 트리거도 가능하게 이중 노출한다.
2. 외부 호출은 `HttpURLConnection`을 직접 사용한다. XML 응답은 `DataConverter.xmlToList(StringBuilder)`로, JSON 응답은 컨트롤러별 private 파서 메서드로 `Map<String,Object>`/`List<Map<String,Object>>`로 변환한다.
3. `totalCount`/`numOfRows`(또는 `perPage`)로 페이지 수를 계산해 반복 수집한다. 페이지당 1,000~10,000건, 각 API의 상한을 넘기지 않도록 주의.
4. `Map → DTO` 변환 시 `DataTypeUtil`의 `first/any`(키 대소문자·명명규칙 차이 흡수), `s/i/l/d/decimal/toInt/toLong/toDouble/toStr`(안전한 타입 변환, 실패 시 null)을 사용한다. 신규 필드 매핑도 이 유틸을 그대로 재사용할 것.
5. Service에서 500~5,000건 단위로 `chunk` 분할 후 Mapper를 호출한다(PostgreSQL 바인드 파라미터 상한 및 메모리 보호 목적).
6. Mapper XML은 `INSERT ... ON CONFLICT (pk컬럼) DO NOTHING RETURNING pk컬럼` 패턴으로 중복 삽입을 막고, 반환된 리스트의 `size()`로 실제 삽입 건수를 센다(이 경우 Mapper 인터페이스 리턴 타입은 `List<String>`). 단순 삽입 건수만 필요하면 `int` 리턴 + `RETURNING` 없이 처리해도 된다(`insertFcltInfo` 참고).
7. 좌표 저장 도메인(`bus_stop_info` 등)은 `ST_MakePoint(lon, lat)` → `ST_Transform(4326, 3857)`로 좌표계를 변환해 저장한다.
8. 적재 후 지도 조회용 뷰(`map.v_xxx`, `map.v_xxx_geojson`)를 쓰는 도메인은 insert 직후 `CREATE OR REPLACE VIEW ...`를 실행하는 매퍼 메서드(`createFcltInfoView`, `insertApisBusStopInfoGeoJson` 등)를 이어서 호출한다.
9. 자체 중복 제거가 필요하면 `DataTypeUtil.dedupeBy(list, keyExtractor)`를 사용한다(API 응답 자체에 중복 PK가 섞여 오는 경우 대비).

### DB 스키마

- `map.*`: 버스노선/정류장, 편의점, 관공서, 공공시설 등 지리정보(PostGIS 좌표 포함)
- `estate.*`: 아파트 매매(`apt_trade`)/전월세(`apt_rent`) 실거래가 — **2026-10-06에 `ai.apt_trades`/`apt_rents`에서 이전**.
  `ai` 스키마는 앞으로 AI/RAG 관련 표만 둔다. 생성 스크립트는 `sj-lab/db/estate/estate_apt.sql`(담당자 실행).
  두 표에는 자연키 유니크 인덱스(`NULLS NOT DISTINCT`)가 있고 매퍼가 `ON CONFLICT DO NOTHING`이므로
  **같은 달을 다시 받아도 중복이 쌓이지 않는다** — 이게 백필의 전제다.

## 아파트 단지 좌표(지오코딩) — 2026-10-14 추가

실거래 API 는 좌표를 주지 않아 지도용 좌표를 따로 받는다. 대상은 거래가 아니라 **단지 4.5만 개**다
(`apt_seq` 로 거래에 붙는다). `EstateGeocodeService` + `EstateGeocodeController` 가 담당한다.

- 표는 `estate.apt_complex`(생성 스크립트 `sj-lab/db/estate/estate_apt_complex.sql`, 담당자 실행).
- 키는 `apikey.juso`(행안부 좌표제공, 필수)·`apikey.vworld`(보조). **환경변수로만** 주입한다.
- **cron 에 넣지 않았다** — 한 번 받으면 끝나고 하루 한도가 있어 사람이 나눠 돌린다.
  드라이버는 `sj-lab/scripts/estate-geocode.ps1`, 절차는 `sj-lab/docs/estate-geocode-workflow.md`.
- **좌표계가 API 마다 다르다**(행안부 5179 · VWorld 4326). 매퍼가 `srid` 를 받아 PostGIS 가 변환한다 —
  그대로 넣으면 엉뚱한 곳에 찍힌다.
- **한도(429·본문 오류)를 빈 결과로 넘기지 말 것.** 그 자리에서 멈추고 `quotaExceeded` 로 알린다 —
  건너뛰면 그만큼 좌표가 빈다(실거래에서 광주·전남이 그렇게 비었다).
- 실패 사유는 **종류 이름만** 저장한다(키·요청 본문을 DB·로그에 남기지 말 것).

### 단지 영역(테두리) — 2026-10-21 "대지(필지)" 로 바꿈

`GET /scheduler/estate/complex/boundary?limit=&sggCd=&mode=` 가 단지 영역을 채운다.

- **`mode=site`(기본)는 지적도 필지를 영역으로 쓴다.** 건물을 씨앗으로 주변 필지를 받아
  (연속지적도 `LP_PA_CBND_BUBUN`, `geomFilter=BOX(건물 외곽 + 40m)`), **그 건물이 실제로 올라 있는
  필지만** PostGIS 가 골라 합친다(`updateComplexSite`). 저장 출처는 `VWORLD_LOT`.
- **왜 건물(`mode=bldg`)로는 안 되나**: 건물은 **그 지번(PNU)에 선 동들만** 잡혀, 여러 지번에 걸친
  단지는 영역이 실제의 몇 분의 일이 된다. 2026-10-21 실측 — 파크리오 건물 2동 10,248㎡(실제 대지
  23만㎡대), 은마 건물 43,175㎡ vs 그 필지 **237,933㎡**(실제 약 23.4만㎡로 일치).
- 그래서 `mode=site` 는 **이미 받은 테두리도 다시 고른다**(`boundary_source <> 'VWORLD_LOT'`).
  건물로 받아 둔 44,039건을 덮어쓰는 것이 이 모드의 목적이다.
- 필지를 못 받거나 고를 것이 없으면 **종전 건물 외곽 경로로 내려간다**(영역이 없는 것보다 낫다).
  응답의 `site` 가 그중 대지로 받은 수다 — `ok` 와 벌어지면 필지로 못 받은 단지가 많은 것이다.
- **핀(geom)은 이 작업이 건드리지 않는다.** 좌표는 이미 96.7% 가 들어와 있어, 영역 작업이 좌표
  품질을 망가뜨릴 수 없게 분리했다(건물 경로는 종전처럼 핀도 옮긴다).
- **새 아파트가 생기면 `sync` 를 먼저 돌릴 것**(2026-10-22). 재건축이 끝나면 실거래에 **새 단지가
  새 `apt_seq`(새 지번)로** 나타나는데, 단지 목록을 다시 동기화하지 않으면 지도에는 **옛 단지만**
  남아 "옛 아파트 이름 + 새 건물 영역"으로 보인다(안양역푸르지오더샵이 그랬다 — 동기화하니 단지
  35개가 새로 들어왔다). 순서는 **`/estate/complex/sync` → `/estate/complex/geocode` →
  `/estate/complex/boundary?mode=site`** 다.
- **옛 단지와 새 단지가 같은 자리에 있을 때 "최신 것"이 보이게 하는 몫은 조회 쪽이다** —
  `sj-lab-estate` 의 핀 조회가 **최근 5년 거래가 있는 단지만** 올린다. 수집기는 둘 다 그대로 받되
  (옛 단지의 과거 거래도 자료다), 영역은 **지금 서 있는 건물**을 기준으로 받으므로 옛 단지에도
  새 건물 윤곽이 들어갈 수 있음을 염두에 둘 것.
- 비용 실측(2026-10-21): 필지 BOX 호출 1건이 16~166KB · 0.2~0.8초. 단지당 호출은 건물 1 + 필지 1 이다.
- **비어 있을 수 있는 파라미터를 SQL 안에서 NULL 비교하지 말 것.** `WHERE (#{aptSeq} IS NOT NULL ...)`
  처럼 쓰면 값이 없을 때 PostgreSQL 이 타입을 몰라 **500** 이 나고, 그 엔드포인트를 쓰는 수집이
  통째로 멈춘다(2026-10-23 서울·경기 재수집이 30분간 3건만 처리됐다). 조건 자체를 MyBatis 의
  `<if>` 로 넣고 빼야 한다.
- **규칙을 고친 뒤에는 `aptSeq` 로 한 단지만 받아 눈으로 먼저 확인할 것**
  (`/estate/complex/boundary?limit=1&sggCd=11680&aptSeq=11680-218&mode=site`). 전국을 돌린 뒤에
  잘못을 발견하면 몇 시간을 버린다.
- **필지 응답은 한 피처 안에서 `geometry` 가 `properties.pnu` 보다 먼저 온다**(실측). 파서가 그 순서를
  전제로 짝을 맞추므로, VWorld 응답 순서가 바뀌면 `pickParcels` 를 함께 고칠 것.

## 참고: 인증키·URL 인코딩 주의사항

- 외부 연동 키(`apikey.safe`/`apikey.apis`/`apikey.its`)는 `application.yml`에 값이 박혀 있고 `@Value`로 주입해서 쓴다.
- `apikey.apis` 값은 **이미 URL 인코딩된 형태**로 저장돼 있다. 한 번 더 인코딩하면 `%`가 `%25`로 깨져
  공공데이터포털이 **403**을 돌려준다.
- **이 문서가 경고했던 그대로 실제 사고가 났다(2026-10-06 발견).** `pharmacy`·`hospital`·`aptTrades`·`aptRents`가
  키를 무조건 `URLEncoder.encode` 해서 **2025-12부터 수집이 전부 멈춰 있었다**(기인코딩 분기가 있던
  `busRouteInfo`만 살아남아 "아파트만 멈춘 것"처럼 보였다).
- **고친 뒤 규칙: 키 인코딩은 `ApisDataSchedulerController.serviceKeyParam()` 하나만 쓴다.**
  다른 곳에서 `URLEncoder.encode(apisServiceKey, ...)`를 새로 호출하지 말 것.
- `DataConverter.xmlToList()`도 같은 작업에서 고쳤다. 함께 지킬 것.
  - **연결 10초·읽기 30초 타임아웃**을 뺀 채로 두지 말 것 — 없었을 때 호출 제한에 걸린 뒤 응답이 끊기면
    스레드가 **영구히 대기**해 수집이 40분간 멎었다.
  - **429·5xx는 2→8→18→32초 백오프로 최대 4회 재시도**한다. 빈 결과로 넘기면 호출한 쪽이
    "그 달에 데이터가 없다"로 받아들여 그 구간을 **조용히 건너뛴다**.
  - 로그에 주소를 남길 때 `serviceKey=***`로 가린다(전에는 평문으로 찍혔다).

## 참고: 도메인별 스케줄 시각(cron)

| 도메인 | 메서드 | cron | 비고 |
|---|---|---|---|
| 버스노선 | `ApisDataSchedulerController.busRouteInfo` | 매일 00:40 | |
| 편의점 | `SafemapSchedulerController.convenienceStore` | 매일 00:20 | |
| 약국 | `ApisDataSchedulerController.pharmacy` | 매일 01:20 | |
| 병원 | `ApisDataSchedulerController.hospital` | 매일 01:40 | |
| 관공서 | `SafemapSchedulerController.governmentOffice` | 매일 02:00 | |
| CCTV | `ItsDataSchedulerController.cctvInfo` | 매일 06:00 | **서버 기동 시에도 1회 자동 실행**(`config/CctvStartupRunner`, `ApplicationReadyEvent`) — CCTV 스트리밍 URL이 주기적으로 갱신돼야 재생되므로, 다음 06:00까지 기다리지 않게 함 |
| 아파트 매매 | `ApisDataSchedulerController.aptTrades` | 매일 06:00 | 이번 달+저번 달 재조회. 백필은 `/apis/housing/aptTrades?from=202601&to=202603` |
| 오피스텔 매매 | `ApisDataSchedulerController.offiTrades` | **매일 06:30** | 이번 달+저번 달 재조회. `estate.offi_trade`. 백필은 `/apis/housing/offiTrades?from=&to=` (2026-12-18 추가) |
| 아파트 전월세 | `ApisDataSchedulerController.aptRents` | 매일 07:00 | 이번 달+저번 달 재조회. 백필은 `/apis/housing/aptRents?from=&to=` |
| 오피스텔 전월세 | `ApisDataSchedulerController.offiRents` | **매일 07:30** | 이번 달+저번 달 재조회. `estate.offi_rent`. 백필은 `/apis/housing/offiRents?from=&to=` (2026-12-18 추가) |
| 공공기관 시설정보 | `ApisDataSchedulerController.fcltList` | 수동(`/apis/fclt/list`), cron 주석 처리됨 | 08:00 예정이었으나 현재 비활성 |
| 도시공원 | `ApisDataSchedulerController.parkList` | **매일 04:40** | 부동산 지도의 숲세권 레이어와 단지 "주변 환경" 이 읽는다(`map.park`). 학교와 같은 틀이고 한 시간 떨어뜨렸다 |
| 어린이집 | `ApisDataSchedulerController.daycareList` | **매일 03:10** | 부동산 지도의 보육 레이어와 단지 "주변 환경" 이 읽는다(`map.daycare`). 학교·공원과 같은 틀이고 **정원·현원**이 함께 온다 |
| 도서관 | `ApisDataSchedulerController.libraryList` | **매일 05:10** | 부동산 지도의 교육 묶음이 읽는다(`map.library`). 장서 수·좌석 수가 함께 온다 |
| 전통시장 | `ApisDataSchedulerController.marketList` | **매일 05:40** | 부동산 지도의 생활·편의 묶음이 읽는다(`map.market`). 대형마트는 전국 공개 데이터가 없어 이쪽을 쓴다 |
| 학교(초·중·고) | `ApisDataSchedulerController.schoolList` | **매일 03:40** | 부동산 지도의 학군 레이어가 읽는다(`map.school`). 원천에 "달라진 것만" 받는 조건이 없어 날마다 전부 받아 덮어쓰고, 넣을 때 **새로 생긴 곳과 원래 있던 곳을 갈라 센다**(로그의 "새로 들어온 곳") |
| 공동주택 단지 기본 정보(K-apt) | `EstateKaptController.weekly` | **매주 일요일 02:30** | 새 단지만 이어 받는다(목록 → 기본 · 상세 3,000곳까지 → 맞추기). 처음 채우기는 수동(아래 절). `estate.apt_kapt` (2026-12-28 추가) |
| 버스정류장 위치 | (주석 처리됨) | - | 공공데이터포털 스펙 변경으로 엑셀 다운로드 방식 전환 필요 |

새 스케줄을 추가/변경할 때는 다른 작업과 겹치지 않는 시간대인지 이 표를 기준으로 확인하고, 표도 함께 갱신할 것.

### 학교(초·중·고) 수집 — 2026-12-09 추가

`GET /scheduler/apis/school/list` · 원천은 공공데이터포털 **전국초중등학교위치표준데이터**
(한국교육시설안전원, 데이터 번호 15021148). 위도·경도가 함께 오므로 **지오코딩이 필요 없다**
(아파트 단지와 다르다). 적재 대상은 `map.school`(스크립트 `sj-lab/db/map/map_school.sql`, 담당자 실행).

- **쓰기 전에 두 가지가 필요하다**: ① 표 생성 스크립트 실행 ② 공공데이터포털에서 이 데이터에
  **활용신청**(키마다 서비스별로 따로 걸린다 — 신청 전에는 `SERVICE_KEY_IS_NOT_REGISTERED_ERROR`).
  둘 다 **사람이 하는 일**이고, 안 돼 있으면 수집이 0건으로 끝난다.
- **항목 이름은 포털 명세에서 확인한 값이다**(2026-12-09, 요청주소 화면). 뜻과 이름이 어긋나는
  것이 많아 **짐작하지 말 것**:

  | 뜻 | 실제 이름 | 뜻 | 실제 이름 |
  |---|---|---|---|
  | 학교급구분 | `schoolSe` | 시도교육청명 | `cddcNm` |
  | 설립형태 | `fondType` | 교육지원청명 | `edcSportNm` |
  | 본교분교구분 | `bnhhSe` | 설립일자 | `fondDate` |
  | 운영상태 | `operSttus` | 데이터기준일자 | `referenceDate` |

  그래도 `first(m, "진짜이름", "대비이름", …)` 로 받고 **첫 페이지의 항목 이름을 로그에 한 번
  찍는다**(`학교 응답 항목 이름: [...]`). 개편 때 이름이 바뀌면 **값만 조용히 비어** 들어오므로
  첫 수집 때 이 로그를 꼭 볼 것 — 다르면 `mapToSchoolInfoDtos` 의 후보에 더하면 된다.
- **한 페이지 최대 1,000건**(명세값), 개발계정 하루 **10,000회**. 날마다 전부 받아도 13회라
  한도에 한참 못 미친다.
- **응답 한 건을 `raw`(jsonb)에 통째로 담는다.** 항목이 늘어도 다시 받지 않고 칸을 늘릴 수 있다.
- **`ON CONFLICT DO UPDATE` 다**(다른 수집은 DO NOTHING). 좌표·주소·운영상태가 바뀌기 때문이고,
  받은 값이 비면 `coalesce` 로 **기존 값을 지킨다**(원천이 잠깐 빈 값을 줘도 지워지지 않게).
  - **`RETURNING case when xmax = 0 ...` 로 신규/갱신을 가른다.** 날마다 같은 1만 2천 건을 받아
    덮어쓰므로 **적재 건수는 매일 같아 아무것도 알려 주지 않는다** — `xmax = 0` 이면 이번에 새로
    넣은 행이다. 서비스가 돌려주는 값도 **"오늘 새로 생긴 학교 수"** 다.
- **주소는 설정값이다**(`school.api.base-url`, 환경변수 `SCHOOL_API_BASE_URL`). 표준데이터는 같은
  계열이라도 주소 끝이 데이터마다 다르고(`..._elesch_atndskl_zn_api` 처럼) 개편 때 바뀐다 —
  **포털 활용신청 상세의 "요청주소" 를 그대로 넣으면** 코드를 고쳐 다시 빌드할 일이 없다.
- **실패하면 서버가 보낸 사유를 로그에 남긴다**(HTTP 상태 + 본문 앞 200자). 미신청 · 키 오류 ·
  한도 초과가 모두 다른 메시지인데 예외 이름만 찍으면 "왜 0건인지" 를 못 찾는다.
  **주소·키는 절대 찍지 않는다**(이 저장소는 public).
- **뷰(`map.v_*_geojson`)를 만들지 않는다.** 부동산 지도가 표를 직접 읽는다(WFS 레이어가 아니다).
  지도 서비스에서도 쓰게 되면 그때 뷰를 더한다.

### 도시공원 수집 — 2026-12-10 추가

`GET /scheduler/apis/park/list` · 원천은 공공데이터포털 **전국도시공원정보표준데이터**
(지자체 제공 · 국토교통부 소관, 데이터 번호 15012890). 학교와 **같은 틀**이다 — 위도·경도가
함께 와 지오코딩이 필요 없고, 적재 대상은 `map.park`(스크립트 `sj-lab/db/map/map_park.sql`,
담당자 실행). 쓰려면 **표 생성 + 활용신청** 두 가지가 먼저다(학교와 같다).

- **명세와 실제 응답의 항목 이름이 다르다**(2026-12-10 첫 호출에서 확인). 포털 명세의
  "출력결과" 표에는 **대문자 스네이크**(`PARK_NM`)로 적혀 있는데 **실제 JSON 은 카멜**이다.
  명세만 믿고 한 이름으로 못 박았으면 **모든 칸이 조용히 비어** 들어왔을 것이다 —
  `first(m, "PARK_NM", "parkNm")` 처럼 **두 꼴을 함께** 넣어 둔 것이 살렸다.

  | 뜻 | 실제 응답 | 명세 표기 | 뜻 | 실제 응답 | 명세 표기 |
  |---|---|---|---|---|---|
  | 관리번호 | `manageNo` | `MANAGE_NO` | 공원면적(㎡) | `parkAr` | `PARK_AR` |
  | 공원명 | `parkNm` | `PARK_NM` | 유희시설(놀이터) | `amsmtFclty` | `AMSMT_FCLTY` |
  | 공원구분 | `parkSe` | `PARK_SE` | 운동시설 | `mvmFclty` | `MVM_FCLTY` |
  | 지정고시일 | `appnNtfcDate` | `APPN_NTFC_DATE` | 관리기관명 | `institutionNm` | `INSTITUTION_NM` |
  | 제공기관명 | `insttNm` | `instt_nm` | 데이터기준일자 | `referenceDate` | `REFERENCE_DATE` |

  실제 응답 항목 19개: `manageNo` · `parkNm` · `parkSe` · `rdnmadr` · `lnmadr` · `latitude` ·
  `longitude` · `parkAr` · `mvmFclty` · `amsmtFclty` · `cnvnncFclty` · `cltrFclty` ·
  `etcFclty` · `appnNtfcDate` · `institutionNm` · `phoneNumber` · `referenceDate` ·
  `insttCode` · `insttNm`. **전국 18,558곳**(2026-12-10 `totalCount`).

- **관리번호가 비어 오는 행이 있다.** 버리면 그만큼 공원이 지도에서 빠지므로 수집기가
  **제공기관·이름·좌표로 대신 만든 키**(`X-...`)를 넣는다(`parkKeyOf`).
- **보유시설은 쪼개지 않고 글 그대로 담는다**(`놀이터+그네+시소…`). 지자체마다 적는 말이
  달라 코드로 가를 수 없다. 대신 **화면에 보낼 때 60자에서 자른다**(부동산 쪽 SQL).
- **한 묶음은 300건**이다(학교는 500). 시설 글이 길어 바인드 파라미터가 더 무겁다.
- 키 고르기·응답 파싱·실패 로그는 **학교와 같은 메서드를 함께 쓴다**
  (`pickStandardDataKey` · `standardDataToList` · `digStandardItems`, 2026-12-10 에 학교
  전용이던 것을 이름만 바꿔 공용으로 돌렸다). 로그에는 `label`("학교"/"공원")이 함께 찍힌다.

### 어린이집 · 도서관 · 전통시장 수집 — 2026-12-10 추가

`GET /scheduler/apis/daycare/list` · `/apis/library/list` · `/apis/market/list`.
원천은 모두 공공데이터포털 **표준데이터**이고 **위도·경도가 함께 와** 지오코딩이 필요 없다
(학교·공원과 같다). 적재 대상은 `map.daycare` · `map.library` · `map.market`
(스크립트 `sj-lab/db/map/map_daycare.sql` · `map_library.sql` · `map_market.sql`,
**2026-12-14 실행 완료**). **첫 수집 완료 — 도서관 3,458곳 · 전통시장 1,382곳**(2026-12-14),
어린이집만 0건(아래).

| 데이터 | 원천 주소 | 포털 번호 |
|---|---|---|
| 전국어린이집표준데이터 | `tn_pubr_public_child_house_api` | 15013108 |
| 전국도서관표준데이터 | `tn_pubr_public_lbrry_api` | 15013109 |
| 전국전통시장표준데이터 | `tn_pubr_public_trdit_mrkt_api` | 15012894 |

- **페이지 반복을 한 곳으로 모았다**(`collectStandardData`). 종류가 다섯이 되자 같은 반복문이
  다섯 벌 복사될 참이었다 — 학교·공원도 이 메서드를 쓰도록 바꿨다(동작은 그대로).
- **어린이집은 항목의 영문 이름을 포털이 공개하지 않는다**(한글 이름만 적혀 있고 활용신청
  전에는 한 건도 못 불러 본다). 그래서 후보 이름을 **세 꼴**(대문자 스네이크 `CRNAME` ·
  소문자 `crname` · 카멜 `crName`)로 늘어놓고, **한 건도 못 읽으면 실제 항목 이름을 ERROR 로
  찍는다**(`warnIfNothingMapped`). 공원에서 겪은 "값만 조용히 비는" 일을 막는 장치다 —
  **첫 수집 로그를 반드시 확인할 것.**
- **도서관 명세에 오타가 있다** — 평일 닫는 시각이 `WEEKDAY_OPER_COLSE_HHMM`(CLOSE 가 아니다).
  바로잡힐 수도 있어 두 꼴을 함께 후보로 둔다.
- **기본키는 "이름@좌표"** 다(`spotKeyOf`). 세 원천 모두 **고유번호를 주지 않는다.** 공원과
  **반대로 이름을 넣는다** — 공원은 관리번호가 있어 이름을 빼는 쪽이 맞았지만, 번호가 없으면
  이름을 빼는 순간 열쇠가 좌표뿐이 되어 한 건물에 두 시설이 있을 때 한쪽이 사라진다.
  좌표는 공원과 같이 **소수 넷째 자리(약 11m)**로 반올림한다.
- 활용신청은 **계정·서비스마다 따로** 걸린다 — 세 가지를 모두 신청해야 한다(안 하면 403 →
  수집 0건). **도서관·전통시장은 2026-12-14 에 신청이 끝나 예비 키(2번)로 받는다** — 주 키는
  여전히 403 이라 `pickStandardDataKey` 가 자동으로 2번을 고른다(학교·공원과 같다).
- **첫 응답으로 항목 이름을 확인했다**(2026-12-14) — 세 꼴 후보를 둔 보람 없이 **명세와 같았고**
  도서관의 `weekdayOperColseHhmm`(**COLSE** 오타)도 실제로 그대로 왔다. 빈 칸은 없었다.
- **받은 수와 적재 수가 다르다** — 도서관 3,627 → 3,458(좌표 없는 곳 107 · 이름@좌표 중복 62),
  전통시장 1,403 → 1,382(좌표 없는 곳 21). **좌표가 없으면 지도에 찍을 수 없어 거른다**(정상).
  - **활용신청 단추는 포털 페이지 아래 "오픈 API 정보" 칸, 요청주소 줄 오른쪽 끝**에 있다
    (2026-12-14 확인 — 새 디자인에서 맨 위에는 "관심목록에 추가 · 바로가기" 만 남았다).
    **로그인해야 보인다.**
- **어린이집은 이 주소로 못 받는다**(2026-12-14 확인, 2026-12-10 판단 정정).
  `tn_pubr_public_child_house_api` 는 두 키 모두 403 인데, **표준데이터(15013108)도 대안으로 본
  "한국사회보장정보원_어린이집별 기본정보 조회"(15101154)도 API 유형이 `LINK`** 다 — 포털이
  API 를 주지 않고 제공처로 넘기므로 활용신청 단추 자체가 없다(대신 "바로가기").
  - 받으려면 **어린이집정보공개포털의 인증키**가 필요하다. 그 API 는 살아 있다(실측
    `api.childcare.go.kr/mediate/rest/cpmsapi030/cpmsapi030/request?key=...&arcode=...`
    → 키 없이 부르면 `INFO-100 인증키가 유효하지 않습니다`).
  - **그때는 `collectStandardData` 를 쓸 수 없다** — 응답이 XML 이고 `arcode`(지역 코드)를
    돌며 받는 꼴이라 틀이 다르다. 항목 이름도 글로 공개돼 있지 않으니 **키를 받은 뒤 첫 응답을
    보고 확정**할 것(지금 매퍼의 `LA`·`LO` 후보가 그 API 의 위도·경도 이름으로 알려진 값이다).
  - 지금 코드는 그대로 두었다 — 불러도 **403 사유가 로그에 남고 0건으로 끝난다**(조용히 빈 값이
    들어가지 않는다).

### 공동주택 단지 기본 정보(K-apt) — 2026-12-28 추가

실거래 자료에 없는 **세대수 · 동수 · 주차 · 난방 · 시공사**를 국토교통부 두 API 에서 받아
`estate.apt_kapt`(스크립트 `sj-lab/db/estate/estate_apt_kapt.sql`, 담당자 실행)에 담고 실거래 단지
(`apt_seq`)에 맞춰 붙인다. `EstateKaptService` · `EstateKaptController` · `EstateKaptMapper` ·
`mapper/EstateKaptApi.xml` · 맞추기 규칙 `util/KaptMatcher`(DB 없이 시험 `KaptMatcherTest`).

| 단계 | 경로 | 원천 |
|---|---|---|
| 단지 목록 | `GET /scheduler/estate/kapt/list` | `AptListService4/getTotalAptList4`(포털 15057332), 1천 건씩 |
| 기본 정보 | `GET /scheduler/estate/kapt/basis?limit=&sggCd=` | `AptBasisInfoServiceV6/getAphusBassInfoV6`(포털 15058453) |
| 상세 정보 | `GET /scheduler/estate/kapt/detail?limit=&sggCd=` | `AptBasisInfoServiceV6/getAphusDtlInfoV6` |
| 맞추기 | `GET /scheduler/estate/kapt/match?sggCd=&all=` | 키 필요 없음 |
| 진행 | `GET /scheduler/estate/kapt/stats` | |

- **판 번호가 바뀐다**(2026-12-28 확인). `AptListService3` · `AptBasisInfoServiceV4` 는 `NO_OPENAPI_SERVICE_ERROR`
  (서비스 없음)였고 지금은 `AptListService4` · `V6` 다. 기능 이름까지 검사하므로 **틀린 기능 이름도 "서비스
  없음"** 이 나온다 — 위 네 이름은 "키 미등록(30)" 으로 답해 이름이 맞는 것을 확인했다. 주소는 설정값
  (`kapt.api.*-url`, 환경변수 `KAPT_LIST_URL` 등)이라 다시 바뀌면 빌드 없이 바꾼다.
- **활용신청이 먼저다**(2026-12-28 신청 뒤 **예비 키(`apis2`)만 통하고 주 키는 아직 코드 30**). 두 서비스를
  **따로** 신청해야 한다. 신청 전에 부르면 그 자리에서 멈추고 응답에 `stopped` · `hint` 가 붙는다.
  **운영 차트는 키 환경변수를 넣지 않아 `apikey.apis` 기본값(주 키) 하나만 쓴다** — 예비 키로만 통하는 동안은
  운영 수집이 `키 고르기` 에서 멈춘다.
- **영문 항목 이름을 포털이 글로 주지 않는다**(한글 이름만, 2026-12-28 실제 응답으로 후보 이름이 모두 맞는 것을 확인 — `EstateKaptServiceParseTest.readsRealBasisAndDetailReply`. 세대수 · 면적별 세대수는 `342.0` 처럼 소수 꼴, 목록의 `items` 는 바로 배열이다). 알려진 이름(`kaptdaCnt` · `kaptDongCnt` ·
  `kaptdPcnt` · `kaptdPcntu` …)을 후보로 두고 대소문자를 가리지 않고 찾는다(`DataTypeUtil.any`). **첫 응답의
  항목 이름을 로그에 한 번 찍고**(`K-apt 기본 정보 응답 항목 이름: [...]`), 세대수 · 주소를 하나도 못 읽으면
  ERROR 로 실제 이름을 찍는다. **첫 수집 로그를 반드시 볼 것** — 다르면 `basisRow` · `detailRow` 후보에 더한다.
  응답 한 건은 `raw_basis` · `raw_detail`(jsonb)에 통째로 남아 다시 받지 않고 칸을 고칠 수 있다.
- **미신청 · 한도(코드 30 · 31 · 22, HTTP 401 · 403 · 429)는 단지를 FAILED 로 적지 않고 멈춘다.** 빈
  응답만 `EMPTY` 다. 다섯 번 넘게 실패한 단지는 다시 집지 않는다(`fetch_tried`).
- **맞추기 순서**: 같은 법정동 + 같은 지번(`JIBUN`) → 같은 지번에 여럿이면 이름이 가장 닮은 것(`JIBUN_NAME`,
  하나도 닮지 않으면 고르지 않는다) → 같은 시군구 도로명 · 건물번호(`ROAD`) → 같은 동 안 이름이 같거나 품는
  것이 하나뿐일 때(`NAME`). 못 맞추면 `NONE`. 이름은 "아파트" · 괄호 · 띄어쓰기를 떼고 **"1단지" 같은 숫자는
  남긴다**. 전월세에만 있는 단지는 읍면동 코드가 없어 읍면동 이름으로 본다.
- **`04 HTTP_ERROR`(포털 관문이 원천에 못 닿음)는 기다렸다 다시 부른다**(2 → 8 → 18초). 2026-12-28 활용신청 직후에는
  같은 단지를 1초 간격으로 10번 불러 8번이 04였다(승인이 관문 서버들에 다 퍼지기 전으로 보인다). 그래도 04 면
  FAILED 로 적고 다음 실행이 다시 집는다(`fetch_tried` 5번까지).
- **한 번에 하나만 돈다**(`running`). 두 배치가 같은 단지를 동시에 받으면 한도만 두 배로 쓴다 — 응답 `BUSY`.
- 하루 한도는 개발계정 기능마다 1만 번 안팎이라 단지 2만 2천여 곳(2026-12-28 목록 `totalCount` 22,442)의 기본 · 상세를 채우는 데 이틀쯤 걸린다.

### 아파트 실거래 백필 (과거 기간 받기)

`from`·`to`(`yyyyMM`)를 주면 그 기간을 받는다. 인자가 없으면 평소(이번 달+지난 달)와 같다.
과거로 거슬러 가며 받는 일은 `sj-lab/scripts/estate-backfill.ps1`이 한다 — 6개월(또는 `-chunkMonths`)씩
내려가며 **"새로 들어간 건수가 12개월 연속 0"이면 멈춘다**. 진행 상황은 `.local-stack/estate-backfill.json`에
남아 중간에 끊겨도 이어서 간다. 진행 보기는 `estate-backfill-watch.ps1`.

- 응답은 `{"dataset","months","monthCount","inserted"}`이며 `inserted`가 **새로 들어간 행 수**다
  (이미 있는 거래는 유니크 인덱스가 걸러 세지 않는다). 멈춤 판단이 이 값에 달려 있으므로 반환을 없애지 말 것.
- **`insertAptTrades`의 "최근 30일만 적재" 필터는 2026-10-06에 제거했다.** 그게 있는 동안에는
  30일보다 오래된 달을 받아 와도 전부 버려져 백필이 **아예 불가능**했다(실측: 2026-05~08 응답은 있는데 적재 0건).
  날짜 중복 검사(`countAptTrades`)도 시군구를 구분하지 않아 한 구가 넣은 날짜를 다른 구가 통째로
  건너뛸 수 있었다. 둘 다 중복 방지 장치였는데 지금은 유니크 인덱스가 그 일을 정확히 한다 — **되살리지 말 것.**

## 참고: 보안/코드 품질상 알려진 이슈

- `application.yml`/`application-local.yml`에 실제 DB 비밀번호와 외부 API 키가 평문으로 커밋되어 git 이력에 남아 있다. 이 파일들을 수정할 때 추가 노출을 만들지 않도록 주의하고, 키/비밀번호 로테이션이나 외부 시크릿 관리로의 이전은 사용자와 상의 없이 임의로 진행하지 말 것.
- `SecurityConfig`는 CSRF만 비활성화하고 `h2-console` 경로만 인증 예외 처리할 뿐, 그 외 엔드포인트에 대한 인증/인가 설정이 없어 사실상 전체 오픈 상태다.
- 예외 처리가 `log.error` 대신 `e.printStackTrace()`로만 끝나는 메서드가 다수 섞여 있다(`DataConverter`의 일부 경로, 각 컨트롤러의 private XML/JSON 파서들). 신규 코드는 `log.error`로 통일할 것.
- 컨트롤러 클래스 전체에 `@Transactional`이 걸려 있는데, 메서드 본문이 분(단위)이 걸릴 수 있는 외부 API 다중 페이지 호출을 포함한다. DB 커넥션을 불필요하게 오래 점유할 수 있으므로, 새 배치를 만들 때는 외부 호출과 DB insert 트랜잭션 범위를 분리하는 것을 고려할 것.

## README 유지 규칙

- **이 저장소에 기능·API·화면·실행 방법·설정(환경변수/시크릿)·배포 방식이 추가되거나 바뀌면, 같은 작업에서 `README.md`도 함께 갱신할 것.** 코드만 고치고 README를 그대로 두지 말 것.
- 갱신 대상 예: 새 엔드포인트·화면·모듈, 빌드/실행 명령 변경, 포트·의존 서비스 변경, 환경변수·Secret 추가, 배포 절차 변경, 해결한 이슈·새로 생긴 한계.
- **README는 면접관·처음 보는 사람이 읽는 문서**다(이 프로젝트는 포트폴리오). 사용자·리뷰어 관점의 설명(무엇을·왜·어떻게 확인하는지)은 README에, 에이전트/내부 작업 규칙은 이 문서(CLAUDE.md)에 둔다.
- 문구가 실제 코드와 어긋나지 않는지 확인하고, 구현되지 않은 기능을 적지 말 것. 한계·미구현 항목은 숨기지 말고 "현재 한계"에 적는다.

## 통합 허브

저장소를 넘나드는 작업(DB → 백엔드 → 디스커버리 → 게이트웨이 → 프론트엔드)의 총괄 기준 저장소는 `C:\developer\workspace\sj-lab`입니다. 시스템 전체 구조·API 계약은 그 저장소의 `docs/system-architecture.md`, 로컬 포트·기동 순서·CORS는 `docs/dev-environment.md`에 있고, MCP(GitHub/DB)와 로컬 비밀값도 그 저장소에서만 관리합니다.