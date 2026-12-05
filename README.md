# 틈새시험 — 비는 날에 볼 수 있는 자격시험 찾기

방학이나 휴가처럼 비는 기간을 넣고, 담아 둔 국가자격 시험 중 그 기간에 볼 수 있는 것을 찾는 웹사이트입니다.
웹프로그래밍 기말 프로젝트(JSP + Servlet + MySQL + REST API)입니다. 설계와 진행 상태는 [PLAN.md](PLAN.md)에 있습니다.

지금 되는 것: **비는 기간 추가와 목록** (1단계), **자격증 검색·담기·빼기** (2단계), **시험 일정 받기와 자격증 일정표** (3단계),
**첫 화면 "내 시험"** — 비는 기간과 겹치는 시험을 원서접수가 급한 순서로 보기 (4단계).

## 필요한 것

- Eclipse IDE for Enterprise Java and Web Developers
- JDK 25
- Apache Tomcat 11
- MySQL 8.0.19 이상과 MySQL Workbench
- 처음 가져올 때 인터넷 (Maven이 라이브러리를 내려받습니다)

공공데이터포털 인증키가 없어도 실행됩니다. 키가 없으면 새 일정을 받지 않고 DB에 저장된 일정만 보여 줍니다.
지금은 SQL 파일에 저장된 일정이 없어서, 키 없이 자격증 일정표를 열면 "일정을 받지 못했습니다"와 그 까닭이 나옵니다.

## Eclipse에서 실행하기

1. **DB 만들기** — MySQL Workbench에서 File → Open SQL Script → `exam_finder.sql`을 열고 번개 모양 버튼(Execute)을 누릅니다.
   왼쪽 SCHEMAS를 새로고침하면 `exam_finder`와 테이블 `cert`(국가자격 613종목), `goal`, `free_period`, `exam_fetch`, `exam_schedule`, `schedule_watch`가 보입니다.
   여러 번 실행해도 기존 자료는 지워지지 않습니다.
2. **프로젝트 가져오기** — Eclipse에서 File → Import → General → Existing Projects into Workspace → Next.
   - 제출한 zip이면 압축을 풀지 않아도 됩니다. 아래쪽 **Select archive file** 동그라미를 먼저 누른 뒤, **그 줄의** Browse에서 `exam-finder-eclipse.zip`을 고릅니다.
     (위쪽 Select root directory 줄의 Browse는 폴더만 고르는 창이라 zip 파일이 보이지 않습니다.)
   - 저장소를 내려받았거나 zip을 이미 풀었으면 **Select root directory** 줄의 Browse에서 그 폴더를 고릅니다.

   Finish를 누르면 Project Explorer에 `exam-finder`가 보입니다. 처음에는 Maven 라이브러리를 내려받느라 1–2분 걸립니다.
3. **DB 비밀번호 넣기** — `src/main/resources/app.properties`를 열고 `db.password=` 뒤에 MySQL 비밀번호를 적은 뒤 저장합니다.
   계정이 `root`가 아니면 `db.user=`도 고칩니다.
4. **실행** — 프로젝트를 오른쪽 클릭 → Run As → Run on Server → Tomcat v11.0 Server → Finish.
   브라우저에서 `http://localhost:8080/exam-finder/`를 열면 첫 화면 "내 시험"이 나오고, 처음에는 할 일 두 가지(자격증 담기, 비는 기간 넣기)를 안내합니다.
   "자격증"에서 "정보처리"를 찾아 담고, "비는 기간"에서 기간을 넣은 뒤 "내 시험"을 열면 그 기간과 겹치는 시험이 나옵니다.
   담은 자격증의 이름을 누르면 그 자격증의 올해와 내년 시험 일정이 나옵니다.

DB 연결에 문제가 있으면 화면 위쪽 빨간 상자에 원인과 고치는 방법이 나옵니다.

## 설정

