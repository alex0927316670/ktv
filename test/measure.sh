# 每一版用同樣的方式播同一首歌 40 秒，量每個程序的記憶體和 CPU
adb root; sleep 3; adb wait-for-device; adb shell setenforce 0
adb shell "mkdir -p /mnt/justlinkMedia/.jlinksrc/song/cloud"; adb push song/900 /mnt/justlinkMedia/.jlinksrc/song/ >/dev/null
adb shell 'cd /mnt/justlinkMedia/.jlinksrc/song/cloud; i=0; while [ $i -lt 8000 ]; do echo x > 1$i.jlv; i=$((i+1)); done'; adb shell chmod -R 777 /mnt/justlinkMedia
P=tw.home.ktvplayer; adb shell "iptables -I OUTPUT -p tcp --dport 443 -j REJECT"; HZ=100
S() { curl -s -m 8 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" http://127.0.0.1:8898/$1; echo; }
O='"mac":"00:00:00:00:00:01","roomid":"1","model":"TEST","song_lib_id":"04"'
snap() { adb shell 'for p in $(ps | grep tw.home.ktvplayer | while read a b c; do echo $b; done); do echo "$(cat /proc/$p/cmdline | tr "\000" " ") $(cat /proc/$p/stat | sed "s/.*) //")"; done' | tr -d '\r' | awk '{print $1, $13+$14}'; }
lat() { for i in $(seq 1 40); do curl -s -o /dev/null -m 8 -w "%{time_total}\n" http://127.0.0.1:8898/state; sleep 0.2; done | sort -n | awk '{a[NR]=$1*1000}END{printf "反應時間 中位 %d 最慢 %d ms\n",a[int(NR/2)+1],a[NR]}'; }
for v in 2.9 3.0 3.1 3.2; do
  echo "== 版本 $v"; adb uninstall $P >/dev/null 2>&1; adb install -g apks/$v.apk | tail -1; adb shell appops set $P SYSTEM_ALERT_WINDOW allow
  adb shell am start -n $P/.Screen >/dev/null; adb forward tcp:8898 tcp:8898 >/dev/null; sleep 25
  S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"甲\",\"singer_name\":\"測\"}"; sleep 12
  snap > /tmp/a; sleep 40; snap > /tmp/b; echo "CPU（佔一顆核心的百分比）"; join <(sort /tmp/a) <(sort /tmp/b) | awk '{printf "  %s %.2f%%\n",$1,($3-$2)/40}'
  echo "記憶體 PSS"; for n in $(awk '{print $1}' /tmp/b); do echo "  $n $(adb shell dumpsys meminfo $n | grep -m1 TOTAL | awk '{print int($2/1024)}')MB"; done
  echo "沒有歌在等"; lat
  adb shell setprop app.ktv.lcdprimary true; sleep 6; S send_song "{$O,\"songid\":\"7777777\",\"song_name\":\"新\",\"singer_name\":\"測\"}"; sleep 16; echo "有歌在等下載"; lat; adb shell setprop app.ktv.lcdprimary false
done
