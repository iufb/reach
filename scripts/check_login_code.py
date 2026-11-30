# /// script
# requires-python = ">=3.10"
# dependencies = ["telethon>=1.36"]
# ///
"""
Проверка ключей Telegram API в обход Reach/TDLib: тот же api_id/api_hash, другой клиент (Telethon).

Запрашивает код входа, печатает, куда Telegram обещает его прислать, и ждёт ввода.
Если код приходит здесь, но не в Reach — проблема в том, как мы зовём TDLib.
Если не приходит и здесь — дело в аккаунте или ключах.

Сессия только в памяти: на диск ничего не пишется. После успешного входа скрипт
выходит из аккаунта (`--keep`, чтобы остаться), чтобы не плодить сессии.

Запуск:
    APP_ID=... APP_HASH=... uv run scripts/check_login_code.py +7XXXXXXXXXX
"""

import argparse
import asyncio
import getpass
import os
import sys

from telethon import TelegramClient, errors
from telethon.sessions import StringSession
from telethon.tl import types


def describe(code_type) -> str:
    names = {
        types.auth.SentCodeTypeApp: "в приложение Telegram на другом устройстве",
        types.auth.SentCodeTypeSms: "по SMS",
        types.auth.SentCodeTypeCall: "звонком",
        types.auth.SentCodeTypeFlashCall: "flash-звонком",
        types.auth.SentCodeTypeMissedCall: "пропущенным звонком",
        types.auth.SentCodeTypeEmailCode: "на email",
        types.auth.SentCodeTypeFragmentSms: "через Fragment",
        types.auth.SentCodeTypeFirebaseSms: "Firebase SMS (только для официальных приложений)",
    }
    for cls, text in names.items():
        if isinstance(code_type, cls):
            return text
    return type(code_type).__name__


async def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("phone", nargs="?", help="номер в международном формате, например +77001234567")
    parser.add_argument("--keep", action="store_true", help="не выходить из аккаунта после входа")
    args = parser.parse_args()

    api_id = os.environ.get("APP_ID") or input("APP_ID: ").strip()
    api_hash = os.environ.get("APP_HASH") or getpass.getpass("APP_HASH: ").strip()
    phone = args.phone or input("Номер телефона: ").strip()

    client = TelegramClient(
        StringSession(),
        int(api_id),
        api_hash,
        device_model="check_login_code.py",
        system_version="Telethon",
        app_version="reach-debug",
    )
    await client.connect()
    try:
        try:
            sent = await client.send_code_request(phone)
        except errors.ApiIdInvalidError:
            print("✗ API_ID_INVALID: api_id/api_hash не подходят друг к другу или приложение удалено")
            return 2
        except errors.PhoneNumberInvalidError:
            print("✗ PHONE_NUMBER_INVALID")
            return 2
        except errors.FloodWaitError as e:
            print(f"✗ FLOOD_WAIT: Telegram просит подождать {e.seconds} с — слишком много запросов кода")
            return 2

        print("✓ Запрос принят сервером")
        print(f"  тип:          {type(sent.type).__name__} — {describe(sent.type)}")
        print(f"  длина кода:   {getattr(sent.type, 'length', '?')}")
        print(f"  next_type:    {type(sent.next_type).__name__ if sent.next_type else None}")
        print(f"  timeout:      {sent.timeout}")
        print()

        code = input("Код (пусто — выйти без входа): ").strip()
        if not code:
            print("Код не введён. Если он так и не пришёл — дело не в Reach.")
            return 1

        try:
            await client.sign_in(phone=phone, code=code, phone_code_hash=sent.phone_code_hash)
        except errors.SessionPasswordNeededError:
            await client.sign_in(password=getpass.getpass("Облачный пароль (2FA): "))
        except (errors.PhoneCodeInvalidError, errors.PhoneCodeExpiredError) as e:
            print(f"✗ {type(e).__name__}")
            return 1

        me = await client.get_me()
        print(f"✓ Вход выполнен: id={me.id}")
        if not args.keep:
            await client.log_out()
            print("  сессия закрыта (--keep, чтобы оставить)")
        return 0
    finally:
        await client.disconnect()


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
