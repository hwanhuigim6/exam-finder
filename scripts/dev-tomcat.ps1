<#
  개발 확인용 Tomcat 실행 스크립트. (제출물이 아니다. 교수님은 Eclipse의 Tomcat으로 실행하신다.)

  설치된 Tomcat(C:\apache-tomcat-11.0.27)의 설정은 건드리지 않는다.
  프로젝트 안 .dev-tomcat 폴더를 CATALINA_BASE로 써서 target\exam-finder.war를 띄운다.

  환경변수(EXAM_DB_URL, EXAM_DB_USER, EXAM_DB_PASSWORD, EXAM_API_KEY):
    이 창에 있으면 그 값을, 없으면 Windows 사용자(또는 시스템) 환경변수에서 읽어 Tomcat에만 넘긴다.
    값은 화면에 출력하지 않는다. 이 파일에 비밀값을 적지 않는다.
    없는 값은 앱이 src/main/resources/app.properties에서 찾는다.

  사용법 (프로젝트 폴더에서, 먼저 mvn package):
    powershell -ExecutionPolicy Bypass -File scripts\dev-tomcat.ps1            # 8091 포트
    ... dev-tomcat.ps1 -ApiKeyMode None      # 인증키 없이 (교수님 PC처럼)
    ... dev-tomcat.ps1 -ApiKeyMode Invalid   # 일부러 틀린 키로 (받기 실패 화면 확인용)
    ... dev-tomcat.ps1 -DbMode Unreachable   # DB에 닿지 않는 주소로 (DB 연결 실패 화면 확인용)
  끝낼 때는 Ctrl+C.
#>
param(
    [int]$Port = 8091,
    [string]$TomcatHome = 'C:\apache-tomcat-11.0.27',
    [ValidateSet('Normal', 'None', 'Invalid')]
    [string]$ApiKeyMode = 'Normal',
    [ValidateSet('Normal', 'Unreachable')]
    [string]$DbMode = 'Normal'
)
$ErrorActionPreference = 'Stop'

$project = Split-Path -Parent $PSScriptRoot
$war = Join-Path $project 'target\exam-finder.war'
if (-not (Test-Path $war)) { throw "WAR가 없습니다. 먼저 Maven package를 실행하세요: $war" }
if (-not (Test-Path (Join-Path $TomcatHome 'bin\catalina.bat'))) { throw "Tomcat을 찾을 수 없습니다: $TomcatHome" }

# 1) 실행용 폴더 준비
$base = Join-Path $project '.dev-tomcat'
foreach ($dir in 'conf', 'logs', 'temp', 'webapps', 'work') {
    New-Item -ItemType Directory -Force -Path (Join-Path $base $dir) | Out-Null
}

# 2) 설정 복사(처음 한 번) 후 포트 변경: HTTP 포트 → $Port, 종료 포트는 끈다
$serverXml = Join-Path $base 'conf\server.xml'
if (-not (Test-Path $serverXml)) {
    Copy-Item (Join-Path $TomcatHome 'conf\*') (Join-Path $base 'conf') -Recurse -Force
}
$xml = [IO.File]::ReadAllText($serverXml)
$xml = $xml -replace 'port="\d+" protocol="HTTP/1.1"', "port=`"$Port`" protocol=`"HTTP/1.1`""
$xml = $xml -replace '<Server port="-?\d+"', '<Server port="-1"'
[IO.File]::WriteAllText($serverXml, $xml, (New-Object System.Text.UTF8Encoding($false)))

# 3) WAR 배포. 예전에 풀린 폴더는 Tomcat이 WAR 변경을 감지해(META-INF/war-tracker) 다시 푼다.
#    (PowerShell 5.1의 Remove-Item은 260자가 넘는 경로를 못 지우므로 직접 지우지 않는다)
Copy-Item $war (Join-Path $base 'webapps\exam-finder.war') -Force

# 4) 앱 환경변수: 이 창에 없으면 Windows 사용자 → 시스템 환경변수 순서로 가져온다 (값은 출력하지 않음)
$names = 'EXAM_DB_URL', 'EXAM_DB_USER', 'EXAM_DB_PASSWORD', 'EXAM_API_KEY'
foreach ($name in $names) {
    if (-not [Environment]::GetEnvironmentVariable($name, 'Process')) {
        foreach ($scope in 'User', 'Machine') {
            $value = [Environment]::GetEnvironmentVariable($name, $scope)
            if ($value) {
                [Environment]::SetEnvironmentVariable($name, $value, 'Process')
                break
            }
        }
    }
}
# 시험용: 인증키를 빼거나 일부러 틀린 값으로 바꾼다. 이 창(Process)에만 적용되고 Windows 환경변수는 그대로다.
if ($ApiKeyMode -eq 'None') { [Environment]::SetEnvironmentVariable('EXAM_API_KEY', $null, 'Process') }
if ($ApiKeyMode -eq 'Invalid') { [Environment]::SetEnvironmentVariable('EXAM_API_KEY', 'invalid-key-for-test', 'Process') }
# 시험용: DB 주소를 아무것도 듣지 않는 1번 포트로 바꾼다. 내 PC의 MySQL과 자료는 건드리지 않는다.
if ($DbMode -eq 'Unreachable') { [Environment]::SetEnvironmentVariable('EXAM_DB_URL', 'jdbc:mysql://127.0.0.1:1/exam_finder', 'Process') }
$state = foreach ($name in $names) {
    if ([Environment]::GetEnvironmentVariable($name, 'Process')) { "$name=설정됨" } else { "$name=없음" }
}
Write-Host ('환경변수: ' + ($state -join ', '))

# 5) JAVA_HOME이 없으면 PATH의 java로 정한다 (catalina.bat이 요구함)
if (-not $env:JAVA_HOME) {
    $java = (Get-Command java -ErrorAction Stop).Source
    $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $java)
}
$env:CATALINA_HOME = $TomcatHome
$env:CATALINA_BASE = $base

Write-Host "Tomcat 시작: http://localhost:$Port/exam-finder/"
& (Join-Path $TomcatHome 'bin\catalina.bat') run
