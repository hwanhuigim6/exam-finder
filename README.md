# 틈새시험 — 비는 날에 볼 수 있는 자격시험 찾기

방학이나 휴가처럼 비는 기간을 넣고, 담아 둔 국가자격 시험 중 그 기간에 볼 수 있는 것을 찾는 웹사이트입니다.
웹프로그래밍 기말 프로젝트(JSP + Servlet + MySQL + REST API)입니다. 설계와 진행 상태는 [PLAN.md](PLAN.md)에 있습니다.

지금 되는 것: **비는 기간 추가와 목록** (1단계), **자격증 검색·담기·빼기** (2단계), **시험 일정 받기와 자격증 일정표** (3단계),
**첫 화면 "내 시험"** — 비는 기간과 겹치는 시험을 원서접수가 급한 순서로 보기 (4단계),
**화면 완성** — 비는 기간 고치기·지우기, [예시로 둘러보기], 자격증 일정표의 한 줄 일정표 (5단계),
**시험 찾기** — 달력이나 넣어 둔 비는 기간, 분야, 이름으로 거르면 그 기간에 시험이 있는 자격증만 보기. 인증키가 있으면 서버가 모든 자격증의 일정을 하루 700개씩 나눠 받기 (5-2).

## 필요한 것

- Eclipse IDE for Enterprise Java and Web Developers
- JDK 25
- Apache Tomcat 11
- MySQL 8.0.19 이상과 MySQL Workbench
- 처음 가져올 때 인터넷 (Maven이 라이브러리를 내려받습니다)

공공데이터포털 인증키가 없어도 실행됩니다. 키가 없으면 새 일정을 받지 않고 DB에 저장된 일정만 보여 줍니다.
SQL 파일에 개발한 PC에서 받아 둔 실제 시험 일정이 들어 있어서, 키 없이도 시험 찾기, 내 시험, 자격증 일정표가 보입니다. 화면에는 그 일정을 받은 때가 함께 나옵니다.

## Eclipse에서 실행하기

1. **DB 만들기** — MySQL Workbench에서 File → Open SQL Script → `exam_finder.sql`을 열고 번개 모양 버튼(Execute)을 누릅니다.
   왼쪽 SCHEMAS를 새로고침하면 `exam_finder`와 테이블 `cert`(국가자격 613종목), `goal`, `free_period`, `exam_fetch`, `exam_schedule`, `schedule_watch`가 보입니다.
   `exam_fetch`와 `exam_schedule`에는 받아 둔 시험 일정이 들어갑니다. 여러 번 실행해도 기존 자료는 지워지지 않습니다.
2. **프로젝트 가져오기** — Eclipse에서 File → Import → General → Existing Projects into Workspace → Next.
   - 제출한 zip이면 압축을 풀지 않아도 됩니다. 아래쪽 **Select archive file** 동그라미를 먼저 누른 뒤, **그 줄의** Browse에서 `exam-finder-eclipse.zip`을 고릅니다.
     (위쪽 Select root directory 줄의 Browse는 폴더만 고르는 창이라 zip 파일이 보이지 않습니다.)
   - 저장소를 내려받았거나 zip을 이미 풀었으면 **Select root directory** 줄의 Browse에서 그 폴더를 고릅니다.

   Finish를 누르면 Project Explorer에 `exam-finder`가 보입니다. 처음에는 Maven 라이브러리를 내려받느라 1–2분 걸립니다.
3. **DB 비밀번호 넣기** — `src/main/resources/app.properties`를 열고 `db.password=` 뒤에 MySQL 비밀번호를 적은 뒤 저장합니다.
   계정이 `root`가 아니면 `db.user=`도 고칩니다.
