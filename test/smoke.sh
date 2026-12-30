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
echo "== 播放器紀錄"; curl -s http://127.0.0.1:8898/log
echo "== 記憶體"; adb shell dumpsys meminfo tw.home.ktvplayer | grep -E "TOTAL|Native Heap|Dalvik Heap" | head -4
echo "== 當機"; adb logcat -d | grep -E "FATAL|AndroidRuntime|tombstone" | head -20
adb logcat -d | grep -A25 "Playback error" | head -40
true
