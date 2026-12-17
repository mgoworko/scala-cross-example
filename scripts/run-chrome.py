#!/usr/bin/env python3
"""Runs the Isolated Web App in a headless Chrome with a temporary profile, until it is interrupted.

Usage: run-chrome.py [app directory]. Build the app first with `sbt browser/fastLinkJS`.

In a normal Chrome the user allows the app to use the local network. There is nobody to ask here, so the permission is
written to the temporary profile.
"""
import json
import os
import pathlib
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
APP = pathlib.Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else ROOT / "browser" / "iwa"
DEV_PORT, DEBUG_PORT = 4322, 9322
CHROME = os.environ.get("CHROME", "google-chrome")


def wait_for(what, condition, seconds=40):
    end = time.time() + seconds
    while time.time() < end:
        try:
            result = condition()
            if result:
                return result
        except OSError:
            pass
        time.sleep(0.1)
    sys.exit(f"Timeout: {what}")


def get(url, method="GET"):
    return urllib.request.urlopen(urllib.request.Request(url, method=method), timeout=5).read()


def chrome(profile, log, *arguments):
    return subprocess.Popen(
        [CHROME, "--headless=new", f"--user-data-dir={profile}", "--no-first-run", "--enable-logging=stderr", "--v=0",
         "--enable-features=IsolatedWebApps,IsolatedWebAppDevMode", *arguments, "about:blank"],
        stdout=subprocess.DEVNULL, stderr=log)


def stop(process):
    process.terminate()
    process.wait()


def main():
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    directory = pathlib.Path(tempfile.mkdtemp(prefix="iwa-"))
    processes = []
    try:
        profile, log_file = directory / "profile", directory / "chrome.log"
        processes.append(subprocess.Popen([sys.executable, str(ROOT / "scripts" / "serve.py"), str(APP), str(DEV_PORT)],
                                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL))
        wait_for("the development server", lambda: get(f"http://localhost:{DEV_PORT}/"))
        with open(log_file, "w") as log:
            installer = chrome(profile, log, f"--install-isolated-web-app-from-url=http://localhost:{DEV_PORT}")
            wait_for("the installation", lambda: "installation successful" in log_file.read_text(errors="replace"))
            stop(installer)
        pattern = re.compile(rb"[a-z2-7]{52}aaac")
        app_id = next(m[0].decode() for f in (profile / "Default").rglob("*") if f.is_file()
                      for m in [pattern.search(f.read_bytes())] if m)
        preferences = profile / "Default" / "Preferences"
        settings = json.loads(preferences.read_text())
        exceptions = settings.setdefault("profile", {}).setdefault("content_settings", {}).setdefault("exceptions", {})
        for permission in ("loopback_network", "local_network"):
            exceptions.setdefault(permission, {})[f"isolated-app://{app_id}/,*"] = {"last_modified": "1", "setting": 1}
        preferences.write_text(json.dumps(settings))

        log = subprocess.PIPE
        browser = chrome(profile, log, f"--remote-debugging-port={DEBUG_PORT}")
        processes.append(browser)
        wait_for("Chrome", lambda: get(f"http://127.0.0.1:{DEBUG_PORT}/json/version"))
        # Chrome refuses until it has loaded the installed apps
        wait_for("the app", lambda: get(f"http://127.0.0.1:{DEBUG_PORT}/json/new?isolated-app://{app_id}/", "PUT"))
        message = None
        for line in browser.stderr:
            text = line.decode(errors="replace").rstrip("\n")
            # A message can have several lines, the last one ends with its source
            start = re.search(r':CONSOLE[^"]*"', text)
            if start:
                message, text = [], text[start.end():]
            if message is not None:
                end = re.search(r'", source: \S* \(\d+\)$', text)
                message.append(text[:end.start()] if end else text)
                if end:
                    print("\n".join(message), flush=True)
                    message = None
    except KeyboardInterrupt:
        pass
    finally:
        for process in reversed(processes):
            stop(process)
        shutil.rmtree(directory, ignore_errors=True)


main()
