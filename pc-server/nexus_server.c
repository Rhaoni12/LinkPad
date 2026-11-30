#define _WIN32_WINNT 0x0601
#include <winsock2.h>
#include <windows.h>
#include <shellapi.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define UDP_PORT 9876
#define WM_TRAYICON (WM_USER + 1)
#define ID_TRAY_APP_ICON 1001
#define ID_TRAY_EXIT 2001
#define ID_TRAY_AUTOSTART 2002
#define ID_TRAY_STATUS 2003

#define REG_RUN_PATH "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
#define REG_APP_NAME "NexusPadServer"

NOTIFYICONDATAA nid;
SOCKET g_sock = INVALID_SOCKET;
volatile BOOL g_running = TRUE;
char g_hostname[128] = "Windows-PC";

BOOL is_autostart_enabled() {
    HKEY hKey;
    if (RegOpenKeyExA(HKEY_CURRENT_USER, REG_RUN_PATH, 0, KEY_READ, &hKey) != ERROR_SUCCESS) {
        return FALSE;
    }
    char path[MAX_PATH];
    DWORD size = sizeof(path);
    LONG res = RegQueryValueExA(hKey, REG_APP_NAME, NULL, NULL, (LPBYTE)path, &size);
    RegCloseKey(hKey);
    return (res == ERROR_SUCCESS);
}

void set_autostart(BOOL enable) {
    HKEY hKey;
    if (RegOpenKeyExA(HKEY_CURRENT_USER, REG_RUN_PATH, 0, KEY_SET_VALUE, &hKey) != ERROR_SUCCESS) {
        return;
    }
    if (enable) {
        char exe_path[MAX_PATH];
        GetModuleFileNameA(NULL, exe_path, MAX_PATH);
        char quoted_path[MAX_PATH + 4];
        snprintf(quoted_path, sizeof(quoted_path), "\"%s\"", exe_path);
        RegSetValueExA(hKey, REG_APP_NAME, 0, REG_SZ, (const BYTE *)quoted_path, (DWORD)strlen(quoted_path) + 1);
    } else {
        RegDeleteValueA(hKey, REG_APP_NAME);
    }
    RegCloseKey(hKey);
}

void send_vk(WORD vk) {
    INPUT inputs[2];
    ZeroMemory(inputs, sizeof(inputs));

    inputs[0].type = INPUT_KEYBOARD;
    inputs[0].ki.wVk = vk;

    inputs[1].type = INPUT_KEYBOARD;
    inputs[1].ki.wVk = vk;
    inputs[1].ki.dwFlags = KEYEVENTF_KEYUP;

    SendInput(2, inputs, sizeof(INPUT));
}

void send_combo(WORD mod, WORD vk) {
    INPUT inputs[4];
    ZeroMemory(inputs, sizeof(inputs));

    inputs[0].type = INPUT_KEYBOARD;
    inputs[0].ki.wVk = mod;

    inputs[1].type = INPUT_KEYBOARD;
    inputs[1].ki.wVk = vk;

    inputs[2].type = INPUT_KEYBOARD;
    inputs[2].ki.wVk = vk;
    inputs[2].ki.dwFlags = KEYEVENTF_KEYUP;

    inputs[3].type = INPUT_KEYBOARD;
    inputs[3].ki.wVk = mod;
    inputs[3].ki.dwFlags = KEYEVENTF_KEYUP;

    SendInput(4, inputs, sizeof(INPUT));
}

