adb root; sleep 3; adb wait-for-device; adb shell setenforce 0
P=tw.home.ktvplayer; L=/mnt/justlinkMedia/.jlinksrc/song; adb shell "mkdir -p $L/900 $L/cloud"; adb push song/900/9000001.jlv $L/900/ >/dev/null; adb shell chmod -R 777 /mnt/justlinkMedia
adb install -r -g o/test.apk | tail -1; adb shell appops set $P SYSTEM_ALERT_WINDOW allow; adb shell rm -f /data/local/tmp/listen
adb forward tcp:8898 tcp:8898; U=http://127.0.0.1:8898; O='"mac":"","roomid":"","model":"TEST","song_lib_id":"04"'
S() { curl -s -m 12 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" $U/$1; echo; }
adb shell am startservice -n $P/.PlayerService --ez boot true; sleep 6; S open '{"x":"1"}'; sleep 2
for i in $(seq 1 14); do S send_song "{$O,\"songid\":\"9000001\",\"song_name\":\"歌$i\",\"singer_name\":\"測\"}" >/dev/null; done; sleep 4; curl -s $U/state; echo; echo "######## $1"
adb shell "echo 1 > /data/local/tmp/listen; chmod 755 /data/local /data/local/tmp; chmod 644 /data/local/tmp/listen"; for i in $(seq 1 50); do sleep 3; curl -s $U/log | grep -qE "【聽】(完|失敗)" && break; done; curl -s $U/log | grep 【聽】
curl -s $U/log | grep -E '卡住|停頓|播放 |跳過|升降|當掉' | tail -40
true
