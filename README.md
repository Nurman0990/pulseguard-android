# PulseGuard Android

**PulseGuard Android** — клиентское мобильное банковское приложение с интегрированным **«Антифрод-щитом»** и аппаратной криптографической подписью рискованных транзакций (`AndroidKeyStore` ECDSA P-256 + `BiometricPrompt.CryptoObject`).

Парный клиент для бэкенда [**pulseguard-api**](https://github.com/nurman/pulseguard-api) (FastAPI + PostgreSQL + Redis + Kafka).

---

## Архитектура и граф модулей

Проект построен по принципу **Multi-module Clean Architecture + MVI**:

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
    f_auth --> c_db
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

---

## End-to-End криптоподпись транзакции

```mermaid
sequenceDiagram
    autonumber
    participant UI as SecurityCenterScreen
    participant VM as SecurityCenterViewModel
    participant KS as AndroidKeyStore (ECDSA P-256)
    participant BIO as BiometricPrompt.CryptoObject
    participant API as pulseguard-api (FastAPI)
    participant KFK as Kafka / Settlement

    UI->>VM: ConfirmClicked(alert)
    VM->>KS: prepareSigningCryptoObject()
    KS-->>VM: Ready(CryptoObject(Signature))
    VM-->>UI: Effect: LaunchBiometricPrompt
    UI->>BIO: authenticate(promptInfo, cryptoObject)
    BIO-->>UI: onAuthenticationSucceeded(unlockedCrypto)
    UI->>VM: BiometricSucceeded(alert, unlockedCrypto)
    VM->>KS: signPayload(unlockedCrypto, canonical_payload)
    KS-->>VM: signature_b64 (SHA256withECDSA ASN.1 DER)
    VM->>API: POST /payments/{tx_id}/confirm
    API->>API: Verify nonce, TTL, ECDSA signature (X.509 PEM)
    API->>KFK: Publish payment.completed
    API-->>VM: 200 OK
```

---

## Ключевые инженерные решения

| Область | Решение | Зачем |
|---|---|---|
| **Архитектура** | Multi-module Clean Architecture + MVI (`StateFlow` / `SharedFlow`) | Изоляция фич, однонаправленный поток данных, простое unit-тестирование |
| **JWT-авторизация** | `OkHttp Authenticator` + `Mutex` (`TokenAuthenticator`) | Защита от гонки параллельных `401` при ротации refresh-токена в Redis |
| **Локальная БД** | Room v2 + ручная `MIGRATION_1_2` + Robolectric тест | Безопасная эволюция схемы без `fallbackToDestructiveMigration()` |
| **Криптография** | `AndroidKeyStore` ECDSA P-256 + `BiometricPrompt.CryptoObject` + `setInvalidatedByBiometricEnrollment(true)` | Аппаратная привязка подписи к биометрии и защита от подмены при добавлении нового отпечатка |
| **Real-time и надёжность** | `AlertsWebSocketClient` (exponential backoff + ping) + REST catch-up | Гарантия доставки антифрод-челленджей даже при обрывах сети |
| **Финансовые расчёты** | `String` / `BigDecimal` + `Idempotency-Key` при переводах | Отсутствие ошибок округления `Double` и защита от дублей при ретраях |

---

## Сборка и запуск тестов

### Требования
- JDK 17 (или совместимая JDK с target 17)
- Android SDK (`compileSdk = 35`, `minSdk = 28`)

### Команды
```bash
# Прогон всех модульных юнит-тестов (JVM + Robolectric + MockWebServer)
./gradlew testDebugUnitTest --no-daemon

# Сборка Debug APK
./gradlew :app:assembleDebug --no-daemon
```

---

## Документация проекта

- [ARCHITECTURE.md](ARCHITECTURE.md) — граф модулей, MVI-контракт, flow криптоподписи и стратегия синхронизации WebSocket.
- [DECISIONS.md](DECISIONS.md) — Architectural Decision Records (ADR-001..004).
- [E2E_AND_PROFILING.md](E2E_AND_PROFILING.md) — пошаговый E2E-чеклист с `pulseguard-api`, chaos-тест биометрии и профилирование.
