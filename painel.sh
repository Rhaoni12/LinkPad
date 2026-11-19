#!/bin/bash
cd /home/rhaoni/BtHidRemote

while true; do
    echo ""
    echo "========================================="
    echo "       LINKPAD - PAINEL DE CONTROLE      "
    echo "========================================="
    echo "1) Salvar versão atual (Criar Ponto Seguro)"
    echo "2) Desfazer última alteração (Voltar ao último Ponto Seguro)"
    echo "3) Gerar arquivo .TXT para enviar ao Chat"
    echo "4) Compilar APK (Limpa erros invisíveis + Build)"
    echo "5) Ver histórico de versões salvas"
    echo "0) Sair"
    echo "========================================="
    read -p "Escolha uma opção: " opt

    case $opt in
        1)
            read -p "Nome/resumo desta versão (ex: v1.3.3 timer ok): " msg
            git add -A
            git commit -m "${msg:-Checkpoint manual}"
            echo ">> Versão salva com segurança."
            ;;
        2)
            git reset --hard HEAD
            git clean -fd
            echo ">> Projeto restaurado para o último Ponto Seguro."
            ;;
        3)
            python3 -c '
files = [
    "app/build.gradle.kts",
    "app/proguard-rules.pro",
    "app/src/main/AndroidManifest.xml",
    "app/src/main/java/com/example/bthidremote/MainActivity.kt",
    "app/src/main/java/com/example/bthidremote/hid/HidDescriptor.kt",
    "app/src/main/java/com/example/bthidremote/hid/GoogleTvClient.kt",
    "app/src/main/java/com/example/bthidremote/hid/HidController.kt",
    "app/src/main/java/com/example/bthidremote/hid/KeepAliveService.kt",
    "app/src/main/java/com/example/bthidremote/ui/AppTranslations.kt",
    "app/src/main/java/com/example/bthidremote/ui/RemoteControlScreen.kt",
]
with open("/home/rhaoni/LinkPad_para_chat.txt", "w", encoding="utf-8") as out:
    for path in files:
        try:
            with open(path, "r", encoding="utf-8") as f:
                out.write(f"=== FILE: {path} ===\n{f.read()}\n\n")
        except FileNotFoundError:
            pass
'
            echo ">> Arquivo pronto em: /home/rhaoni/LinkPad_para_chat.txt"
            ;;
        4)
            find . -type f \( -name "*.kt" -o -name "*.kts" -o -name "*.xml" \) -exec sed -i 's/\xC2\xA0/ /g' {} +
            ./gradlew assembleDebug
            ls -lh app/build/outputs/apk/debug/app-debug.apk
            ;;
        5)
            git log --oneline -n 10
            ;;
        0)
            break
            ;;
        *)
            echo "Opção inválida."
            ;;
    esac
done
