<#
  내 PC의 DB에 받아 둔 시험 일정을 sql\exam_finder.sql에 넣는 개발용 스크립트. (제출물이 아니다.)

  교수님 PC에는 인증키가 없어 일정을 새로 받지 못한다. 그래서 받아 둔 실제 일정을 SQL 파일에 넣어,
  키가 없어도 시험 찾기, 내 시험, 일정표가 보이게 한다 (PLAN.md 10장).
  exam_fetch(받은 기록)와 exam_schedule(받은 행) 중 받기에 성공한 것만 읽어
  sql\exam_finder.sql 안의 "[일정 데이터 시작]"과 "[일정 데이터 끝]" 사이를 바꿔 쓴다. DB에는 읽기(SELECT)만 한다.
  화면은 받은 때를 기준 시각으로 보여 주므로, 제출 직전에 한 번 더 실행해 가장 새 일정을 넣는다.

  DB 주소, 계정, 비밀번호는 환경변수 EXAM_DB_URL, EXAM_DB_USER, EXAM_DB_PASSWORD에서 읽는다
  (이 창 → Windows 사용자 → 시스템 순서). 주소와 계정이 없으면 app.properties와 같은 localhost:3306/exam_finder, root를 쓴다.
  비밀번호는 출력하지 않는다.

  사용법 (프로젝트 폴더에서):
    powershell -ExecutionPolicy Bypass -File scripts\make-schedule-sql.ps1
#>
param(
    [string]$MysqlExe = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
)
$ErrorActionPreference = 'Stop'

$project = Split-Path -Parent $PSScriptRoot
$sqlPath = Join-Path $project 'sql\exam_finder.sql'
$startMark = '-- [일정 데이터 시작]'
$endMark = '-- [일정 데이터 끝]'
# 한 INSERT 문에 넣는 행 수. 문 하나가 수천 줄이면 Workbench에서 어디서 멈췄는지 찾기 어려워서 나눈다.
$rowsPerInsert = 500
$scheduleColumns = 'jm_cd', 'impl_year', 'row_no', 'impl_seq', 'description',
    'doc_reg_start', 'doc_reg_end', 'doc_exam_start', 'doc_exam_end', 'doc_pass',
    'prac_reg_start', 'prac_reg_end', 'prac_exam_start', 'prac_exam_end', 'prac_pass'

function Get-Setting([string]$name) {
    foreach ($scope in 'Process', 'User', 'Machine') {
        $value = [Environment]::GetEnvironmentVariable($name, $scope)
        if ($value) { return $value }
    }
    return $null
}

# 1) 어느 DB를 읽는지 정하고 화면에 알린다
$url = Get-Setting 'EXAM_DB_URL'
if (-not $url) { $url = 'jdbc:mysql://localhost:3306/exam_finder' }
if ($url -notmatch '^jdbc:mysql://([^:/?]+)(?::(\d+))?/([^?]+)') {
    throw 'EXAM_DB_URL의 모양을 읽지 못했습니다. 예: jdbc:mysql://localhost:3306/exam_finder'
}
$dbHost = $Matches[1]
$dbPort = if ($Matches[2]) { $Matches[2] } else { '3306' }
$dbName = $Matches[3]
$dbUser = Get-Setting 'EXAM_DB_USER'
if (-not $dbUser) { $dbUser = 'root' }
Write-Host "읽는 DB: ${dbHost}:${dbPort}/${dbName} (계정 $dbUser)"
if (-not (Test-Path $MysqlExe)) { throw "mysql.exe를 찾지 못했습니다: $MysqlExe (-MysqlExe로 경로를 주세요)" }

# 2) 읽기. NULL과 빈 글자를 구별하려고 결과를 XML로 받는다.
#    SQL 안에 큰따옴표를 쓰지 않는다 (PowerShell 5.1이 실행 파일에 넘길 때 큰따옴표를 망가뜨린다).
function Invoke-Select([string]$sql) {
    $oldEncoding = [Console]::OutputEncoding
    try {
        [Console]::OutputEncoding = [Text.Encoding]::UTF8
        $env:MYSQL_PWD = Get-Setting 'EXAM_DB_PASSWORD'
        $lines = & $MysqlExe --default-character-set=utf8mb4 --xml -h $dbHost -P $dbPort -u $dbUser $dbName -e $sql
        if ($LASTEXITCODE -ne 0) {
            throw "MySQL에서 읽지 못했습니다 (종료 코드 $LASTEXITCODE). MySQL이 켜져 있는지, 환경변수가 맞는지 확인하세요."
        }
    } finally {
        Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        [Console]::OutputEncoding = $oldEncoding
    }
    [xml]$doc = $lines -join "`n"
    $rows = foreach ($row in $doc.resultset.row) {
        $values = @{}
        foreach ($field in $row.field) {
            $isNull = $field.GetAttribute('nil', 'http://www.w3.org/2001/XMLSchema-instance') -eq 'true'
            $values[$field.GetAttribute('name')] = if ($isNull) { $null } else { $field.InnerText }
        }
        $values
    }
    return @($rows)
}

