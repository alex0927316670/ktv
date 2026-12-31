st() { curl -s http://127.0.0.1:8898/state; echo; }
# 在模擬的 Android 7 上真的播歌，量實際輸出的音高（編號都是假的）
adb root; sleep 3; adb wait-for-device; adb shell setenforce 0
adb shell "mkdir -p /mnt/justlinkMedia/.jlinksrc/song/cloud; touch /data/local/tmp/ktvmeter; chmod 666 /data/local/tmp/ktvmeter; chmod 755 /data/local /data/local/tmp"
adb push song/900 /mnt/justlinkMedia/.jlinksrc/song/; adb shell chmod -R 777 /mnt/justlinkMedia
adb install -r -g o/test.apk; adb shell appops set tw.home.ktvplayer SYSTEM_ALERT_WINDOW allow
adb shell "iptables -I OUTPUT -p tcp --dport 443 -j REJECT"; adb shell "setenforce 0"; adb shell "mkdir -p /data/ktvmine; chmod 777 /data/ktvmine; ln -s /data/ktvmine /mnt/justlinkMedia/ktv_mine"; adb logcat -c; adb shell am start -n tw.home.ktvplayer/.Screen; adb forward tcp:8898 tcp:8898; sleep 9; echo "== 準備中"; st; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC" | head -5; sleep 24; echo "== 準備好"; st; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC" | head -5
S() { curl -s -m 8 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" http://127.0.0.1:8898/$1; echo; }
R() { S send_remote "{\"number\":\"$1\"}"; }
st() { curl -s http://127.0.0.1:8898/state; echo; }
O='"mac":"00:00:00:00:00:01","roomid":"1","model":"TEST","song_lib_id":"04"'
S core '{"on":"1"}'; echo "== 首頁"; curl -s http://127.0.0.1:8898/ | head -c 90; echo; curl -s -o /dev/null -w "%{http_code} %{redirect_url}\n" "http://127.0.0.1:8898/pack.json?t=1"; curl -s -o /dev/null -w "外來網站 %{http_code}\n" -H "Origin: http://evil.test" -d "{}" http://127.0.0.1:8898/send_remote; echo "== 點歌"; S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"兩條音軌\",\"singer_name\":\"測\"}"; S send_song "{$O,\"songid\":\"9000002\",\"song_name\":\"左右聲道\",\"singer_name\":\"測\"}"; sleep 7; st
echo "== 換原伴唱"; R 6; sleep 4; echo "== 升 2 調"; R 13; R 13; sleep 5; echo "== 降到 -3"; for i in 1 2 3 4 5; do R 11; done; sleep 5; echo "== 原調"; R 12; sleep 4
echo "== 音量小 3 次、大 1 次"; R 4; R 4; R 4; R 3; st
echo "== 暫停"; R 2; sleep 2; st; R 2; echo "== 快轉"; S seek '{"by":"20"}'; sleep 3; st
echo "== 切歌（左右聲道）"; R 1; sleep 6; st; R 6; sleep 4; R 13; sleep 4
echo "== 舊核心"; S core '{"on":"0"}'; sleep 5; st; R 13; sleep 1; S toneway '{"on":"2"}'; sleep 4; R 13; R 11; R 2; R 13; sleep 1; st; R 2; sleep 2; st; S core '{"on":"1"}'; sleep 5; st
R 1; sleep 2; S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"甲\",\"singer_name\":\"測\"}"; S send_song "{$O,\"songid\":\"9000002\",\"song_name\":\"乙\",\"singer_name\":\"測\"}"; S core '{"on":"0"}'; sleep 6; st; R 13; R 6; sleep 2; R 1; sleep 6; st; R 13; S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"丙\",\"singer_name\":\"測\"}"; S seek '{"to":"52000"}'; for i in 1 2 3 4 5 6 7 8; do sleep 3; echo "結尾 $(st)"; done; curl -s -o /tmp/d.zip http://127.0.0.1:8898/diag.zip; unzip -l /tmp/d.zip | tail -4; echo "== 自己加的歌"; ffmpeg -loglevel error -y -f lavfi -i testsrc=s=640x360:r=25:d=40 -f lavfi -i sine=440:r=44100:d=40 -c:v libx264 -pix_fmt yuv420p -c:a aac -ac 2 /tmp/a.mp4; ffmpeg -loglevel error -y -f lavfi -i testsrc=s=640x360:r=25:d=40 -f lavfi -i sine=880:r=44100:d=40 -c:v libx264 -pix_fmt yuv420p -c:a aac -ac 2 /tmp/b.mp4
U() { curl -s -m 60 -H "Origin: https://alex0927316670.github.io" --data-binary @$1 "http://127.0.0.1:8898/mine_up?$2"; echo; }
U /tmp/a.mp4 "name=%E6%B8%AC%E8%A9%A6&singer=%E7%94%B2&kind=a&ext=mp4"; U /tmp/b.mp4 "name=%E6%B8%AC%E8%A9%A6&singer=%E7%94%B2&kind=b&ext=mp4"; U /tmp/a.mp4 "name=%E5%96%AE%E4%B8%80&singer=%E4%B9%99&kind=a&ext=mp4"; U /tmp/a.mp4 "name=x&kind=a&ext=apk"
curl -s http://127.0.0.1:8898/mine; echo; N1=$(curl -s http://127.0.0.1:8898/mine | grep -oE '"no":"my[a-z0-9]*' | cut -d'"' -f4 | head -1); N2=$(curl -s http://127.0.0.1:8898/mine | grep -oE '"no":"my[a-z0-9]*' | cut -d'"' -f4 | tail -1)
S send_song "{$O,\"songid\":\"$N1\",\"song_name\":\"對唱\"}"; S send_song "{$O,\"songid\":\"$N2\",\"song_name\":\"單一\"}"; R 1; sleep 1; for i in 1 2 3; do st | grep -q "$N1" || R 1; sleep 1; done; sleep 5; st; R 6; sleep 4; R 6; sleep 4; R 13; sleep 3; S mine_del "{\"songid\":\"$N1\"}"; R 1; sleep 5; st; R 6; sleep 3; R 13; sleep 3; R 1; sleep 1; S mine_del "{\"songid\":\"$N1\"}"; S send_song "{$O,\"songid\":\"$N1\"}"; curl -s http://127.0.0.1:8898/mine | cut -c1-200; echo; adb shell "find / -name ktv_mine 2>/dev/null | head; ls -la \$(find / -name ktv_mine 2>/dev/null | head -1)"
V() { adb shell dumpsys audio | grep -A6 "STREAM_MUSIC:" | grep -E "Current|Index|streamVolume" | head -2; }
shot() { adb exec-out screencap -p > /tmp/shot-$1.png; }
echo "== 2.9 原廠在底下"; V; adb shell am force-stop tw.home.ktvplayer; sleep 1; adb shell input keyevent HOME; adb shell setprop app.ktv.lcdprimary true; adb shell getprop app.ktv.lcdprimary
adb shell am startservice -n tw.home.ktvplayer/.PlayerService --ez boot true; sleep 6; echo "還沒按"; st; adb shell dumpsys window windows | grep -c "Window{.*ktvplayer"; adb shell dumpsys window windows | grep -A3 "Window{.*ktvplayer" | grep -oE "mAttrs=.{0,60}"
adb shell dumpsys window windows > /tmp/w.txt; grep -A25 "Window{.*ktvplayer" /tmp/w.txt | grep -iE "frame|mAttrs" | head -5; X=$(adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; grep -A25 "Window{.*ktvplayer" /tmp/w.txt | grep -oE "rame=\[[-0-9]+,[-0-9]+\]\[[0-9]+,[0-9]+\]" | head -1); echo "按鈕 $X"; set -- $(echo "$X" | grep -oE "[0-9]+") ; [ $# -ge 4 ] || set -- 120 320 200 360; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 5; echo "按了以後"; st; V
echo "點沒下載的歌"; S send_song "{$O,\"songid\":\"7777777\",\"song_name\":\"新歌\",\"singer_name\":\"測\"}"; sleep 6; st
echo "原廠自己關掉"; adb shell setprop app.ktv.lcdprimary false; sleep 5; st; echo "原廠回來"; adb shell setprop app.ktv.lcdprimary true; sleep 5; st; adb shell setprop app.ktv.lcdprimary false; sleep 4
echo "手機叫出"; adb shell am force-stop tw.home.ktvplayer; adb shell setprop app.ktv.lcdprimary true; adb shell am startservice -n tw.home.ktvplayer/.PlayerService --ez boot true; sleep 5; S open '{"x":"1"}'; sleep 4; st; V; adb shell setprop app.ktv.lcdprimary false
echo "從圖示打開"; adb shell am force-stop tw.home.ktvplayer; adb shell am start -n tw.home.ktvplayer/.Screen; sleep 5; st
echo "== 3.0 被關掉自己回來"; adb shell setprop app.ktv.lcdprimary false; adb shell am force-stop tw.home.ktvplayer; adb shell am start -n tw.home.ktvplayer/.Screen; sleep 7
G() { st | grep -oE "\"$1\":\"?[^,\"]*" | head -1 | sed 's/.*://; s/"//'; }
pid() { adb shell "ps | grep ' $1\$'" | awk '{print $2}' | tr -d '\r' | head -1; }
ms() { date +%s%3N; }
FAILS=0; ck() { if [ "$2" = 1 ]; then echo "通過：$1"; else echo "沒過：$1"; FAILS=$((FAILS+1)); fi; }
back() { # 名稱、怎麼關掉
  local n0=$(G no) p0=$(G pos) v0=$(G vocal) t0=$(G tone) a=$(pid tw.home.ktvplayer) s=$(ms) e=0 p1=0; eval "$2"
  for i in $(seq 1 60); do sleep 0.25; b=$(pid tw.home.ktvplayer); p1=$(G pos); [ -n "$b" ] && [ "$b" != "$a" ] && [ "${p1:-0}" -gt 0 ] && { e=$(( $(ms) - s )); break; }; done
  echo "$1：$a→$b，$n0@$p0 → $(G no)@$p1，原伴唱 $v0→$(G vocal)，音調 $t0→$(G tone)，花 ${e}ms"
  ck "$1 回來" $([ $e -gt 0 ] && echo 1); ck "$1 同一首、位置接得上、設定還在" $([ "$n0" = "$(G no)" ] && [ "${p1:-0}" -ge $((p0-2500)) ] && [ "${p1:-0}" -le $((p0+9000)) ] && [ "$v0" = "$(G vocal)" ] && [ "$t0" = "$(G tone)" ] && [ "$(G on)" = true ] && echo 1); }
for i in 1 2 3 4 5 6; do [ "$(G n)" = 0 ] && break; R 1 >/dev/null; sleep 1; done
S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"甲\",\"singer_name\":\"測\"}"; S send_song "{$O,\"songid\":\"9000002\",\"song_name\":\"乙\",\"singer_name\":\"測\"}"; sleep 4; S seek '{"to":"15000"}'; R 6; R 13; sleep 4; st
back "被系統關掉" 'adb shell kill -9 $a'; sleep 3; adb exec-out screencap -p > /tmp/shot-back.png; adb shell dumpsys window windows | grep -c "Window{.*ktvplayer"
adb shell am force-stop com.android.nothing; back "程式出錯" 'S test_crash "{}" >/dev/null'; sleep 6; adb shell dumpsys window windows | grep -iE "Application Error|已停止|has stopped" | head -2
echo "同一首第三次：應該跳到下一首"; adb shell kill -9 $(pid tw.home.ktvplayer); sleep 7; st; ck "壞歌會跳過" $([ "$(G no)" = 9000002 ] && echo 1); R 13; sleep 2
echo "守門程式被關掉"; g=$(pid tw.home.ktvplayer:guard); adb shell kill -9 $g; sleep 6; g2=$(pid tw.home.ktvplayer:guard); echo "$g→$g2"; ck "守門程式回來" $([ -n "$g2" ] && [ "$g" != "$g2" ] && echo 1)
echo "兩個一起被關掉"; back "一起關掉" 'adb shell "kill -9 $a $(pid tw.home.ktvplayer:guard)"'
echo "短時間太多次：不再蓋上去"; adb shell kill -9 $(pid tw.home.ktvplayer); sleep 6; adb shell kill -9 $(pid tw.home.ktvplayer); sleep 6; st; ck "一直當就停手" $([ "$(G on)" = false ] && echo 1)
echo "自己收起來後被關掉：不會跳出來"; adb shell run-as tw.home.ktvplayer true 2>/dev/null; adb shell "rm -f /data/data/tw.home.ktvplayer/files/back.txt"; adb shell am start -n tw.home.ktvplayer/.Screen; sleep 5; adb shell input keyevent HOME; sleep 3; echo "收起後 on=$(G on)"; adb shell kill -9 $(pid tw.home.ktvplayer); sleep 7; echo "回來後 on=$(G on)"; ck "自己收起來的不會跳出來" $([ "$(G on)" = false ] && echo 1)
echo "蓋在原廠上面時被關掉"; adb shell setprop app.ktv.lcdprimary true; S open '{"x":"1"}'; sleep 6; st; back "蓋在原廠上" 'adb shell kill -9 $a'; adb shell setprop app.ktv.lcdprimary false; sleep 4
echo "== 3.1 原廠播無聲的歌"; pkill -f test/cloud.py; python3 test/cloud.py > /tmp/cloud.txt 2>&1 & sleep 1
L=/mnt/justlinkMedia/.jlinksrc/song; C() { curl -s "http://127.0.0.1:9000/$1"; echo; }; has() { python3 -c "import json,sys,urllib.request as u;l=json.load(u.urlopen('http://127.0.0.1:9000/log'));print('、'.join(l),file=sys.stderr);sys.exit(0 if eval(sys.argv[1]) else 1)" "$1" && echo 1; }
sz() { adb shell "ls -l $1" 2>/dev/null | tr -d '\r' | grep -oE " [0-9]{4,} " | head -1 | tr -d ' '; }
adb shell am force-stop tw.home.ktvplayer; adb shell "rm -f /data/data/tw.home.ktvplayer/files/back.txt /data/data/tw.home.ktvplayer/files/live*; mkdir -p $L/401 $L/cloud; cp $L/900/9000002.jlv $L/401/4014650.jlv; chmod -R 777 /mnt/justlinkMedia/.jlinksrc"; REAL=$(sz $L/401/4014650.jlv)
adb shell setprop debug.ktv.api http://10.0.2.2:9000; adb shell setprop app.ktv.lcdprimary true; adb shell am startservice -n tw.home.ktvplayer/.PlayerService --ez boot true; sleep 5; S open '{"x":"1"}'; sleep 3; for i in 1 2 3 4 5 6; do [ "$(G n)" = 0 ] && break; R 1 >/dev/null; sleep 1; done
S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"正在唱\",\"singer_name\":\"測\"}"; sleep 25; st; echo "借用的歌 $REAL → $(sz $L/401/4014650.jlv)"
ck "換上無聲影片" $([ "$(sz $L/401/4014650.jlv)" = 5272187 ] && echo 1); ck "原廠在播無聲的歌" $(has "l[-1].startswith('原廠播 4014650') or '原廠播 4014650（沒有別的歌）' in l"); C log >/dev/null
P0=$(G pos); A0=$(pid tw.home.ktvplayer); for n in 7770001 7770002; do S send_song "{$O,\"songid\":\"$n\",\"song_name\":\"新歌$n\",\"singer_name\":\"測\"}"; done; sleep 20; st
ck "唱到一半點兩首新歌，都下載好排進來" $([ "$(G n)" = 3 ] && echo 1); ck "原廠沒有換歌、沒有被按暫停或切歌" $(has "sum(x.startswith('原廠播') for x in l)==1 and not any(x.startswith('遙控') for x in l) and '取消 7770002' in l")
ck "正在唱的歌沒有中斷" $([ "$(G no)" = 9000001 ] && [ "$A0" = "$(pid tw.home.ktvplayer)" ] && [ $(( $(G pos) - P0 )) -gt 15000 ] && echo 1)
C lose?2; S send_song "{$O,\"songid\":\"7770009\",\"song_name\":\"會掉的歌\",\"singer_name\":\"測\"}"; S seek '{"to":"3000"}'; sleep 45; ck "點歌指令掉了兩次，自動重送後抓到" $([ "$(G n)" = 4 ] && echo 1); ck "重送時原廠沒有換歌、沒有出聲" $(has "l.count('弄丟 7770009')==2 and sum(x.startswith('原廠播') for x in l)==1 and not any(x.startswith('遙控') for x in l)")
echo "被關掉再回來"; S seek '{"to":"3000"}'; sleep 3; adb shell kill -9 $(pid tw.home.ktvplayer); sleep 25; ck "回來後原廠還是同一首，不重點" $(has "sum(x.startswith('原廠播') for x in l)==1 and l.count('點 4014650')==1"); ck "回來後還在唱同一首" $([ "$(G no)" = 9000001 ] && echo 1)
adb exec-out screencap -p > /tmp/shot-quiet.png
echo "換回原廠"; S power '{"x":"1"}'; sleep 6; echo "$(sz $L/401/4014650.jlv)"; ck "離開時原檔還原" $([ "$(sz $L/401/4014650.jlv)" = "$REAL" ] && echo 1); ck "離開時切掉無聲的歌" $(has "'遙控 1' in l")
echo "資料夾不能寫：改回 3.0 的方式"; adb shell am force-stop tw.home.ktvplayer; C mode?dl=1; adb shell "chown -R root:root $L/401; chmod 755 $L/401; rm -f $L/cloud/777*"; adb shell am startservice -n tw.home.ktvplayer/.PlayerService --ez boot true; sleep 5; S open '{"x":"1"}'; sleep 20
S send_song "{$O,\"songid\":\"7770003\",\"song_name\":\"新歌3\",\"singer_name\":\"測\"}"; sleep 15; st; ck "換不了檔案也抓得到新歌" $(curl -s http://127.0.0.1:8898/log | grep -q "下載完成 7770003" && [ "$(sz $L/401/4014650.jlv)" = "$REAL" ] && has "not any('4014650' in x for x in l) and '下載完 7770003' in l")
echo "原廠只排隊不下載：改回 3.0 的方式"; adb shell am force-stop tw.home.ktvplayer; C mode?dl=0; adb shell "chmod -R 777 $L/401"; adb shell am startservice -n tw.home.ktvplayer/.PlayerService --ez boot true; sleep 5; S open '{"x":"1"}'; sleep 20
S send_song "{$O,\"songid\":\"7770004\",\"song_name\":\"新歌4\",\"singer_name\":\"測\"}"; sleep 65; ck "重送兩次還是沒下載就切過去" $(has "'遙控 1' in l and any(x.startswith('原廠播 7770004') for x in l)"); cat /tmp/cloud.txt
adb shell setprop app.ktv.lcdprimary false; adb shell setprop debug.ktv.api '""'
sleep 70; echo "== 守門紀錄"; curl -s http://127.0.0.1:8898/log | sed -n '/== 守門/,$p'; echo "沒過的項目：$FAILS"
echo "== 播放器紀錄"; curl -s http://127.0.0.1:8898/log
echo "== 記憶體"; adb shell dumpsys meminfo tw.home.ktvplayer | grep -E "TOTAL|Native Heap|Dalvik Heap" | head -4
echo "== 當機"; adb logcat -d | grep -E "FATAL|AndroidRuntime|tombstone" | head -20
adb logcat -d | grep -A25 "Playback error" | head -40
[ "$FAILS" = 0 ]
