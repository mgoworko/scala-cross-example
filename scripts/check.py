#!/usr/bin/env python3
"""Walks through the API of a running server and prints what it answered, without ids and times.

Usage: check.py <base URL>. The output has to be the same on every platform.
"""
import json
import re
import sys
import urllib.error
import urllib.request

BASE = sys.argv[1].rstrip("/")


def call(method, path, body=None, raw=None):
    data = raw if raw is not None else None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(BASE + path, data, {"Content-Type": "application/json"}, method=method)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            status, text = response.status, response.read().decode()
    except urllib.error.HTTPError as error:
        status, text = error.code, error.read().decode()
    return status, json.loads(text) if text.startswith(("{", "[")) else text


def show(step, result):
    status, body = result
    text = json.dumps(body, ensure_ascii=False, sort_keys=True) if body != "" else ""
    text = re.sub(r'"createdAt": "\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d+)?Z"', '"createdAt": "<time>"', text)
    text = re.sub(r'"id": \d+|task \d+', lambda m: re.sub(r"\d+", "<id>", m[0]), text)
    print(f"{step}: {status} {text}".rstrip())


status, health = call("GET", "/health")
assert status == 200 and health["database"].startswith("PostgreSQL"), (status, health)
print(f"Running on {health['platform']}", file=sys.stderr)

for task in call("GET", "/tasks")[1]:
    call("DELETE", f"/tasks/{task['id']}")
first = call("POST", "/tasks", {"title": "zażółć 'gęślą' \"jaźń\" 🎉"})
show("create", first)
second = call("POST", "/tasks", {"title": "x" * 100_000})
assert second[0] == 201 and second[1]["title"] == "x" * 100_000
show("empty title", call("POST", "/tasks", {"title": " "}))
show("invalid JSON", call("POST", "/tasks", raw=b"{"))
show("get", call("GET", f"/tasks/{first[1]['id']}"))
show("finish", call("POST", f"/tasks/{first[1]['id']}/finish"))
show("finished", call("GET", "/tasks?done=true"))
show("summary", call("GET", "/summary"))
show("delete", call("DELETE", f"/tasks/{second[1]['id']}"))
show("delete again", call("DELETE", f"/tasks/{second[1]['id']}"))
show("missing", call("GET", "/tasks/0"))
show("invalid parameter", call("GET", "/tasks?done=maybe"))
show("unknown path", call("GET", "/nothing"))
show("all", call("GET", "/tasks"))
