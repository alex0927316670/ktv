# 分析：慢硬碟（一次只做一件事，跟主機的 ntfs-3g 一樣）上，播放器卡在哪裡
V=$1; adb root; sleep 3; adb wait-for-device; adb shell setenforce 0; adb shell uname -a
P=tw.home.ktvplayer; B=/data/back; M=/mnt/justlinkMedia; L=$M/.jlinksrc/song; D=/data/local/tmp/delay
adb shell "mkdir -p $B/.jlinksrc/song/cloud $B/.jlinksrc/song/401 $B/ktv_mine $M"; adb push song/900 $B/.jlinksrc/song/ >/dev/null
adb shell "cd $B/.jlinksrc/song; cp 900/9000002.jlv 401/4014650.jlv; cd cloud; i=0; while [ \$i -lt 2282 ]; do echo x > 1\$((i+100000)).jlv; i=\$((i+1)); done; chmod -R 777 $B; chmod 755 /data/local /data/local/tmp"
adb push tools/slowfs32 /data/local/tmp/slowfs >/dev/null; adb shell "chmod 755 /data/local/tmp/slowfs; echo 0 0 > $D"
adb shell "nohup /data/local/tmp/slowfs $B $M $D > /data/local/tmp/slowfs.log 2>&1 &" & sleep 4; adb shell "cat /data/local/tmp/slowfs.log; mount | grep slowfs; ls $L/cloud | wc -l"
adb install -r -g o/test.apk | tail -1; adb shell appops set $P SYSTEM_ALERT_WINDOW allow; python3 test/cloud.py > /tmp/cloud.txt 2>&1 & sleep 1
adb forward tcp:8898 tcp:8898; U=http://127.0.0.1:8898; O='"mac":"00:00:00:00:00:01","roomid":"1","model":"TEST","song_lib_id":"04"'
S() { curl -s -m 12 -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d "$2" $U/$1; echo; }
R() { S send_remote "{\"number\":\"$1\"}"; }
C() { curl -s "http://127.0.0.1:9000/$1" >/dev/null; }
song() { S send_song "{$O,\"songid\":\"$1\",\"song_name\":\"$2\",\"singer_name\":\"測\"}"; }
set_d() { adb shell "echo $1 $2 > $D"; sleep 0.4; }
ops() { adb shell cat $D.n | tr -d '\r'; }
stat_() { sort -n | awk -v n="$1" '{a[NR]=$1*1000;if($1>1)s++;if($1>=2.9)t++}END{printf "%s：%d 次，中位 %d、九成 %d、最慢 %d ms，超過 1 秒 %d 次，忙碌中 %d 次\n",n,NR,a[int((NR+1)/2)],a[int(NR*0.9+0.5)],a[NR],s,t}'; }
lat() { for i in $(seq 1 25); do curl -s -o /dev/null -m 12 -w "%{time_total}\n" $U/state; sleep 0.23; done | stat_ "$1"; }
change() { R 1 >/dev/null; for i in $(seq 1 16); do curl -s -o /dev/null -m 12 -w "%{time_total}\n" -H "Origin: https://alex0927316670.github.io" -H "Content-Type: application/json" -d '{"number":"6"}' $U/send_remote; sleep 0.4; done | stat_ "$1"; sleep 1; curl -s $U/log | grep 開頭最長停頓 | tail -1; }
level() { set_d $2 $3; a=$(ops); t=$(date +%s%N); lat "$1｜每次查檔 $2ms 讀檔 $3ms｜一直問狀態"; b=$(ops); echo "   期間查檔、讀檔次數 $a → $b，$(( ($(date +%s%N)-t)/1000000 ))ms"; change "$1｜每次查檔 $2ms 讀檔 $3ms｜換歌後按原伴唱"; }
C mode?dl=0; adb shell setprop debug.ktv.api http://10.0.2.2:9000; adb shell setprop app.ktv.lcdprimary true
adb shell am startservice -n $P/.PlayerService --ez boot true; sleep 6; S open '{"x":"1"}'; sleep 3
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do song 900000$((i%2+1)) "歌$i" >/dev/null; done; sleep 22; curl -s $U/state; echo; cat /tmp/cloud.txt
echo "######## $V"; for l in "0 0" "10 2" "26 5" "60 10"; do level 沒有歌在等 $l; done
set_d 0 0; song 7777777 新歌; sleep 3; for l in "0 0" "10 2" "26 5" "60 10"; do level 有歌在等下載 $l; done
if [ $V = asis ]; then set_d 26 5; adb shell "rm -f /data/anr/*"; X=$(adb shell "ps | grep ' $P\$'" | awk '{print $2}' | tr -d '\r'); for i in $(seq 1 25); do adb shell kill -3 $X; sleep 0.37; done; sleep 1; adb pull /data/anr/traces.txt /tmp/tr.txt >/dev/null; echo "主執行緒當時在做什麼（次數）"; awk '/^"main"/{m=1;s="";next} m&&/^$/{print s;m=0} m&&/^  at tw.home/{if(!s||n<3){s=s" < "$2;n++}} /^"main"/{n=0}' /tmp/tr.txt | sed 's/tw.home.ktvplayer.//g' | sort | uniq -c | sort -rn | head -15; fi
set_d 26 5; for i in $(seq 1 400); do curl -s -o /dev/null -m 12 -w "%{time_total}\n" $U/state; sleep 0.3; [ $((i%10)) = 0 ] && curl -s $U/log | grep -q 下載失敗 && break; done | stat_ "下載失敗那段（整個資料夾排序）"
set_d 0 0; sleep 3; curl -s $U/log | grep -E '下載|停頓|卡住|指令|無聲|最近的檔案|跳過' | tail -70
echo "== 卡住 9 秒時：沒人碰畫面"; adb logcat -b events -c; q=$(adb shell "ps | grep ' $P\$'"); set_d 9000 0; (R 1 >/dev/null &) ; sleep 14; set_d 0 0; sleep 3; adb logcat -b events -d | grep -E 'am_(anr|kill|proc_died)' | grep ktvplayer; echo "程序 $q → $(adb shell "ps | grep ' $P\$'")"
echo "== 卡住 9 秒時：碰一下觸控畫面"; adb logcat -b events -c; q=$(adb shell "ps | grep ' $P\$'"); set_d 9000 0; (R 1 >/dev/null &) ; sleep 2; adb shell input tap 300 300; adb shell input tap 300 300; sleep 14; set_d 0 0; sleep 5; adb logcat -b events -d | grep -E 'am_(anr|kill|proc_died)' | grep ktvplayer; echo "程序 $q → $(adb shell "ps | grep ' $P\$'")"; adb logcat -d | grep -E "ANR in|Reason:" | tail -5
curl -s $U/log | grep -A12 '被關掉' | tail -30
true
