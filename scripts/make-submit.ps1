<#
  제출용 파일을 dist 폴더에 만든다.
    dist\exam-finder-eclipse.zip : Eclipse로 가져올 프로젝트 (.project, .classpath, .settings, pom.xml, src)
    dist\exam_finder.sql         : MySQL Workbench에서 실행할 SQL (sql\exam_finder.sql 복사본)

  넣지 않는 것: target, .dev-tomcat, .metadata, docs, scripts.
  비밀값 검사: app.properties의 db.password, api.key가 비어 있지 않거나,
  넣을 파일 안에 EXAM_DB_PASSWORD·EXAM_API_KEY 환경변수 값이 들어 있으면 만들지 않고 멈춘다. 값은 출력하지 않는다.

  사용법 (프로젝트 폴더에서):
    powershell -ExecutionPolicy Bypass -File scripts\make-submit.ps1
#>
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$project = Split-Path -Parent $PSScriptRoot
$dist = Join-Path $project 'dist'
$zipPath = Join-Path $dist 'exam-finder-eclipse.zip'
$topFolder = 'exam-finder'   # 압축을 풀면 생기는 폴더 이름 = Eclipse 프로젝트 이름

# 1) 넣을 파일 모으기
$files = @()
foreach ($name in '.project', '.classpath', 'pom.xml') {
    $files += Get-Item -Force (Join-Path $project $name)
}
foreach ($dir in '.settings', 'src') {
    $files += Get-ChildItem -Force -Recurse -File (Join-Path $project $dir)
}

# 2) 비밀값 검사
$properties = Join-Path $project 'src\main\resources\app.properties'
foreach ($line in [IO.File]::ReadAllLines($properties, [Text.Encoding]::UTF8)) {
    if ($line -match '^\s*(db\.password|api\.key)\s*=\s*(\S.*)$') {
        throw "app.properties의 $($Matches[1])에 값이 적혀 있습니다. 지운 뒤 다시 실행하세요 (값은 환경변수로 넣으세요)."
    }
}
$secrets = @()
foreach ($name in 'EXAM_DB_PASSWORD', 'EXAM_API_KEY') {
    foreach ($scope in 'Process', 'User', 'Machine') {
        $value = [Environment]::GetEnvironmentVariable($name, $scope)
        if ($value) { $secrets += [pscustomobject]@{ Name = $name; Value = $value } }
    }
}
foreach ($file in $files) {
    $text = [IO.File]::ReadAllText($file.FullName)
    foreach ($secret in $secrets) {
        if ($text.Contains($secret.Value)) {
            throw "$($file.FullName) 안에 $($secret.Name) 값이 들어 있습니다. 지운 뒤 다시 실행하세요."
        }
    }
}

# 3) zip 만들기. 항목 이름은 '/'로 구분한다 (Windows PowerShell 5.1의 Compress-Archive는 '\'를 써서
#    다른 프로그램에서 폴더가 깨질 수 있다).
New-Item -ItemType Directory -Force -Path $dist | Out-Null
if (Test-Path $zipPath) { Remove-Item $zipPath }
$zip = [IO.Compression.ZipFile]::Open($zipPath, [IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in $files) {
        $relative = $file.FullName.Substring($project.Length + 1).Replace('\', '/')
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $file.FullName, "$topFolder/$relative", [IO.Compression.CompressionLevel]::Optimal)
    }
} finally {
    $zip.Dispose()
}

Copy-Item (Join-Path $project 'sql\exam_finder.sql') (Join-Path $dist 'exam_finder.sql') -Force

Write-Host "만들었습니다: $zipPath (파일 $($files.Count)개)"
Write-Host "만들었습니다: $(Join-Path $dist 'exam_finder.sql')"
