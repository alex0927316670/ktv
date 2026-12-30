st() { curl -s http://127.0.0.1:8898/state; echo; }
# 在模擬的 Android 7 上真的播歌，量實際輸出的音高（編號都是假的）
adb root; sleep 3; adb wait-for-device; adb shell setenforce 0
adb shell "mkdir -p /mnt/justlinkMedia/.jlinksrc/song/cloud;   chmod 755 /data/local /data/local/tmp"
adb push song/900 /mnt/justlinkMedia/.jlinksrc/song/; adb shell chmod -R 777 /mnt/justlinkMedia
adb install -r -g o/test.apk; adb shell appops set tw.home.ktvplayer SYSTEM_ALERT_WINDOW allow
adb shell "iptables -I OUTPUT -p tcp --dport 443 -j REJECT"; adb shell "setenforce 0"; adb shell "mkdir -p /data/ktvmine; chmod 777 /data/ktvmine; ln -s /data/ktvmine /mnt/justlinkMedia/ktv_mine"; adb logcat -c; adb shell am start -n tw.home.ktvplayer/.Screen; adb forward tcp:8898 tcp:8898; sleep 9; echo "== 準備中"; st; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC" | head -5; sleep 24; echo "== 準備好"; st; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC" | head -5
S() { curl -s -m 8 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" http://127.0.0.1:8898/$1; echo; }
R() { S send_remote "{\"number\":\"$1\"}"; }
st() { curl -s http://127.0.0.1:8898/state; echo; }
O='"mac":"00:00:00:00:00:01","roomid":"1","model":"TEST","song_lib_id":"04"'
adb shell rm -f /data/local/tmp/ktvmeter
P() { adb shell pidof tw.home.ktvplayer | tr -d '\r'; }
M() { p=$(P); ms=$(adb shell pidof mediaserver | tr -d '\r'); echo "$1 pid=$p $(adb shell dumpsys meminfo tw.home.ktvplayer | grep -E 'TOTAL|Native Heap|Dalvik Heap|Views:|ViewRootImpl' | tr -s ' ' | cut -c1-60 | tr '\n' '|') fd=$(adb shell ls /proc/$p/fd | wc -l) th=$(adb shell ls /proc/$p/task | wc -l) mediaserver=$(adb shell cat /proc/$ms/status | grep -E 'VmRSS' | tr -s ' ') msfd=$(adb shell ls /proc/$ms/fd | wc -l)"; }
( while true; do curl -s -m 5 -o /dev/null http://127.0.0.1:8898/state; sleep 0.4; done ) & BG=$!
for core in 0 1; do
  S core "{\"on\":\"$core\"}"; sleep 4; M "核心$core 開始"
  for i in $(seq 1 160); do
    S send_song "{$O,\"songid\":\"900000$((i%2+1))\",\"song_name\":\"第$i首\",\"singer_name\":\"測\"}" >/dev/null; sleep 0.3; R 1 >/dev/null; sleep 1.2
    [ $((i%5)) = 0 ] && { R 6 >/dev/null; R 13 >/dev/null; }
    [ $((i%7)) = 0 ] && S seek '{"by":"20"}' >/dev/null
    [ $((i%40)) = 0 ] && { sleep 2; M "核心$core 換了 $i 首"; }
  done
done
echo "== 不動放 4 分鐘"; sleep 240; M "放著以後"; kill $BG
st; echo "== 紀錄尾"; curl -s http://127.0.0.1:8898/log | tail -25; echo "跳過次數 $(curl -s http://127.0.0.1:8898/log | grep -c 跳過)"
echo "== 當機"; adb logcat -d | grep -E "FATAL|AndroidRuntime|tombstone|ANR in|lowmemorykiller" | head -20
true
