# 確認播放器的等級真的從 200 變成 0，而且記憶體不足時主機不會先關它（有對照組）
[ "$SMOKE" = true ] && exec bash test/smoke.sh
adb root; sleep 3; adb wait-for-device; adb shell setenforce 0
P=tw.home.ktvplayer; F=0; ck() { if [ "$2" = 1 ]; then echo "通過：$1"; else echo "沒過：$1"; F=$((F+1)); fi; }
pid() { adb shell "ps | grep ' $1\$'" | awk '{print $2}' | tr -d '\r' | head -1; }
adj() { local p=$(pid $1); [ -n "$p" ] && adb shell cat /proc/$p/oom_score_adj | tr -d '\r'; }
all() { echo "等級 播放器 $(adj $P)，守門 $(adj $P:guard)，小程序 $(adj $P:hold)"; }
adb install -r -g o/test.apk; adb shell appops set $P SYSTEM_ALERT_WINDOW allow
# 跟主機一樣：播放器蓋在「原廠」上面，自己的畫面不在最前面
adb shell setprop app.ktv.lcdprimary true; adb shell input keyevent HOME; adb shell am startservice -n $P/.PlayerService --ez boot true; adb forward tcp:8898 tcp:8898; sleep 6
S() { curl -s -m 8 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" http://127.0.0.1:8898/$1; echo; }
echo "開之前"; all; S open '{"x":"1"}'; sleep 5; echo "開了以後"; all
lo=999; hi=-999; for i in $(seq 1 60); do a=$(adj $P); [ -n "$a" ] || a=999; [ $a -gt $hi ] && hi=$a; [ $a -lt $lo ] && lo=$a; sleep 0.4; done; echo "連續量 60 次：最低 $lo 最高 $hi"
ck "播放器一直是等級 0" $([ "$hi" = 0 ] && echo 1); ck "守門程式也是 0" $([ "$(adj $P:guard)" = 0 ] && echo 1)
L=/sys/module/lowmemorykiller/parameters; adb shell cat $L/minfree $L/adj
press() { adb shell "chmod 666 $L/minfree; echo 256,256,600000,600000,600000,600000 > $L/minfree"; for i in $(seq 1 25); do adb shell "echo 3 > /proc/sys/vm/drop_caches"; sleep 0.3; done; adb shell "echo 18432,27648,36864,46080,51200,56320 > $L/minfree"; }
a=$(pid $P); adb shell dmesg -c >/dev/null; press; b=$(pid $P); echo "3.2：$a→$b"; adb shell dmesg | grep -iE "lowmem|sigkill|killing" | cut -c1-140 | head -30; ck "記憶體不足時播放器沒被關" $([ -n "$a" ] && [ "$a" = "$b" ] && echo 1)
sleep 5; adb shell am startservice -n $P/.Hold --ez on false; sleep 9; all; a=$(pid $P); adb shell dmesg -c >/dev/null; press; sleep 2; b=$(pid $P); echo "對照（3.1 的等級）：$a→$b"; adb shell dmesg | grep -iE "ktvplayer" | cut -c1-140 | head; ck "對照組：等級 200 時真的會被關" $([ "$a" != "$b" ] && echo 1)
sleep 32; all; ck "小程序不見後 30 秒內自己補回來" $([ "$(adj $P)" = 0 ] && echo 1)
h=$(pid $P:hold); adb shell kill -9 $h; sleep 33; all; ck "小程序被關掉也會回來" $([ "$(adj $P)" = 0 ] && echo 1)
echo "「沒有回應」的警告次數：$(adb logcat -d | grep -cE 'ANR in tw.home')"; ck "沒有「沒有回應」" $([ "$(adb logcat -d | grep -cE 'ANR in tw.home')" = 0 ] && echo 1)
adb shell setprop app.ktv.lcdprimary false; sleep 3; adb shell am force-stop $P; adb shell "rm -f /data/data/$P/files/*"; echo "等級測試沒過：$F"
[ "$F" = 0 ] || exit 1
[ "$ONLY" = true ] || bash test/smoke.sh
