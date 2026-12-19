#!/usr/bin/env python3
"""A fake `adb` for test_smoke_test.py: just enough of a device for scripts/ci/smoke_test_apk.sh.

State lives in the JSON file named by FAKE_ADB_STATE. What it models on purpose is the platform rule the script
asserts: the display rotates for the foreground app only when the app allows it, and the portrait lock of Fern is
lifted from Android 16 (API 36) on a window of 600 dp or more. `rotation_broken` keeps the display portrait on any API
(a platform that ignores the setting), `lock_ignored` rotates it on any API (a lock that does not hold).
"""
import json
import os
import shlex
import sys
import time

STATE = os.environ["FAKE_ADB_STATE"]
st = json.load(open(STATE, encoding="utf-8"))


def save():
    json.dump(st, open(STATE, "w", encoding="utf-8"))


def key(namespace, name):
    return f"{namespace}:{name}"


def width_dp():
    size = st.get("size_override") or st["physical_size"]
    density = int(st.get("density_override") or st["physical_density"])
    w, h = (int(v) for v in size.split("x"))
    return min(w, h) * 160 // density


def rotation():
    if st.get("rotation_broken"):
        return 0
    allowed = st.get("lock_ignored") or (int(st["api"]) >= 36 and width_dp() >= 600)
    auto = st["settings"].get(key("system", "accelerometer_rotation"), "0")
    if allowed and auto == "0":
        return int(st["settings"].get(key("system", "user_rotation"), "0"))
    return 0


def run(words):
    """One shell command on the device: returns (output, status)."""
    if not words:
        return "", 0
    cmd, rest = words[0], words[1:]
    pkg = st["package"]
    if cmd == "wm":
        what = rest[0]
        field = what  # size or density
        if len(rest) > 1:
            st[f"{field}_override"] = None if rest[1] == "reset" else rest[1]
            return "", 0
        out = f"Physical {field}: {st['physical_' + field]}\n"
        if st.get(f"{field}_override"):
            out += f"Override {field}: {st[field + '_override']}\n"
        return out, 0
    if cmd == "settings":
        verb, namespace, name = rest[0], rest[1], rest[2]
        k = key(namespace, name)
        if verb == "get":
            return st["settings"].get(k, "null") + "\n", 0
        if verb == "put":
            st["settings"][k] = rest[3]
            if k == "system:font_scale" and st.get("block_after_font") and not st.get("blocked_once"):
                st["blocked_once"] = True
                save()
                time.sleep(60)  # a hung step: the test sends a signal here
            return "", 0
        if verb == "delete":
            st["settings"].pop(k, None)
            return "", 0
    if cmd == "getprop":
        return f"{st['api']}\n" if rest[0] == "ro.build.version.sdk" else "\n", 0
    if cmd == "dumpsys":
        if rest[0] == "input":
            return f"Input Dispatcher State:\n  SurfaceOrientation: {rotation()}\n", 0
        return f"ActivityRecord{{{pkg}/.RootActivity}} rotation={rotation()}\n", 0
    if cmd == "am":
        if rest[0] == "start":
            st["starts"] = st.get("starts", 0) + 1
            return "Starting: Intent\nStatus: ok\nActivity: x\n", 0
        return "", 0
    if cmd == "pidof":
        return "1234\n", 0
    if cmd == "pm":
        return (f"package:{pkg}\n" if st.get("installed") else ""), 0
    if cmd == "cmd":
        return f"priority=0 preferredOrder=0\n{pkg}/com.fernwallet.wallet.RootActivity\n", 0
    if cmd == "input":
        return "", 0
    return f"fake adb: unknown command {words}\n", 1


def main():
    args = sys.argv[1:]
    with open(STATE + ".log", "a", encoding="utf-8") as log:
        log.write(" ".join(args) + "\n")
    code = 0
    if args[0] == "shell":
        line = " ".join(args[1:])
        marker = "; echo __rc=$?"
        wants_rc = line.endswith(marker)
        if wants_rc:
            line = line[: -len(marker)]
        out = ""
        for part in line.split(";"):
            piece, code = run(shlex.split(part))
            out += piece
            if code:
                break
        sys.stdout.write(out)
        if wants_rc:
            sys.stdout.write(f"__rc={code}\n")
            code = 0
    elif args[0] == "logcat":
        if "-c" in args:
            pass
        elif "crash" in args:
            crash_on = st.get("crash_on_start")
            if crash_on and st.get("starts", 0) >= crash_on:
                print(f"FATAL EXCEPTION: main\nProcess: {st['package']}, PID: 1\njava.lang.IllegalStateException")
        else:
            print("I/ActivityManager: fine")
    elif args[0] == "install":
        st["installed"] = True
        print("Success")
    elif args[0] == "uninstall":
        st["installed"] = False
    save()
    sys.exit(code)


main()