4. **실행** — 프로젝트를 오른쪽 클릭 → Run As → Run on Server → Tomcat v11.0 Server → Finish.
   이 워크스페이스에 Tomcat을 처음 만드는 것이면 Next에서 **Tomcat installation directory**를 고릅니다.
   `bin`, `conf`, `lib`가 들어 있는 Tomcat 폴더(예: `C:\apache-tomcat-11.0.27`)를 고르고, 그 안의 `bin` 폴더를 고르지 않습니다.
   Console에 Bootstrap을 찾을 수 없다는 오류가 나오면 아래 "실행이 안 될 때"를 봅니다.
   브라우저에서 `http://localhost:8080/exam-finder/`를 열면 첫 화면 "내 시험"이 나오고, 처음에는 할 일 두 가지(자격증 담기, 비는 기간 넣기)를 안내합니다.
   "시험 찾기"의 달력에서 시작하는 날과 끝나는 날을 누르면 그 기간에 시험이 있는 자격증이 나옵니다. 분야와 이름으로 더 좁힐 수 있습니다.
   [담기]를 누르면 그 기간도 "비는 기간"에 저장되고, "내 시험"을 열면 담은 자격증 중 그 기간과 겹치는 시험이 원서접수가 급한 순서로 나옵니다.
   담은 자격증의 이름을 누르면 그 자격증의 올해와 내년 시험 일정이 한 줄 일정표와 목록으로 나옵니다.
5. **예시로 둘러보기** — 자격증도 비는 기간도 없을 때 첫 화면 아래의 [예시로 둘러보기]를 누르면
   한식조리기능사와 정보처리기사를 담고 오늘부터 3개월을 비는 기간으로 넣습니다. 둘러본 뒤 "시험 찾기"와 "비는 기간"에서 빼거나 지울 수 있습니다.
   인증키가 없으면 두 자격증의 일정은 SQL 파일로 넣은 것이 보입니다.

DB 연결에 문제가 있으면 화면 위쪽 빨간 상자에 원인과 고치는 방법이 나옵니다.

### 실행이 안 될 때

- **Console에 "기본 클래스 org.apache.catalina.startup.Bootstrap을(를) 찾거나 로드할 수 없습니다"** (영어로는 `Could not find or load main class org.apache.catalina.startup.Bootstrap`)
  새 워크스페이스에서 Eclipse가 Tomcat 실행 설정에 Tomcat의 시작 파일을 넣지 않은 경우입니다 (Eclipse 2026-09와 Tomcat 11.0.27에서 겪음). 직접 넣으면 됩니다.
  1. 아래쪽 Servers 탭에서 `Tomcat v11.0 Server at localhost`를 두 번 클릭 → 가운데 Overview의 **Open launch configuration**
  2. **Classpath** 탭 → **User Entries**를 누른 뒤 **Add External JARs...** → Tomcat 폴더의 `bin`에서 `bootstrap.jar`와 `tomcat-juli.jar` 두 개를 고름
  3. Apply → OK → 다시 Run on Server
- **`app.properties`의 한글 주석이 깨져 보임** — 프로젝트 설정에 이 파일을 UTF-8로 열도록 적어 두었습니다. 그래도 깨지면 파일을 오른쪽 클릭 → Properties → Text file encoding을 Other: UTF-8로 바꿉니다. 실행에는 영향이 없습니다.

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
`-DbMode Unreachable`을 붙이면 아무것도 듣지 않는 DB 주소로 실행해 DB 연결 실패 화면을 볼 수 있습니다. 내 PC의 MySQL과 자료는 건드리지 않습니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-submit.ps1
```

제출용 `dist\exam-finder-eclipse.zip`과 `dist\exam_finder.sql`을 만듭니다. `app.properties`에 비밀번호나 키가 적혀 있으면 만들지 않고 멈춥니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-cert-sql.ps1
```