| 환경변수 | `app.properties` 항목 | 뜻 |
|---|---|---|
| `EXAM_DB_URL` | `db.url` | MySQL 주소 (기본값: 내 PC의 `exam_finder`) |
| `EXAM_DB_USER` | `db.user` | MySQL 계정 (기본값: `root`) |
| `EXAM_DB_PASSWORD` | `db.password` | MySQL 비밀번호 (비워서 제출) |
| `EXAM_API_KEY` | `api.key` | 공공데이터포털 인증키 (비워서 제출). 시험 일정을 새로 받을 때와 하루 1번 새 일정 확인에 씀 |

환경변수가 있으면 환경변수를, 없으면 `app.properties`를 씁니다. 비밀번호와 키는 파일에 적어 저장소에 올리지 마세요.

## 명령줄로 만들고 실행하기 (개발용)

Maven과 Tomcat 11이 `C:\apache-tomcat-11.0.27`에 있다고 가정합니다. 비밀번호는 위 표의 환경변수로 넣습니다.

```powershell
mvn package
```

단위 테스트를 실행하고 `target\exam-finder.war`를 만듭니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\dev-tomcat.ps1
```

`http://localhost:8091/exam-finder/`로 실행합니다. 설치된 Tomcat의 설정은 바꾸지 않고 `.dev-tomcat` 폴더를 씁니다. 끝낼 때는 Ctrl+C.
끝에 `-ApiKeyMode None`을 붙이면 인증키 없이(교수님 PC처럼), `-ApiKeyMode Invalid`를 붙이면 일부러 틀린 키로 실행해 받기 실패 화면을 볼 수 있습니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-submit.ps1
```

제출용 `dist\exam-finder-eclipse.zip`과 `dist\exam_finder.sql`을 만듭니다. `app.properties`에 비밀번호나 키가 적혀 있으면 만들지 않고 멈춥니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-cert-sql.ps1
```

국가자격 종목 목록 API에서 종목을 받아 `sql\exam_finder.sql`의 `cert` 데이터 부분을 새로 씁니다. 환경변수 `EXAM_API_KEY`가 필요합니다.
종목이 새로 생겼을 때만 다시 실행하면 됩니다.

## REST API

| 요청 | 하는 일 | 성공 |
|---|---|---|
| `GET /api/periods` | 내 비는 기간 목록 | 200 `{"items": [...]}` |
| `POST /api/periods` | 비는 기간 추가. 본문 `{"name": "겨울방학", "startDate": "2027-01-10", "endDate": "2027-02-20"}` | 201, 만든 기간 |
| `GET /api/certs?q=정보처리` | 자격증 이름 검색 (띄어쓰기 무시, 20개까지) | 200 `{"items": [...], "hasMore": false}` |
| `GET /api/goals` | 내가 담은 자격증 목록 | 200 `{"items": [...], "max": 20}` |
| `GET /api/goals/1320` | 담은 자격증 하나 | 200, 담지 않았으면 404 |
| `POST /api/goals` | 담기. 본문 `{"jmCd": "1320"}` (종목코드는 문자열) | 201, 담은 자격증 |
| `DELETE /api/goals/1320` | 빼기 | 204, 담지 않았으면 404 |
| `GET /api/matches` | 비는 기간과 겹치는 시험 (첫 화면과 같은 결과, 원서접수가 급한 순서). 담은 자격증의 해마다 일정 상태(`schedules`)도 함께 줌 | 200 `{"today": "...", "items": [...], "schedules": [...]}` |
| `POST /api/certs/1320/refresh` | 올해와 내년 일정 받기. 받은 지 24시간 안이면 저장된 것을 씀. 본문 `{"retry": true}`이면 실패 뒤 10분 기다림을 건너뜀 | 200 `{"jmCd": "1320", "years": [...]}`. 받지 못한 해가 있으면 502, 새로 받아야 하는데 키가 없으면 503 |

오류는 모두 `{"error": {"code": "...", "message": "..."}}` 모양입니다. 자세한 규칙은 PLAN.md 8장에 있습니다.
방문자는 로그인 없이 쿠키(`ef_id`)로 구분합니다.
