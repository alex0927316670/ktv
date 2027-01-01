@echo off
chcp 65001 >nul
set "KTVDIR=%~dp0"
set "KTVME=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$t=[IO.File]::ReadAllText($env:KTVME,[Text.Encoding]::UTF8); iex $t.Substring($t.LastIndexOf('#PS'+'#'))"
if not defined KTVNOPAUSE pause
exit /b
#PS#
$ErrorActionPreference='Stop'
$dir=$env:KTVDIR.TrimEnd('\'); $ip=$env:KTVIP; if(-not $ip){$ip='192.168.10.124'}
Write-Host '讀取主機歌單中（只讀取，不下載、不改動主機）...'
try {
  $c=New-Object Net.Sockets.TcpClient
  if(-not $c.ConnectAsync($ip,19969).Wait(6000)){ throw '連不到主機' }
  $s=$c.GetStream(); $s.ReadTimeout=15000
  $b=[Text.Encoding]::ASCII.GetBytes('jlink/song.txt'); $s.Write($b,0,$b.Length); $s.Flush()
  $ms=New-Object IO.MemoryStream; $buf=New-Object byte[] 65536; $need=-1
  while($true){
    $r=$s.Read($buf,0,$buf.Length); if($r -le 0){break}
    $ms.Write($buf,0,$r)
    if($need -lt 0){ $h=[Text.Encoding]::ASCII.GetString($ms.ToArray(),0,[Math]::Min(80,[int]$ms.Length)); if($h -match '^(just#\d+\*[^!]*!(-?\d+)#)'){ if([int64]$matches[2] -le 0){throw '主機沒有給歌單'}; $need=$matches[1].Length+[int64]$matches[2] } }
    if($need -gt 0 -and $ms.Length -ge $need){break}
    if($ms.Length -gt 60MB){throw '資料太大'}
  }
  $c.Close()
  if($need -lt 0 -or $ms.Length -lt $need){ throw ('只收到一部分 '+$ms.Length+' / '+$need) }
  [IO.File]::WriteAllBytes((Join-Path $dir 'KTV-主機歌單.dat'),$ms.ToArray())
  Write-Host ''
  Write-Host ('完成，共 '+$ms.Length+' bytes。回去跟 Claude 說「好了」就可以。') -ForegroundColor Green
} catch {
  Write-Host ''
  Write-Host ('失敗：'+$_.Exception.Message) -ForegroundColor Red
  Write-Host '請拍下這個畫面給 Claude。'
}
