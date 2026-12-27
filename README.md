# OutBox VPN

**VPN client for Android, Android TV, and Google TV.**

[English](#english) · [Русский](#russian) · [Download APK / Скачать APK](https://github.com/agolyud/Out_Box_VPN/releases)

<p>
  <img src="https://github.com/user-attachments/assets/4ecca803-0cb2-4b09-a9ac-e60f68244896" width="31%" alt="OutBox VPN screenshot 1">
  <img src="https://github.com/user-attachments/assets/48b60298-8bab-4d83-a0ee-59c78e98cf2f" width="31%" alt="OutBox VPN screenshot 2">
  <img src="https://github.com/user-attachments/assets/c49cf558-1ba6-48a2-abbc-9316434d8f57" width="31%" alt="OutBox VPN screenshot 3">
</p>

<details>
<summary>More screenshots / Больше скриншотов</summary>
<br>
<img src="https://github.com/user-attachments/assets/0f7f1fc6-f8a9-4d88-9423-125726cc3b45" width="46%" alt="OutBox VPN screenshot 4">
<img src="https://github.com/user-attachments/assets/8575cc52-7d1d-43f3-92d1-2206c24462dc" width="46%" alt="OutBox VPN screenshot 5">
</details>

## English

OutBox VPN connects to servers from individual access keys and subscriptions. It supports remote navigation on TV and lets you choose which apps use the VPN.

### Supported protocols

| Protocol | Direct key | Supported options |
| --- | --- | --- |
| Shadowsocks / Outline | `ss://` | Base64 keys, Outline `prefix` |
| VMess | `vmess://` | Base64 JSON keys, TCP, WebSocket, gRPC, HTTP, optional TLS |
| VLESS | `vless://` | TCP, WebSocket, gRPC, HTTP, TLS, REALITY, Vision flow |
| VLESS / XHTTP | `vless://…?type=xhttp` | Xray, direct keys and Xray JSON subscriptions, including REALITY |
| Trojan | `trojan://` | TLS, TCP, WebSocket, gRPC, HTTP |
| Hysteria 2 | `hysteria2://`, `hy2://` | QUIC over UDP, password authentication, TLS with SNI |
| TUIC v5 | `tuic://` | QUIC over UDP, UUID and password, ALPN, configurable congestion control |

### Subscription and import formats

| Format | What OutBox VPN imports |
| --- | --- |
| Hiddify-style HTTP(S) subscription | Plain-text or Base64 lists of VMess, VLESS, Trojan, Hysteria 2, and TUIC links |
| Xray JSON over HTTP(S) | VLESS/XHTTP and Hysteria 2 with TLS from one configuration object or an array of configurations |
| Dynamic Outline access key | `ssconf://` or HTTP(S) returning an Outline JSON config or a single `ss://` key |

After the first successful download, the app keeps the latest usable configuration locally. You can reopen the app and use the saved servers when the subscription endpoint is unavailable.

### Getting started

1. Download the APK from [Releases](https://github.com/agolyud/Out_Box_VPN/releases) and install it on your device.
2. Open the key dialog and paste a direct key or subscription URL. You can also import from a file or scan a QR code with a camera.
3. On TV, use **QR → Create QR code**, scan it with your phone, and send the key from the phone. Both devices must be on the same local network.
4. Save the key, select a server if the subscription offers several, and choose **Connect**.

<a id="russian"></a>

## Русский

OutBox VPN подключается по отдельным ключам и подпискам на Android, Android TV и Google TV. На телевизоре приложением можно управлять с пульта. В настройках можно выбрать, какие приложения будут использовать VPN.

### Поддерживаемые протоколы

| Протокол | Прямой ключ | Возможности |
| --- | --- | --- |
| Shadowsocks / Outline | `ss://` | Ключи Base64, параметр Outline `prefix` |
| VMess | `vmess://` | JSON-ключи в Base64, TCP, WebSocket, gRPC, HTTP, опциональный TLS |
| VLESS | `vless://` | TCP, WebSocket, gRPC, HTTP, TLS, REALITY, режим Vision |
| VLESS / XHTTP | `vless://…?type=xhttp` | Движок Xray, прямые ключи и подписки с JSON Xray, в том числе с REALITY |
| Trojan | `trojan://` | TLS, TCP, WebSocket, gRPC, HTTP |
| Hysteria 2 | `hysteria2://`, `hy2://` | QUIC поверх UDP, аутентификация по паролю, TLS с SNI |
| TUIC v5 | `tuic://` | QUIC поверх UDP, UUID и пароль, ALPN, выбор алгоритма управления перегрузкой |

### Форматы подписок и импорта

| Формат | Что импортирует OutBox VPN |
| --- | --- |
| HTTP(S)-подписка в формате Hiddify | Обычный текст или Base64 со списком ссылок VMess, VLESS, Trojan, Hysteria 2 и TUIC |
| JSON Xray по HTTP(S) | VLESS/XHTTP и Hysteria 2 с TLS из одного JSON-объекта или массива конфигураций |
| Динамический ключ Outline | `ssconf://` или HTTP(S), возвращающий конфигурацию Outline в JSON или один ключ `ss://` |

После первой успешной загрузки приложение хранит последние полученные конфигурации локально. Если адрес подписки недоступен, после перезапуска можно подключиться к сохранённым серверам.

### Как подключиться

1. Скачайте APK со [страницы релизов](https://github.com/agolyud/Out_Box_VPN/releases) и установите его на устройство.
2. Откройте окно добавления ключа и вставьте прямой ключ или ссылку на подписку. Ключ также можно загрузить из файла или отсканировать камерой.
3. На телевизоре выберите **QR → Создать QR-код**, отсканируйте его телефоном и отправьте ключ с телефона. Оба устройства должны быть в одной локальной сети.
4. Сохраните ключ, выберите сервер, если в подписке их несколько, и нажмите **Подключиться**.

---

[License / Лицензия](LICENSE.md)
