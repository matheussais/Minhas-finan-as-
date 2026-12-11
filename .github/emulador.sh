#!/bin/bash
# Roda dentro do celular virtual (GitHub Actions): instala o APK de teste, simula uma
# notificação de banco, confere se o app perguntou a categoria e tira prints das telas.
set -x
APP=com.financas.app
mkdir -p prints
shot() { sleep "${2:-4}"; adb exec-out screencap -p > "prints/$1.png"; }
open() { adb shell am start -W -S -n $APP/.MainActivity "$@" > /dev/null; }

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $APP android.permission.POST_NOTIFICATIONS
adb shell cmd notification allow_listener $APP/$APP.service.BankNotificationListener
adb logcat -c

# 1) Resumo com dados de exemplo
open --ez demo true --ei tab 0
shot 1_resumo 6
adb shell input swipe 540 1900 540 500 500
shot 2_resumo_meio 2
adb shell input swipe 540 1900 540 500 500
shot 3_resumo_fim 2

# 2) Notificação de banco simulada -> o app deve perguntar a categoria
cat > notif.sh <<'EOF'
cmd notification post -S bigtext -t 'C6 Bank' teste1 'Compra no credito aprovada: R$ 32,90 em PADARIA CENTRAL, cartao final 1234.'
EOF
adb push notif.sh /data/local/tmp/notif.sh
adb shell sh /data/local/tmp/notif.sh
sleep 5
adb shell dumpsys notification --noredact > notif_dump.txt
if ! grep -q "Qual categoria" notif_dump.txt; then
  echo "O app não perguntou a categoria depois da notificação simulada do C6." > notif_fail.txt
fi
adb shell cmd statusbar expand-notifications
shot 4_notificacao 3
adb shell cmd statusbar collapse

# 2b) Pix recebido simulado com notebook em estoque -> o app deve perguntar se foi venda
cat > notif2.sh <<'EOF2'
cmd notification post -S bigtext -t 'C6 Bank' teste2 'Pix recebido: voce recebeu R$ 1.750,00 de JOSE PEREIRA.'
EOF2
adb push notif2.sh /data/local/tmp/notif2.sh
adb shell sh /data/local/tmp/notif2.sh
sleep 5
adb shell dumpsys notification --noredact > notif_dump2.txt
if ! grep -q "Foi venda" notif_dump2.txt; then
  echo "O app não perguntou se o Pix recebido foi venda." >> notif_fail.txt
fi

# 3) Escolha de categoria (com sugestão e "Criar nova categoria")
open --ei tab 0 --ez pick_first true
shot 5_escolher_categoria 4
adb shell input keyevent 4

open --ei tab 2 --ez invest_first true
shot 5c_investimento_peca 4
adb shell input keyevent 4
open --ei tab 0 --ez pick_income true
shot 5b_foi_venda 4
adb shell input keyevent 4

# 4) Outras telas
open --ei tab 0 --es cat Mercado
shot 6_categoria_mercado
open --ei tab 0 --es cat 'Assinaturas\ de\ IA'
shot 6b_assinaturas_ia
open --ei tab 1
shot 7_lancamentos
open --ei tab 2
shot 8_investimentos
adb shell input swipe 540 1900 540 700 500
shot 8b_investimentos_meio 2
open --ei tab 3
shot 9_fixos
open --ei tab 4
shot 10_ajustes

# 5) Toques aleatórios por todas as telas
adb shell monkey -p $APP --pct-syskeys 0 --throttle 300 -s 42 400 > monkey.txt 2>&1 || true
sleep 3
adb logcat -d -b crash > crash.txt || true
adb logcat -d -s AndroidRuntime:E > runtime.txt || true
exit 0
