# 確認只有「原廠」沒聲音：直接看系統混音器裡每一軌的音量
V=com.player.boxplayer.karaok; P=tw.home.fakeplayer; F=0
ck() { if [ "$2" = 1 ]; then echo "通過：$1"; else echo "沒過：$1"; F=$((F+1)); fi; }
adb root; sleep 3; adb wait-for-device; adb push o/t.wav /data/local/tmp/t.wav; adb shell chmod 644 /data/local/tmp/t.wav; adb shell setenforce 0
adb install -r o/vendor.apk; adb install -r o/player.apk; adb install -r out/mute.apk
adb shell dumpsys package tw.home.ktvmute | grep -A3 UPDATE_APP_OPS | head -5
adb shell input keyevent 82
pid() { adb shell "ps | grep ' $1'" | awk '{print $2}' | tr -d '\r' | head -1; }
play() { adb shell am startservice -n $1/fake.Tone >/dev/null; sleep 3; }
dump() { adb shell dumpsys media.audio_flinger | tr -d '\r' > o/af.txt; }
# 這個程式的音軌左右聲道音量（dB）；靜音時是 -inf
vol() { dump; awk -v p="$(pid $1)" '/Name Active Client/{t=1;next} /Effect Chains|^Output thread|^ *$/{t=0} t && / yes /{for(i=1;i<=NF;i++) if($i==p){print;break}}' o/af.txt; }
quiet() { vol $1 | grep -c -- '-inf'; }
main() { adb shell am start -W -n tw.home.ktvmute/.Main >/dev/null; sleep 2; adb shell uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; adb pull /data/local/tmp/u.xml o/u.xml >/dev/null 2>&1; }
tap() { main; local b=$(python3 - "$1" <<'Y'
import re,sys
t=open('o/u.xml',encoding='utf8').read()
m=re.search('text="%s"[^>]*bounds="\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]"'%sys.argv[1],t)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2)
Y
); adb shell input tap $b; sleep 2; main; grep -o 'text="現在[^"]*"' o/u.xml; }
sysv() { adb shell dumpsys audio | tr -d '\r' | grep -A6 'STREAM_MUSIC' | grep -m1 -i 'current'; }
play $V; play $P; v0=$(sysv); echo "主機音量 $v0"; grep -n 'Name Active\|Client' o/af.txt | head -3
echo "開始：原廠"; vol $V; echo "播放器"; vol $P
ck "一開始原廠有聲音" $([ -n "$(vol $V)" ] && [ "$(quiet $V)" = 0 ] && echo 1); ck "一開始播放器有聲音" $([ -n "$(vol $P)" ] && [ "$(quiet $P)" = 0 ] && echo 1)
r=$(tap 原廠靜音); echo "$r"; adb exec-out screencap -p > out/shot.png; echo "靜音後：原廠"; vol $V; echo "播放器"; vol $P
ck "看得到移除前的提醒" $(grep -q '移除這個程式之前' o/u.xml && echo 1); adb shell wm size 1280x720; adb shell wm density 320; main; sleep 1; adb exec-out screencap -p > out/shot2.png; adb shell wm size reset; adb shell wm density reset; main
ck "畫面寫原廠已靜音" $(echo "$r" | grep -q 已靜音 && echo 1); ck "播到一半，原廠馬上沒聲音" $([ "$(quiet $V)" -ge 1 ] && echo 1); ck "播放器照常有聲" $([ -n "$(vol $P)" ] && [ "$(quiet $P)" = 0 ] && echo 1)
play $V; echo "原廠換一首"; vol $V; ck "原廠換歌後還是沒聲音" $([ "$(quiet $V)" -ge 1 ] && echo 1)
adb shell am force-stop $V; sleep 1; play $V; echo "原廠重開"; vol $V; ck "原廠重新啟動後還是沒聲音" $([ "$(quiet $V)" -ge 1 ] && echo 1)
ck "主機音量沒變" $([ "$v0" = "$(sysv)" ] && echo 1)
r=$(tap 恢復聲音); echo "$r"; echo "恢復後"; vol $V; ck "恢復後原廠有聲音" $([ -n "$(vol $V)" ] && [ "$(quiet $V)" = 0 ] && echo 1); ck "畫面寫原廠有聲音" $(echo "$r" | grep -q 有聲音 && echo 1)
echo "沒過：$F"; [ $F = 0 ] || { grep -A8 'Name Active Client' o/af.txt; adb logcat -d | grep -E 'KTVMUTE|AndroidRuntime' | tail -20; exit 1; }