void send_utf8_text(const char *utf8) {
    int wlen = MultiByteToWideChar(CP_UTF8, 0, utf8, -1, NULL, 0);
    if (wlen <= 1) return;
    wchar_t *wbuf = (wchar_t *)malloc(wlen * sizeof(wchar_t));
    if (!wbuf) return;
    MultiByteToWideChar(CP_UTF8, 0, utf8, -1, wbuf, wlen);

    for (int i = 0; i < wlen - 1; i++) {
        if (wbuf[i] == L'\n') {
            send_vk(VK_RETURN);
        } else if (wbuf[i] == L'\r') {
            continue;
        } else if (wbuf[i] >= 0xD800 && wbuf[i] <= 0xDBFF && (i + 1) < (wlen - 1)) {
            INPUT inputs[4];
            ZeroMemory(inputs, sizeof(inputs));

            inputs[0].type = INPUT_KEYBOARD;
            inputs[0].ki.wScan = wbuf[i];
            inputs[0].ki.dwFlags = KEYEVENTF_UNICODE;

            inputs[1].type = INPUT_KEYBOARD;
            inputs[1].ki.wScan = wbuf[i + 1];
            inputs[1].ki.dwFlags = KEYEVENTF_UNICODE;

            inputs[2].type = INPUT_KEYBOARD;
            inputs[2].ki.wScan = wbuf[i];
            inputs[2].ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;

            inputs[3].type = INPUT_KEYBOARD;
            inputs[3].ki.wScan = wbuf[i + 1];
            inputs[3].ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;

            SendInput(4, inputs, sizeof(INPUT));
            i++;
        } else {
            INPUT inputs[2];
            ZeroMemory(inputs, sizeof(inputs));

            inputs[0].type = INPUT_KEYBOARD;
            inputs[0].ki.wScan = wbuf[i];
            inputs[0].ki.dwFlags = KEYEVENTF_UNICODE;

            inputs[1].type = INPUT_KEYBOARD;
            inputs[1].ki.wScan = wbuf[i];
            inputs[1].ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;

            SendInput(2, inputs, sizeof(INPUT));
        }
    }
    free(wbuf);
}

void move_mouse(int dx, int dy) {
    INPUT input;
    ZeroMemory(&input, sizeof(INPUT));
    input.type = INPUT_MOUSE;
    input.mi.dx = dx;
    input.mi.dy = dy;
    input.mi.dwFlags = MOUSEEVENTF_MOVE;
    SendInput(1, &input, sizeof(INPUT));
}

void mouse_button_state(int btn, BOOL down) {
    INPUT input;
    ZeroMemory(&input, sizeof(INPUT));
    input.type = INPUT_MOUSE;

    if (btn == 2) {
        input.mi.dwFlags = down ? MOUSEEVENTF_RIGHTDOWN : MOUSEEVENTF_RIGHTUP;
    } else if (btn == 3) {
        input.mi.dwFlags = down ? MOUSEEVENTF_MIDDLEDOWN : MOUSEEVENTF_MIDDLEUP;
    } else {
        input.mi.dwFlags = down ? MOUSEEVENTF_LEFTDOWN : MOUSEEVENTF_LEFTUP;
    }
    SendInput(1, &input, sizeof(INPUT));
}

void click_mouse(int btn) {
    mouse_button_state(btn, TRUE);
    mouse_button_state(btn, FALSE);
}

void wheel_mouse(int delta, BOOL horizontal) {
    INPUT input;
    ZeroMemory(&input, sizeof(INPUT));
    input.type = INPUT_MOUSE;
    input.mi.dwFlags = horizontal ? MOUSEEVENTF_HWHEEL : MOUSEEVENTF_WHEEL;
    input.mi.mouseData = (DWORD)(delta * 60);
    SendInput(1, &input, sizeof(INPUT));
}

