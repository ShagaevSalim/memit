# REST API MVP

Базовый адрес: `http://localhost:8080`; Android Emulator: `http://10.0.2.2:8080`. Кроме `/api/health` и регистрации/входа, запросы требуют `Authorization: Bearer <token>`.

| Метод | Путь | Запрос | Успех |
|---|---|---|---|
| GET | /api/health | — | 200 `{"status":"UP"}` |
| POST | /api/auth/register | JSON: username, displayName, password | 201 аккаунт и token |
| POST | /api/auth/login | JSON: username, password | 200 аккаунт и token |
| POST | /api/auth/logout | — | 200 |
| GET | /api/me | — | 200 профиль |
| GET | /api/friends | — | 200 подтверждённые близкие, видны обоим |
| POST | /api/friends | JSON: username | 200 заявка со статусом ожидания |
| GET | /api/friends/requests | — | 200 входящие и отправленные заявки |
| POST | /api/friends/requests/{id}/accept | — | 200 близкий добавлен обоим |
| POST | /api/friends/requests/{id}/decline | — | 200 заявка отклонена |
| POST | /api/photos | multipart: file (JPEG/PNG), senderId, recipientId; optional overlayText (до 80 символов), filter (ORIGINAL или BLACK_AND_WHITE), visualOverlay (STARTER_FRAME после награды) | 201 метаданные |
| GET | /api/photos/latest | userId — ID получателя | 200 метаданные |
| GET | /api/photos | userId, type=all/sent/received | 200 список |
| GET | /api/photos/{id}/image | id — ID фото | 200 image/jpeg, бинарное тело |
| POST | /api/reward/claim | — | 200 стартовая рамка; повторно 409 |
| GET | /api/inventory | — | 200 элементы аккаунта |
| POST | /api/plus/demo | — | 200 Plus активирован без оплаты |

Пример метаданных:
```json
{"id":12,"senderId":1,"recipientId":2,"overlayText":"Я В ШОКЕ","filter":"BLACK_AND_WHITE","imageUrl":"/api/photos/12/image","createdAt":"2026-10-28T12:30:00Z"}
```

Логин: 3–24 латинских буквы, цифры или `_`; пароль: 8–128 символов. Отправлять фото можно только подтверждённому близкому; приглашённый пользователь принимает или отклоняет заявку. Бесплатный лимит — 5 подтверждённых друзей; демоверсия Plus снимает лимит. Фильтр: ORIGINAL либо BLACK_AND_WHITE. Время UTC. URL относительный — добавляйте базовый адрес сервера.

Android 0.3.0 отправляет уже готовый JPEG с заголовком `X-Memit-Precomposed: 1`. Сервер проверяет JPEG и сохраняет его байты без повторного фильтра или оверлея. Прежние клиенты без заголовка продолжают получать серверное оформление. Путь и multipart-поля загрузки не менялись.

Ошибки JSON: `{"message":"Пользователь не найден: 999"}`. 400 — отсутствующий/неверный параметр, неподдерживаемый или повреждённый файл, размер изображения вне 32×32–20 мегапикселей. 404 — пользователь, фотография или файл отсутствует, либо получателю ещё ничего не прислали. 413 — превышен лимит 10 МБ файла/11 МБ всего запроса. 500 — ошибка хранения/сервера.

## Android и виджет

CameraX получает фото; отправьте multipart через Retrofit/OkHttp: part `file` с именем файла и типом image/jpeg или image/png, текстовые части `senderId` и `recipientId`. Не задавайте multipart boundary вручную. Пользовательский текст не передаётся. Перед отправкой нормализуйте EXIF-ориентацию; сервер сохраняет геометрию пикселей.

Виджет запрашивает latest с ID владельца, затем скачивает baseUrl + imageUrl и показывает Bitmap. На 404 покажите пустое состояние. Обновляйте при ручном обновлении или периодически средствами Android; push отсутствует.

В основном манифесте уже есть `<uses-permission android:name="android.permission.INTERNET"/>`. Только в `android/app/src/debug/AndroidManifest.xml` разрешён локальный HTTP:
```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:usesCleartextTraffic="true" />
</manifest>
```
Это разрешает HTTP только debug-варианту. Не включайте разрешение в release-манифест.

## curl (PowerShell)
```powershell
curl.exe -H "Authorization: Bearer TOKEN" "http://localhost:8080/api/friends"
curl.exe -H "Authorization: Bearer TOKEN" -F "file=@photo.jpg" -F "senderId=USER_ID" -F "recipientId=FRIEND_ID" http://localhost:8080/api/photos
curl.exe -H "Authorization: Bearer TOKEN" "http://localhost:8080/api/photos/latest?userId=USER_ID"
curl.exe -H "Authorization: Bearer TOKEN" http://localhost:8080/api/photos/12/image -o meme.jpg
```
Замените 12 на ID из ответа. На Linux используйте curl вместо curl.exe.

Новые фото обрезаются по центру до квадрата 1:1 без растяжения (сторона равна меньшей стороне исходника). Текст равновероятно располагается сверху, в центре или снизу; позиция фиксируется в готовом JPEG. Старые фото не изменяются.

Настройка подключения: [сервер](../backend/README.md). Использование приложения и виджета: [руководство пользователя](../README.md). Сборка: [Android](../android/README.md).
