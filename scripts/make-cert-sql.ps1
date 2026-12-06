<#
  자격증 목록(cert 데이터)을 다시 만드는 개발용 스크립트. (제출물이 아니다. 앱은 이 API를 부르지 않는다.)

  한국산업인력공단 "국가자격 종목 목록" API(PLAN.md 7.2)를 한 번 불러,
  sql\exam_finder.sql 안의 "[cert 데이터 시작]"과 "[cert 데이터 끝]" 사이를 INSERT 문으로 바꿔 쓴다.
  종목은 자주 바뀌지 않으므로 새 종목이 생겼을 때만 실행한다.

  인증키는 환경변수 EXAM_API_KEY에서 읽는다 (이 창 → Windows 사용자 → 시스템 순서). 값은 출력하지 않는다.

  사용법 (프로젝트 폴더에서):
    powershell -ExecutionPolicy Bypass -File scripts\make-cert-sql.ps1
#>
$ErrorActionPreference = 'Stop'

$project = Split-Path -Parent $PSScriptRoot
$sqlPath = Join-Path $project 'sql\exam_finder.sql'
$startMark = '-- [cert 데이터 시작]'
$endMark = '-- [cert 데이터 끝]'

function Get-Setting([string]$name) {
    foreach ($scope in 'Process', 'User', 'Machine') {
        $value = [Environment]::GetEnvironmentVariable($name, $scope)
        if ($value) { return $value }
    }
    throw "환경변수 $name 가 없습니다. 공공데이터포털 인증키를 넣은 뒤 다시 실행하세요."
}

# 기술자격의 seriesnm(등급)에는 "산업기사"가 따로 없고 "기사"에 섞여 온다 (2026-12-06 확인).
# 그래서 종목명 끝(괄호 부분 제외)이 "산업기사"인지 먼저 보고, 아니면 seriesnm을 쓴다.
# 예: 소방설비산업기사(기계분야) → 산업기사, 미용사(네일) → 기능사(seriesnm), 사회조사분석사1급 → 기사(seriesnm)
function Get-Grade([string]$name, [string]$qualgbCd, [string]$seriesName) {
    if ($qualgbCd -eq 'S') { return '전문자격' }
    $withoutNote = $name -replace '\(.*\)$', ''
    if ($withoutNote.EndsWith('산업기사')) { return '산업기사' }
    if ($seriesName -notin '기술사', '기능장', '기사', '기능사') {
        throw "알 수 없는 등급 '$seriesName' ($name). 이 스크립트의 Get-Grade를 고쳐야 합니다."
    }
    return $seriesName
}

function ConvertTo-SqlText([string]$value) {
    if ([string]::IsNullOrWhiteSpace($value)) { return 'NULL' }
    return "'" + $value.Trim().Replace('\', '\\').Replace("'", "''") + "'"
}

# 1) 받기. 이 API는 https 주소로는 응답하지 않아 http를 쓴다 (2026-12-06 확인).
$key = Get-Setting 'EXAM_API_KEY'
$url = 'http://openapi.q-net.or.kr/api/service/rest/InquiryListNationalQualifcationSVC/getList?serviceKey=' +
    [Uri]::EscapeDataString($key)
try {
    $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 60
} catch {
    throw ('종목 목록을 받지 못했습니다: ' + $_.Exception.Message.Replace($key, '****'))
}
# Content-Type에 charset이 없어 PowerShell 5.1이 글자를 잘못 읽으므로 바이트를 직접 UTF-8로 읽는다
$xmlText = [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
[xml]$doc = $xmlText
$resultCode = $doc.response.header.resultCode
if ($resultCode -ne '00') {
    throw "API가 오류를 돌려줬습니다: $resultCode $($doc.response.header.resultMsg)"
}

# 2) 행 만들기
$rows = foreach ($item in $doc.response.body.items.item) {
    if ($item.jmcd -notmatch '^\d{4}$') { throw "종목코드 모양이 다릅니다: $($item.jmcd)" }
    if ($item.qualgbcd -notin 'T', 'S') { throw "자격구분이 다릅니다: $($item.qualgbcd) ($($item.jmfldnm))" }
    [pscustomobject]@{
        JmCd     = $item.jmcd
        Name     = $item.jmfldnm.Trim()
        QualgbCd = $item.qualgbcd
        Grade    = Get-Grade $item.jmfldnm.Trim() $item.qualgbcd $item.seriesnm.Trim()
        # 큰 분야(대직무분야, 예: 건설)와 작은 분야(중직무분야, 예: 건축). 전문자격은 둘 다 공백 한 칸으로 온다 → NULL
        FieldGroup = $item.obligfldnm
        Field    = $item.mdobligfldnm
    }
}
if (-not $rows) { throw '받은 종목이 0개입니다.' }
$rows = $rows | Sort-Object JmCd

# 3) SQL 만들기. 여러 번 실행해도 오류가 나지 않게, 이미 있는 종목은 이름 등만 새 값으로 바꾼다
#    (VALUES ... AS new ON DUPLICATE KEY UPDATE는 MySQL 8.0.19부터 쓸 수 있다).
$today = (Get-Date).ToString('yyyy-MM-dd')
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add($startMark + ' scripts/make-cert-sql.ps1이 만든다. 이 사이는 직접 고치지 않는다.')
$lines.Add("-- 받은 곳: 한국산업인력공단 국가자격 종목 목록 API · 받은 날: $today · $($rows.Count)종목")
$lines.Add('INSERT INTO cert (jm_cd, name, qualgb_cd, grade, field_group, field) VALUES')
for ($i = 0; $i -lt $rows.Count; $i++) {
    $r = $rows[$i]
    $comma = if ($i -lt $rows.Count - 1) { ',' } else { '' }
    $lines.Add("  ('$($r.JmCd)', $(ConvertTo-SqlText $r.Name), '$($r.QualgbCd)', $(ConvertTo-SqlText $r.Grade), $(ConvertTo-SqlText $r.FieldGroup), $(ConvertTo-SqlText $r.Field))$comma")
}
$lines.Add('AS new')
$lines.Add('ON DUPLICATE KEY UPDATE name = new.name, qualgb_cd = new.qualgb_cd, grade = new.grade,')
$lines.Add('  field_group = new.field_group, field = new.field;')
$lines.Add($endMark)
$block = $lines -join "`n"

# 4) SQL 파일의 표시 사이를 바꿔 쓴다
$utf8 = New-Object System.Text.UTF8Encoding($false)
$sql = [IO.File]::ReadAllText($sqlPath, $utf8)
$startAt = $sql.IndexOf($startMark)
$endAt = $sql.IndexOf($endMark)
if ($startAt -lt 0 -or $endAt -lt $startAt) { throw "SQL 파일에서 '$startMark'와 '$endMark' 표시를 찾지 못했습니다." }
$sql = $sql.Substring(0, $startAt) + $block + $sql.Substring($endAt + $endMark.Length)
[IO.File]::WriteAllText($sqlPath, $sql, $utf8)

$byGrade = ($rows | Group-Object Grade | Sort-Object Count -Descending | ForEach-Object { "$($_.Name) $($_.Count)" }) -join ', '
Write-Host "썼습니다: $sqlPath"
Write-Host "종목 $($rows.Count)개 ($byGrade)"