DWORD WINAPI udp_server_thread(LPVOID lpParam) {
    struct sockaddr_in client_addr;
    int client_len = sizeof(client_addr);
    char buf[1024];

    while (g_running) {
        int recv_len = recvfrom(g_sock, buf, sizeof(buf) - 1, 0, (struct sockaddr *)&client_addr, &client_len);
        if (recv_len <= 0) continue;
        buf[recv_len] = '\0';

        if (strcmp(buf, "NEXUS_DISCOVER") == 0) {
            char reply[160];
            snprintf(reply, sizeof(reply), "NEXUS_HOST:%s", g_hostname);
            sendto(g_sock, reply, (int)strlen(reply), 0, (struct sockaddr *)&client_addr, client_len);
        } else if (strncmp(buf, "M:", 2) == 0) {
            int dx = 0, dy = 0;
            if (sscanf(buf + 2, "%d,%d", &dx, &dy) == 2) {
                move_mouse(dx, dy);
            }
        } else if (strncmp(buf, "C:", 2) == 0) {
            click_mouse(atoi(buf + 2));
        } else if (strncmp(buf, "CDOWN:", 6) == 0) {
            mouse_button_state(atoi(buf + 6), TRUE);
        } else if (strncmp(buf, "CUP:", 4) == 0) {
            mouse_button_state(atoi(buf + 4), FALSE);
        } else if (strncmp(buf, "W:", 2) == 0) {
            wheel_mouse(atoi(buf + 2), FALSE);
        } else if (strncmp(buf, "WH:", 3) == 0) {
            wheel_mouse(atoi(buf + 3), TRUE);
        } else if (strncmp(buf, "T:", 2) == 0) {
            send_utf8_text(buf + 2);
        } else if (strncmp(buf, "K:", 2) == 0) {
            const char *k = buf + 2;
            if (strcmp(k, "BACK") == 0) {
                send_vk(VK_BROWSER_BACK);
            } else if (strcmp(k, "ALT_LEFT") == 0) {
                send_combo(VK_MENU, VK_LEFT);
            } else if (strcmp(k, "ESC") == 0) {
                send_vk(VK_ESCAPE);
            } else if (strcmp(k, "UP") == 0) {
                send_vk(VK_UP);
            } else if (strcmp(k, "DOWN") == 0) {
                send_vk(VK_DOWN);
            } else if (strcmp(k, "LEFT") == 0) {
                send_vk(VK_LEFT);
            } else if (strcmp(k, "RIGHT") == 0) {
                send_vk(VK_RIGHT);
            } else if (strcmp(k, "OK") == 0 || strcmp(k, "ENTER") == 0) {
                send_vk(VK_RETURN);
            } else if (strcmp(k, "SPACE") == 0) {
                send_vk(VK_SPACE);
            } else if (strcmp(k, "TAB") == 0) {
                send_vk(VK_TAB);
            } else if (strcmp(k, "BACKSPACE") == 0) {
                send_vk(VK_BACK);
            } else if (strcmp(k, "VOL_UP") == 0) {
                send_vk(VK_VOLUME_UP);
            } else if (strcmp(k, "VOL_DOWN") == 0) {
                send_vk(VK_VOLUME_DOWN);
            } else if (strcmp(k, "MUTE") == 0) {
                send_vk(VK_VOLUME_MUTE);
            } else if (strcmp(k, "PLAY") == 0) {
                send_vk(VK_MEDIA_PLAY_PAUSE);
            } else if (strcmp(k, "NEXT") == 0) {
                send_vk(VK_MEDIA_NEXT_TRACK);
            } else if (strcmp(k, "PREV") == 0) {
                send_vk(VK_MEDIA_PREV_TRACK);
            } else if (strcmp(k, "HOME") == 0) {
                send_vk(VK_LWIN);
            } else if (strcmp(k, "APPS") == 0) {
                send_vk(VK_APPS);
            } else if (strcmp(k, "ALT_TAB") == 0) {
                send_combo(VK_MENU, VK_TAB);
            } else if (strcmp(k, "ALT_F4") == 0) {
                send_combo(VK_MENU, VK_F4);
            } else if (strcmp(k, "WIN_D") == 0) {
                send_combo(VK_LWIN, 'D');
            }
        }
    }
    return 0;
}

void show_tray_menu(HWND hwnd) {
    POINT pt;
    GetCursorPos(&pt);

    HMENU hMenu = CreatePopupMenu();
    char status_text[180];
    snprintf(status_text, sizeof(status_text), "NEXUS PAD: %s (UDP %d)", g_hostname, UDP_PORT);

    InsertMenuA(hMenu, -1, MF_BYPOSITION | MF_STRING | MF_GRAYED, ID_TRAY_STATUS, status_text);
    InsertMenuA(hMenu, -1, MF_BYPOSITION | MF_SEPARATOR, 0, NULL);

    UINT auto_flags = MF_BYPOSITION | MF_STRING;
    if (is_autostart_enabled()) {
        auto_flags |= MF_CHECKED;
    }
    InsertMenuA(hMenu, -1, auto_flags, ID_TRAY_AUTOSTART, "Iniciar com o Windows");
    InsertMenuA(hMenu, -1, MF_BYPOSITION | MF_SEPARATOR, 0, NULL);
    InsertMenuA(hMenu, -1, MF_BYPOSITION | MF_STRING, ID_TRAY_EXIT, "Sair");

    SetForegroundWindow(hwnd);
    TrackPopupMenu(hMenu, TPM_BOTTOMALIGN | TPM_LEFTALIGN, pt.x, pt.y, 0, hwnd, NULL);
    PostMessage(hwnd, WM_NULL, 0, 0);
    DestroyMenu(hMenu);
}

