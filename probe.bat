@echo off
chcp 65001 >nul
set "KTVDIR=%~dp0"
set "KTVME=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$t=[IO.File]::ReadAllText($env:KTVME,[Text.Encoding]::UTF8); iex $t.Substring($t.LastIndexOf('#PS'+'#'))"
if not defined KTVNOPAUSE pause
exit /b
#PS#
$ErrorActionPreference='Stop'
$dir=$env:KTVDIR.TrimEnd('\'); $url='https://youtu.be/qIZ5MAwbeCg'
$tool=Join-Path $env:LOCALAPPDATA 'KTVMaker\yt'; $out=Join-Path $dir 'YouTube測試'; $log=Join-Path $dir 'KTV-YouTube測試結果.txt'
$L=New-Object Collections.ArrayList
function Say($m){ Write-Host $m; [void]$L.Add([string]$m) }
function Get-File($u,$f){ & curl.exe -sSfL --retry 2 -o $f $u; if($LASTEXITCODE -ne 0){ throw "下載失敗：$u" } }
function Hash($f){ (Get-FileHash $f -Algorithm SHA256).Hash.ToUpper() }
try {
  New-Item -ItemType Directory -Force $tool,$out | Out-Null
  $yt=Join-Path $tool 'yt-dlp.exe'; $deno=Join-Path $tool 'deno.exe'
  if(-not (Test-Path $yt)){
    Say '1/3 抓下載工具 yt-dlp（官方 GitHub，約 23 MB）...'
    $b='https://github.com/yt-dlp/yt-dlp/releases/latest/download/'
    Get-File ($b+'SHA2-256SUMS') "$tool\sums.txt"; Get-File ($b+'yt-dlp.exe') "$tool\yt.tmp"
    $w=((Get-Content "$tool\sums.txt") | Where-Object { $_ -match '\syt-dlp\.exe$' }).Split(' ')[0].ToUpper()
    if((Hash "$tool\yt.tmp") -ne $w){ throw 'yt-dlp 檔案檢查不符' }
    Move-Item -Force "$tool\yt.tmp" $yt
  }
  if(-not (Test-Path $deno)){
    Say '2/3 抓輔助程式 deno（官方 GitHub，約 44 MB）...'
    $b='https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip'
    Get-File $b "$tool\deno.zip"; Get-File ($b+'.sha256sum') "$tool\deno.txt"
    $w=[regex]::Match((Get-Content "$tool\deno.txt" -Raw),'(?i)\b[0-9a-f]{64}\b').Value.ToUpper()
    if((Hash "$tool\deno.zip") -ne $w){ throw 'deno 檔案檢查不符' }
    Expand-Archive -Force "$tool\deno.zip" $tool; Remove-Item "$tool\deno.zip"
  }
  Say '3/3 測試這支影片...'
  $ErrorActionPreference='Continue'
  $a=@('--ignore-config','--no-playlist','--encoding','utf-8','--no-progress','--print','after_move:OK %(title)s | %(duration)s s | %(width)sx%(height)s | %(vcodec)s | %(acodec)s | %(filesize,filesize_approx)s','-f','bv*[vcodec^=avc1][height<=1080],ba[ext=m4a]','-o',"$out\%(id)s.f%(format_id)s.%(ext)s")
  if($env:KTVSIM){ $a+='--simulate'; $a[6]=$a[6].Replace('after_move:','') }
  [Console]::OutputEncoding=[Text.Encoding]::UTF8; $t=Get-Date
  & $yt --version 2>&1 | ForEach-Object { Say "yt-dlp $_" }
  & $yt @a $url 2>&1 | ForEach-Object { Say "$_" }
  Say ("結果代碼 $LASTEXITCODE，花了 {0:N0} 秒" -f ((Get-Date)-$t).TotalSeconds)
  if($LASTEXITCODE -eq 0){ Say '成功。' } else { Say '沒有成功。' }
} catch { Say ('出錯：'+$_.Exception.Message) }
[IO.File]::WriteAllLines($log,[string[]]$L,(New-Object Text.UTF8Encoding $true))
Write-Host ''; Write-Host '請回去跟 Claude 說「好了」。'