국가자격 종목 목록 API에서 종목을 받아 `sql\exam_finder.sql`의 `cert` 데이터 부분을 새로 씁니다. 환경변수 `EXAM_API_KEY`가 필요합니다.
종목이 새로 생겼을 때만 다시 실행하면 됩니다.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-schedule-sql.ps1
```

내 PC의 DB에 받아 둔 시험 일정(받기에 성공한 것만)을 `sql\exam_finder.sql` 맨 아래 일정 데이터 부분에 새로 씁니다. DB는 읽기만 합니다.
DB 주소와 계정은 위 표의 환경변수에서 읽습니다. 서버가 모든 자격증의 일정을 다 받는 데 이틀쯤 걸리므로, 제출 직전에 다시 실행합니다.

```powershell
python scripts\make-report.py
```

`docs\보고서 양식.docx`를 채워 구현보고서 초안 `dist\구현보고서.docx`를 만듭니다. 그림과 실제 응답은 `docs\report\`, 코드는 `src\`, 테스트 수는 `target\surefire-reports\`에서 읽으므로 먼저 `mvn package`를 실행합니다.
Python 3 표준 라이브러리만 씁니다. 노란 【직접 작성】 칸은 직접 채웁니다. 한워드로 열려 있으면 저장하지 못하니 닫고 실행합니다.
표지의 학번·이름·GitHub 주소는 개인정보라 저장소에 넣지 않았습니다. `docs\report\student.local.json`을 아래 모양으로 만들면 채워지고(이 파일은 git이 무시합니다), 없으면 노란 칸으로 남습니다.

```json
{"student": "학번 / 이름", "github": "https://github.com/아이디/저장소"}
```

## REST API

| 요청 | 하는 일 | 성공 |
|---|---|---|
| `GET /api/periods` | 내 비는 기간 목록 | 200 `{"items": [...]}` |
| `POST /api/periods` | 비는 기간 추가. 본문 `{"name": "겨울방학", "startDate": "2027-01-10", "endDate": "2027-02-20"}` | 201, 만든 기간 |
| `GET /api/periods/7` | 내 비는 기간 하나 | 200, 없거나 남의 기간이면 404 |
| `PUT /api/periods/7` | 비는 기간 고치기. 본문은 추가와 같음 | 200, 고친 기간. 같은 날짜의 기간이 이미 있으면 409 |
| `DELETE /api/periods/7` | 비는 기간 지우기 | 204, 없거나 남의 기간이면 404 |
| `GET /api/certs?from=2026-12-21&to=2027-02-28&group=정보통신&q=정보처리` | 시험 찾기. 분야(`group`)와 이름(`q`, 띄어쓰기 무시)으로 거르고, 비는 기간(`from`, `to`)이 있으면 그 기간에 시험이 있는 자격증만. 조건이 없으면 613종목 모두 | 200 `{"count": 2, "period": {...}, "items": [...]}`. 기간을 주면 자격증마다 `exams`와 함께 `closed`(접수 끝난 시험), `missingCount`(일정을 받는 중인 종목 수), `years`, `fetchedFrom`·`fetchedTo`(받은 때)도 줌 |
| `GET /api/goals` | 내가 담은 자격증 목록 | 200 `{"items": [...], "max": 20}` |
| `GET /api/goals/1320` | 담은 자격증 하나 | 200, 담지 않았으면 404 |
| `POST /api/goals` | 담기. 본문 `{"jmCd": "1320"}` (종목코드는 문자열) | 201, 담은 자격증 |
| `DELETE /api/goals/1320` | 빼기 | 204, 담지 않았으면 404 |
| `GET /api/matches` | 비는 기간과 겹치는 시험 (첫 화면과 같은 결과, 원서접수가 급한 순서). 담은 자격증의 해마다 일정 상태(`schedules`)도 함께 줌 | 200 `{"today": "...", "items": [...], "schedules": [...]}` |
| `POST /api/certs/1320/refresh` | 올해와 내년 일정 받기. 받은 지 24시간 안이면 저장된 것을 씀. 본문 `{"retry": true}`([다시 시도])이면 언제 받았든 새로 받음 | 200 `{"jmCd": "1320", "years": [...]}`. 받지 못한 해가 있으면 502, 새로 받아야 하는데 키가 없으면 503 |

오류는 모두 `{"error": {"code": "...", "message": "..."}}` 모양입니다. 자세한 규칙은 PLAN.md 8장에 있습니다.
방문자는 로그인 없이 쿠키(`ef_id`)로 구분합니다.