$fetches = Invoke-Select ("SELECT jm_cd, impl_year, DATE_FORMAT(succeeded_at, '%Y-%m-%d %H:%i:%s') AS succeeded_at, row_count " +
    'FROM exam_fetch WHERE succeeded_at IS NOT NULL ORDER BY jm_cd, impl_year')
$schedules = Invoke-Select ('SELECT ' + (($scheduleColumns | ForEach-Object { "s.$_" }) -join ', ') +
    ' FROM exam_schedule s JOIN exam_fetch f ON f.jm_cd = s.jm_cd AND f.impl_year = s.impl_year' +
    ' WHERE f.succeeded_at IS NOT NULL ORDER BY s.jm_cd, s.impl_year, s.row_no')
if ($fetches.Count -eq 0) { throw '받기에 성공한 일정이 없습니다. 앱을 켜 두어 일정을 받은 뒤 다시 실행하세요.' }

# 3) 확인: 받은 기록의 행 수와 실제 행 수가 같아야 한다. 앱이 받는 중에 읽으면 다를 수 있다.
$rowsByFetch = @{}
foreach ($s in $schedules) {
    $key = "$($s.jm_cd)/$($s.impl_year)"
    $rowsByFetch[$key] = 1 + [int]$rowsByFetch[$key]
}
foreach ($f in $fetches) {
    $key = "$($f.jm_cd)/$($f.impl_year)"
    if ([int]$f.row_count -ne [int]$rowsByFetch[$key]) {
        throw "$key 의 행 수가 받은 기록($($f.row_count))과 다릅니다($([int]$rowsByFetch[$key])). 앱이 받는 중이었을 수 있으니 다시 실행하세요."
    }
}
# 확인: SQL 파일의 자격증 목록에 없는 종목은 교수님 PC에서 외래 키 오류가 난다.
$utf8 = New-Object System.Text.UTF8Encoding($false)
$sql = [IO.File]::ReadAllText($sqlPath, $utf8)
$certStart = $sql.IndexOf('-- [cert 데이터 시작]')
$certEnd = $sql.IndexOf('-- [cert 데이터 끝]')
if ($certStart -lt 0 -or $certEnd -lt $certStart) { throw 'SQL 파일에서 cert 데이터 표시를 찾지 못했습니다.' }
$certCodes = @{}
foreach ($m in [regex]::Matches($sql.Substring($certStart, $certEnd - $certStart), "(?m)^  \('(\d{4})', ")) {
    $certCodes[$m.Groups[1].Value] = $true
}
$unknown = @($fetches | Where-Object { -not $certCodes.ContainsKey($_.jm_cd) } | ForEach-Object { $_.jm_cd } | Sort-Object -Unique)
if ($unknown.Count -gt 0) {
    throw "SQL 파일의 자격증 목록에 없는 종목이 있습니다: $($unknown -join ', '). 먼저 scripts\make-cert-sql.ps1을 실행하세요."
}