LRESULT CALLBACK WindowProc(HWND hwnd, UINT uMsg, WPARAM wParam, LPARAM lParam) {
    switch (uMsg) {
        case WM_TRAYICON:
            if (lParam == WM_RBUTTONUP || lParam == WM_LBUTTONUP) {
                show_tray_menu(hwnd);
            }
            return 0;

        case WM_COMMAND:
            switch (LOWORD(wParam)) {
                case ID_TRAY_AUTOSTART:
                    set_autostart(!is_autostart_enabled());
                    break;
                case ID_TRAY_EXIT:
                    g_running = FALSE;
                    if (g_sock != INVALID_SOCKET) {
                        closesocket(g_sock);
                        g_sock = INVALID_SOCKET;
                    }
                    Shell_NotifyIconA(NIM_DELETE, &nid);
                    PostQuitMessage(0);
                    break;
            }
            return 0;

        case WM_DESTROY:
            Shell_NotifyIconA(NIM_DELETE, &nid);
            PostQuitMessage(0);
            return 0;
    }
    return DefWindowProcA(hwnd, uMsg, wParam, lParam);
}

int WINAPI WinMain(HINSTANCE hInstance, HINSTANCE hPrevInstance, LPSTR lpCmdLine, int nCmdShow) {
    HANDLE hMutex = CreateMutexA(NULL, TRUE, "Global\\NexusPadServerMutex");
    if (GetLastError() == ERROR_ALREADY_EXISTS) {
        return 0;
    }

    WSADATA wsa;
    if (WSAStartup(MAKEWORD(2, 2), &wsa) != 0) return 1;

    g_sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (g_sock == INVALID_SOCKET) return 1;

    BOOL broadcast = TRUE;
    setsockopt(g_sock, SOL_SOCKET, SO_BROADCAST, (const char *)&broadcast, sizeof(broadcast));

    struct sockaddr_in server_addr;
    ZeroMemory(&server_addr, sizeof(server_addr));
    server_addr.sin_family = AF_INET;
    server_addr.sin_addr.s_addr = INADDR_ANY;
    server_addr.sin_port = htons(UDP_PORT);

    if (bind(g_sock, (struct sockaddr *)&server_addr, sizeof(server_addr)) == SOCKET_ERROR) {
        MessageBoxA(NULL, "Nao foi possivel abrir a porta UDP 9876.", "NEXUS PAD Server", MB_ICONERROR | MB_OK);
        closesocket(g_sock);
        WSACleanup();
        return 1;
    }

    gethostname(g_hostname, sizeof(g_hostname));

    const char CLASS_NAME[] = "NexusPadTrayWindowClass";
    WNDCLASSEXA wc;
    ZeroMemory(&wc, sizeof(wc));
    wc.cbSize = sizeof(WNDCLASSEXA);
    wc.lpfnWndProc = WindowProc;
    wc.hInstance = hInstance;
    wc.lpszClassName = CLASS_NAME;
    RegisterClassExA(&wc);

    HWND hwnd = CreateWindowExA(0, CLASS_NAME, "NEXUS PAD Server", 0, 0, 0, 0, 0, HWND_MESSAGE, NULL, hInstance, NULL);
    if (!hwnd) return 1;

    // Carrega o ícone customizado de ID 101 que foi embutido no arquivo de recursos
    HICON hCustomIcon = LoadIconA(hInstance, MAKEINTRESOURCEA(101));
    if (!hCustomIcon) {
        // Fallback para o ícone de aplicativo padrão se o recurso não for encontrado
        hCustomIcon = LoadIconA(NULL, (LPCSTR)IDI_APPLICATION);
    }

    ZeroMemory(&nid, sizeof(nid));
    nid.cbSize = sizeof(NOTIFYICONDATAA);
    nid.hWnd = hwnd;
    nid.uID = ID_TRAY_APP_ICON;
    nid.uFlags = NIF_ICON | NIF_MESSAGE | NIF_TIP;
    nid.uCallbackMessage = WM_TRAYICON;
    nid.hIcon = hCustomIcon;
    snprintf(nid.szTip, sizeof(nid.szTip), "NEXUS PAD Server - %s (UDP %d)", g_hostname, UDP_PORT);
    Shell_NotifyIconA(NIM_ADD, &nid);

    HANDLE hThread = CreateThread(NULL, 0, udp_server_thread, NULL, 0, NULL);

    MSG msg;
    while (GetMessage(&msg, NULL, 0, 0)) {
        TranslateMessage(&msg);
        DispatchMessage(&msg);
    }

    if (hThread) {
        WaitForSingleObject(hThread, 1000);
        CloseHandle(hThread);
    }
    if (g_sock != INVALID_SOCKET) {
        closesocket(g_sock);
    }
    WSACleanup();
    CloseHandle(hMutex);
    return 0;
}
