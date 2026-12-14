# Архитектура PulseGuard Android

## 1. Обзор системы

**PulseGuard Android** — клиентское мобильное банковское приложение с интегрированным «Антифрод-щитом» и аппаратной криптографической подписью транзакций (`AndroidKeyStore` ECDSA P-256 + `BiometricPrompt.CryptoObject`). Клиент взаимодействует с бэкендом **PulseGuard API** (FastAPI + PostgreSQL + Redis + Kafka).

---

## 2. Граф модулей

Проект строится по принципу **Multi-module Clean Architecture** с чётким разделением на слой приложения (`:app`), базовые инфраструктурные модули (`:core:*`) и независимые продуктовые фичи (`:feature:*`).

```mermaid
flowchart TD
    app[":app"]
    f_auth[":feature:auth"]
    f_wallet[":feature:wallet"]
    f_sec[":feature:security"]

    c_net[":core:network"]
    c_db[":core:database"]
    c_crypto[":core:crypto"]
    c_common[":core:common"]

    app --> f_auth
    app --> f_wallet
    app --> f_sec
    app --> c_net
    app --> c_db
    app --> c_crypto
    app --> c_common

    f_auth --> c_net
    f_auth --> c_crypto
    f_auth --> c_common

    f_wallet --> c_net
    f_wallet --> c_db
    f_wallet --> c_common

    f_sec --> c_net
    f_sec --> c_db
    f_sec --> c_crypto
    f_sec --> c_common

    c_net --> c_common
    c_db --> c_common
    c_crypto --> c_common
```

### Назначение модулей
- **`:app`** *(Этап 1)* — точка входа (`PulseGuardApp` с `@HiltAndroidApp`), `MainActivity`, корневая Compose-навигация, конфигурация `BuildConfig` (`BASE_URL`, `WS_URL`).
- **`:core:common`** *(Этап 1)* — общие контракты и утилиты без привязки к UI/сети: `AppResult`, `AppError`, `DispatcherProvider`, базовый `MviViewModel`, интерфейс `TokenStorage` и `SessionEventBus`.
- **`:core:network`** *(Этап 1)* — Retrofit-клиенты (`AuthApi`, `DevicesApi`, `WalletApi`, `PaymentsApi`, `SecurityApi`, `AnalyticsApi`), `Kotlinx Serialization` DTO, `AuthInterceptor`, `TokenAuthenticator` с `Mutex`, `AlertsWebSocketClient` и Hilt `NetworkModule`.
- **`:core:database`** *(Этап 2)* — Room-база данных, DAO, Entity, миграции, офлайн-кэш кошелька, истории платежей и активных security-челленджей.
- **`:core:crypto`** *(Этап 2)* — обёртка над `AndroidKeyStore` (генерация ECDSA P-256 `KeyPair`, экспорт X.509 PEM публичного ключа), интеграция с `BiometricPrompt.CryptoObject` (`Signature` `SHA256withECDSA`), формирование DER/Base64 подписи.
- **`:feature:auth`** *(Этап 3)* — регистрация, вход, привязка устройства (`/devices/enroll`), управление доверенными устройствами.
- **`:feature:wallet`** *(Этап 3)* — баланс (`balance`, `held_balance`), создание переводов с `Idempotency-Key`, история операций, аналитика расходов (`/analytics/spending-summary`).
- **`:feature:security`** *(Этап 3)* — «Антифрод-щит»: лента активных челленджей, отображение `risk_score` и `ai_verdict`, биометрическое подтверждение (`POST /payments/{tx_id}/confirm`) или отклонение (`POST /payments/{tx_id}/reject`).

---

## 3. MVI-контракт (Model-View-Intent)

Каждый экранный `ViewModel` реализует единый однонаправленный поток данных (UDF) через базовый контракт `MviViewModel<State, Intent, Effect>` из `:core:common`:

- **`UiState` (`StateFlow<State>`)** — иммутабельный снимок состояния экрана (loading, content, error). Переживает рекомпозиции и повороты экрана.
- **`UiIntent` (`onIntent(intent: Intent)`)** — запечатанная иерархия (`sealed interface`) пользовательских намерений и системных триггеров.
- **`UiEffect` (`SharedFlow<Effect>`)** — одноразовые побочные эффекты (навигация, Snackbar, запуск `BiometricPrompt`, редирект на экран логина при `SessionExpired`).

```
[Compose UI] --(UiIntent)--> [MviViewModel] --(UseCase / Repository)--> [Network / DB / Crypto]
     ^                              |
     |--- StateFlow<UiState> -------|
     |--- SharedFlow<UiEffect> -----|
```

---

## 4. Flow криптографической подписи транзакций

При обнаружении подозрительной операции антифрод-бэкенд переводит платёж в статус ожидания подтверждения и создаёт challenge:

1. **Привязка устройства (Enrollment):**
   - В `:core:crypto` генерируется пара ключей ECDSA (`secp256r1` / P-256) внутри `AndroidKeyStore` с требованием аппаратной защиты (`StrongBox` при наличии) и флагом `setUserAuthenticationRequired(true)`.
   - Публичный ключ экспортируется в формат X.509 PEM и отправляется на `POST /devices/enroll` вместе с `device_id`.
2. **Получение челленджа:**
   - Клиент получает `SecurityAlertDto` (через `WS /ws/alerts` или `GET /security/alerts`), содержащий `tx_id`, `nonce`, `canonical_payload`, `risk_score`, `ai_verdict`, `expires_at`.
3. **Аппаратная подпись (`BiometricPrompt` + `CryptoObject`):**
   - Инициализируется `java.security.Signature.getInstance("SHA256withECDSA")` приватным ключом из `AndroidKeyStore`.
   - Объект `Signature` передаётся в `BiometricPrompt.CryptoObject(signature)`.
   - Только после успешной биометрической аутентификации ОС разблокирует ключ в TEE/StrongBox, и `onAuthenticationSucceeded` возвращает аутентифицированный `CryptoObject`.
   - Клиент подписывает байты `canonical_payload` (UTF-8), кодирует ASN.1 DER подпись в Base64 (`signature_b64`).
4. **Подтверждение на сервере:**
   - Отправляется `POST /payments/{tx_id}/confirm` с телом `{ device_id, nonce, signature_b64 }`.
   - Бэкенд проверяет одноразовый `nonce` (защита от replay-атак — `409 Conflict`), TTL (`410 Gone`) и криптографическую подпись по сохранённому `public_key_pem`.

---

## 5. Стратегия синхронизации при обрыве WebSocket

Канал `WS /ws/alerts` используется для мгновенной доставки антифрод-алертов, но не является единственным источником правды:

1. **Keep-Alive и Exponential Backoff:**
   - `AlertsWebSocketClient` настроен с `pingInterval` (например, 25 секунд) для раннего выявления «тихих» обрывов NAT/сети.
   - При потере соединения переподключение выполняется с экспоненциальной задержкой (1s → 2s → 4s → 8s → ... до 60s) с небольшим jitter.
2. **Catch-Up синхронизация по REST после переподключения:**
   - При каждом событии `WsEvent.Connected` (первичном подключении и каждом реконнекте) координатор синхронизации обязан выполнить REST catch-up:
     - `GET /security/alerts` — чтобы не пропустить челленджи, возникшие во время разрыва связи.
     - `GET /wallet/me` — для актуализации `balance` и `held_balance`.
3. **Обработка истечения токена:**
   - При получении `401` на WebSocket handshake или закрытии сокета по причине невалидного JWT клиент триггерит обновление токена (через общий механизм `TokenStorage`/refresh) перед следующей попыткой подключения.