function ConvertTo-SqlText($value) {
    if ($null -eq $value) { return 'NULL' }
    return "'" + $value.Replace('\', '\\').Replace("'", "''") + "'"
}
function ConvertTo-SqlNumber($value) {
    if ($value -notmatch '^\d+$') { throw "숫자가 아닌 값: $value" }
    return $value
}

# 4) SQL 만들기
$years = ($fetches | Group-Object { $_.impl_year } | Sort-Object Name | ForEach-Object { "$($_.Name)년 $($_.Count)개" }) -join ', '
$times = $fetches | ForEach-Object { $_.succeeded_at } | Sort-Object
$oldest = $times[0].Substring(0, 16)
$newest = $times[-1].Substring(0, 16)
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add($startMark + ' scripts/make-schedule-sql.ps1이 만든다. 이 사이는 직접 고치지 않는다.')
$lines.Add("-- 받은 곳: 한국산업인력공단 시험일정 API · 받은 때: $oldest – $newest (한국 시간)")
$lines.Add("-- 자격증·연도 $($fetches.Count)개 ($years) · 일정 $($schedules.Count)행. 받았지만 아직 공고 전인 것은 0행이다.")
$lines.Add('-- 인증키가 없는 PC에서도 이 일정으로 화면이 보이고, 화면은 받은 때를 기준 시각으로 보여 준다.')
$lines.Add('-- 이 DB에 받은 기록이 이미 있는 자격증·연도는 그대로 둔다. 그래서 여러 번 실행해도 앱이 새로 받은 일정을 지우지 않는다.')
$lines.Add('DROP TEMPORARY TABLE IF EXISTS snapshot_fetch, snapshot_schedule, snapshot_new;')
$lines.Add('CREATE TEMPORARY TABLE snapshot_fetch LIKE exam_fetch;')
$lines.Add('CREATE TEMPORARY TABLE snapshot_schedule LIKE exam_schedule;')

function Add-Inserts([string]$header, [string[]]$tuples) {
    for ($at = 0; $at -lt $tuples.Count; $at += $rowsPerInsert) {
        $chunk = $tuples[$at..([Math]::Min($at + $rowsPerInsert, $tuples.Count) - 1)]
        $lines.Add($header)
        for ($i = 0; $i -lt $chunk.Count; $i++) {
            $end = if ($i -lt $chunk.Count - 1) { ',' } else { ';' }
            $lines.Add("  $($chunk[$i])$end")
        }
    }
}
# 받은 기록: 마지막 시도 = 받은 때, 오류 없음으로 넣는다 (넣는 것은 성공한 받기뿐이다)
$fetchTuples = foreach ($f in $fetches) {
    $at = ConvertTo-SqlText $f.succeeded_at
    "($(ConvertTo-SqlText $f.jm_cd), $(ConvertTo-SqlNumber $f.impl_year), $at, $(ConvertTo-SqlNumber $f.row_count), $at, NULL)"
}
Add-Inserts 'INSERT INTO snapshot_fetch (jm_cd, impl_year, succeeded_at, row_count, last_attempt_at, last_error) VALUES' $fetchTuples
$scheduleTuples = foreach ($s in $schedules) {
    $values = foreach ($c in $scheduleColumns) {
        if ($c -in 'impl_year', 'row_no', 'impl_seq') { ConvertTo-SqlNumber $s[$c] } else { ConvertTo-SqlText $s[$c] }
    }
    '(' + ($values -join ', ') + ')'
}
if ($scheduleTuples) {
    Add-Inserts ('INSERT INTO snapshot_schedule (' + ($scheduleColumns -join ', ') + ') VALUES') $scheduleTuples
}
$lines.Add('-- 이 DB에 받은 기록이 없는 자격증·연도만 넣는다')
$lines.Add('CREATE TEMPORARY TABLE snapshot_new AS')
$lines.Add('  SELECT s.jm_cd, s.impl_year FROM snapshot_fetch s')
$lines.Add('   WHERE NOT EXISTS (SELECT 1 FROM exam_fetch f WHERE f.jm_cd = s.jm_cd AND f.impl_year = s.impl_year);')
$lines.Add('INSERT INTO exam_fetch SELECT s.* FROM snapshot_fetch s JOIN snapshot_new n USING (jm_cd, impl_year);')
$lines.Add('INSERT INTO exam_schedule SELECT s.* FROM snapshot_schedule s JOIN snapshot_new n USING (jm_cd, impl_year);')
$lines.Add('DROP TEMPORARY TABLE snapshot_fetch, snapshot_schedule, snapshot_new;')
$lines.Add($endMark)
$block = $lines -join "`n"

# 5) SQL 파일의 표시 사이를 바꿔 쓴다
$startAt = $sql.IndexOf($startMark)
$endAt = $sql.IndexOf($endMark)
if ($startAt -lt 0 -or $endAt -lt $startAt) { throw "SQL 파일에서 '$startMark'와 '$endMark' 표시를 찾지 못했습니다." }
$sql = $sql.Substring(0, $startAt) + $block + $sql.Substring($endAt + $endMark.Length)
[IO.File]::WriteAllText($sqlPath, $sql, $utf8)

Write-Host "썼습니다: $sqlPath"
Write-Host "자격증·연도 $($fetches.Count)개 ($years), 일정 $($schedules.Count)행, 받은 때 $oldest – $newest"
